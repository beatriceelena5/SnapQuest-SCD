#!/usr/bin/env python3
"""Real Code+PKCE -> Contest API -> JPA -> PostgreSQL, against the existing Swarm.

Creates temporary Keycloak identities; removes only their contests/profiles afterwards.
Never prints access tokens, passwords or authorization headers.
"""
import copy
from datetime import datetime
import json
from pathlib import Path
import secrets
import subprocess
import time
from urllib.error import HTTPError
from urllib.request import Request, urlopen
import uuid

from keycloak_profile_e2e import BASE, STACK, KeycloakAdmin, api, database, login, reconcile, wait_ready


def contest_request(method, path="/api/v1/contests", body=None, token=None, expected=200):
    headers = {"Accept": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    payload = None
    if body is not None:
        headers["Content-Type"] = "application/json"
        payload = body if isinstance(body, bytes) else json.dumps(body).encode()
    try:
        with urlopen(Request(BASE + path, method=method, data=payload, headers=headers), timeout=20) as response:
            status, result, returned_headers = response.status, json.load(response), response.headers
    except HTTPError as error:
        status, result, returned_headers = error.code, json.load(error), error.headers
    assert status == expected, f"{method} contests: expected {expected}, got {status}"
    if status >= 400:
        assert "application/problem+json" in returned_headers.get("Content-Type", "")
        assert result["status"] == expected
        assert set(result) == {"type", "title", "status", "detail"}
    return result, returned_headers


def contest_database(subject, delete=False):
    """Use the restricted contest DB role and safely quoted psql variables."""
    container = subprocess.check_output(["docker", "ps", "--quiet", "--filter",
        f"label=com.docker.swarm.service.name={STACK}_postgres"], text=True).strip()
    assert container and "\n" not in container, "Expected one running stack PostgreSQL"
    command = 'export PGPASSWORD="$(cat /run/secrets/contest_db_password)"; exec psql -X -h 127.0.0.1 -U "$CONTEST_DB_USER" -d "$CONTEST_DB_NAME" -At -v ON_ERROR_STOP=1 "$@"'
    sql = """DELETE FROM contests WHERE organizer_id IN
        (SELECT id FROM user_profiles WHERE keycloak_subject = :'subject');""" if delete else """
        SELECT COALESCE(json_agg(c), '[]'::json) FROM (
            SELECT contests.*, profiles.keycloak_subject,
                   pg_typeof(registration_starts_at)::text AS timestamp_type
            FROM contests JOIN user_profiles profiles ON profiles.id = contests.organizer_id
            WHERE profiles.keycloak_subject = :'subject'
        ) c;
        """
    result = subprocess.run(["docker", "exec", "-i", container, "/bin/bash", "-c", command,
        "contest-test", "--set=subject=" + subject], input=sql, text=True, capture_output=True, check=True)
    return None if delete else json.loads(result.stdout)


def restart_contest_service():
    before = subprocess.check_output(["docker", "ps", "-q", "--filter",
        f"label=com.docker.swarm.service.name={STACK}_contest-service"], text=True).strip()
    subprocess.run(["docker", "service", "update", "--force", "--detach=true", STACK + "_contest-service"],
                   check=True, stdout=subprocess.DEVNULL)
    for _ in range(90):
        current = subprocess.check_output(["docker", "ps", "-q", "--filter",
            f"label=com.docker.swarm.service.name={STACK}_contest-service"], text=True).strip()
        if current and current != before and "\n" not in current:
            wait_ready()
            return
        time.sleep(1)
    raise AssertionError("Contest Service replacement did not start")


def main():
    admin = KeycloakAdmin()
    reconcile(admin)
    users, passed = [], []

    def check(label):
        passed.append(label)
        print("PASS", label, flush=True)

    try:
        for roles in (["organizer"], ["participant"], ["administrator"]):
            users.append(admin.create_user("sq-contests-" + secrets.token_hex(6), roles))
        organizer, participant, administrator = users
        token = login(organizer)["access_token"]
        request = {
            "title": "E2E lumină " + secrets.token_hex(3),
            "description": "Temă și regulament descriptiv pentru verificarea automată.",
            "registrationStartsAt": "2020-01-01T10:00:00+02:00",
            "registrationEndsAt": "2020-01-10T10:00:00+02:00",
            "judgingStartsAt": "2020-01-02T10:00:00+02:00",
            "judgingEndsAt": "2020-01-03T10:00:00+02:00",
            "publicVoteLimit": 2, "allowParticipantVoting": False,
        }
        collection, _ = contest_request("GET")
        assert isinstance(collection, list)
        check("anonymous GET returns the real public collection (including [] when empty)")
        for supplied in (None, "not-a-jwt"):
            contest_request("POST", body=request, token=supplied, expected=401)
        for identity in (participant, administrator):
            contest_request("POST", body=request, token=login(identity)["access_token"], expected=403)
            assert database(identity["id"]) == []
        check("anonymous/invalid JWT POST is 401; participant and administrator without organizer are 403")
        problem, _ = contest_request("POST", body=request, token=token, expected=409)
        assert "PUT /api/v1/users/me" in problem["detail"]
        assert database(organizer["id"]) == [] and contest_database(organizer["id"]) == []
        check("organizer without local profile gets 409; no implicit profile or contest is inserted")
        profile = api("PUT", token)
        created, headers = contest_request("POST", body=request, token=token, expected=201)
        identifier = str(uuid.UUID(created["id"]))
        assert headers["Location"].endswith("/api/v1/contests/" + identifier)
        assert set(created) == set(request) | {"id", "organizerId"}
        assert created["organizerId"] == profile["id"] and profile["keycloakSubject"] == organizer["id"]
        assert created["allowParticipantVoting"] is False
        for field in ("registrationStartsAt", "registrationEndsAt", "judgingStartsAt", "judgingEndsAt"):
            assert datetime.fromisoformat(created[field].replace("Z", "+00:00")) == datetime.fromisoformat(request[field])
        check("real organizer POST returns 201, Location, ten fields and the local profile UUID from JWT sub")
        rows = contest_database(organizer["id"])
        assert len(rows) == 1 and rows[0]["id"] == identifier
        assert rows[0]["timestamp_type"] == "timestamp with time zone"
        assert rows[0]["organizer_id"] == profile["id"] and rows[0]["keycloak_subject"] == organizer["id"]
        check("PostgreSQL persists the contest through JPA, with a mandatory organizer FK and TIMESTAMPTZ")
        assert contest_request("GET", "/api/v1/contests/" + identifier)[0] == created
        assert any(item["id"] == identifier for item in contest_request("GET")[0])
        check("public list and detail expose the new contest immediately, including historical overlapping periods")
        for path in ("/api/v1/contests", "/api/v1/contests/" + identifier):
            contest_request("GET", path, token="invalid-token", expected=401)
        contest_request("GET", "/api/v1/contests/not-a-uuid", expected=400)
        contest_request("GET", "/api/v1/contests/" + str(uuid.uuid4()), expected=404)
        check("public endpoints reject supplied invalid JWT; malformed UUID is 400 and missing contest is 404")
        invalid = []
        for field in request:
            missing = copy.deepcopy(request)
            del missing[field]
            invalid += [missing, {**request, field: None}]
        invalid += [{**request, "title": " \n\t"}, {**request, "title": "a" * 201},
                    {**request, "description": " \n"}, {**request, "description": "a" * 5001},
                    {**request, "publicVoteLimit": 0}, {**request, "publicVoteLimit": -1},
                    {**request, "organizerId": participant["id"]}, {**request, "id": str(uuid.uuid4())},
                    {**request, "registrationStartsAt": "2020-01-01T10:00:00"},
                    {**request, "registrationEndsAt": "2020-01-01T08:00:00Z"},
                    {**request, "registrationEndsAt": "2019-01-01T10:00:00Z"},
                    {**request, "judgingEndsAt": request["judgingStartsAt"]},
                    {**request, "judgingEndsAt": "2019-01-01T10:00:00Z"}, b'{"title":']
        for body in invalid:
            contest_request("POST", body=body, token=token, expected=400)
        assert len(contest_database(organizer["id"])) == 1
        check(f"{len(invalid)} invalid requests return 400 without writes (required fields, bounds, intervals, forged owner, JSON)")
        # A fresh access token after another real login still points at the same profile/owner.
        token = login(organizer)["access_token"]
        assert api("PUT", token)["id"] == profile["id"]
        assert len(database(organizer["id"])) == 1
        check("reauthentication reuses one organizer profile; contest ownership remains unchanged")
        restart_contest_service()
        assert contest_request("GET", "/api/v1/contests/" + identifier)[0] == created
        assert len(contest_database(organizer["id"])) == 1 and api("GET", token)["id"] == profile["id"]
        check("actual Swarm task replacement preserves contest, profile and idempotent SQL initialization")
        output = Path("tests/results")
        output.mkdir(exist_ok=True)
        (output / "contests-http.json").write_text(json.dumps({"count": len(passed), "passed": passed,
            "invalidRequests": len(invalid), "persistentContestId": identifier}, indent=2))
        print(f"PASS {len(passed)} contest HTTP/PostgreSQL scenarios", flush=True)
    finally:
        for identity in users:
            contest_database(identity["id"], delete=True)
            database(identity["id"], delete=True)
            admin.request("DELETE", admin.realm_path + "/users/" + identity["id"])


if __name__ == "__main__":
    main()
