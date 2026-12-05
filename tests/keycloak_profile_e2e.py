#!/usr/bin/env python3
"""Real OIDC Code+PKCE, API and PostgreSQL checks; no JWT decoding or password grant for users."""
import base64
from concurrent.futures import ThreadPoolExecutor
import hashlib
from html.parser import HTMLParser
import http.cookiejar
import json
import os
from pathlib import Path
import secrets
import subprocess
import sys
import threading
import time
from urllib.error import HTTPError
from urllib.parse import parse_qs, urlencode, urlsplit
from urllib.request import HTTPRedirectHandler, HTTPCookieProcessor, Request, build_opener, urlopen

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "infrastructure/scripts"))
from keycloak_admin import KeycloakAdmin, ROLES, reconcile

BASE = os.getenv("CONTEST_PUBLIC_URL", "http://localhost:8081").rstrip("/")
IDP = os.getenv("KEYCLOAK_PUBLIC_URL", "http://localhost:8080").rstrip("/")
STACK = os.getenv("STACK_NAME", "snapquest-setup-check")
CALLBACK = BASE + "/swagger-ui/oauth2-redirect.html"


class CodeReceived(Exception):
    pass


class CaptureCode(HTTPRedirectHandler):
    def redirect_request(self, request, response, code, message, headers, new_url):
        if new_url.startswith(CALLBACK + "?"):
            raise CodeReceived(new_url)
        return super().redirect_request(request, response, code, message, headers, new_url)


class LoginForm(HTMLParser):
    def __init__(self):
        super().__init__()
        self.action = None
        self.hidden = {}

    def handle_starttag(self, tag, attributes):
        values = dict(attributes)
        if tag == "form" and values.get("id") == "kc-form-login":
            self.action = values.get("action")
        if tag == "input" and values.get("type") == "hidden" and values.get("name"):
            self.hidden[values["name"]] = values.get("value", "")


class BrowserLocalCookiePolicy(http.cookiejar.DefaultCookiePolicy):
    def return_ok_secure(self, cookie, request):
        # Browsers treat loopback HTTP as a trustworthy context for Secure cookies.
        # Python CookieJar doesn't; emulate that exception only for loopback tests.
        target = urlsplit(request.full_url)
        if target.scheme == "http" and target.hostname in ("localhost", "127.0.0.1", "::1"):
            return True
        return super().return_ok_secure(cookie, request)


def login(identity, client_id="snapquest-swagger"):
    verifier = secrets.token_urlsafe(48)
    challenge = base64.urlsafe_b64encode(hashlib.sha256(verifier.encode()).digest()).decode().rstrip("=")
    state = secrets.token_urlsafe(24)
    parameters = {"client_id": client_id, "redirect_uri": CALLBACK, "response_type": "code",
                  "scope": "openid profile email", "state": state, "code_challenge": challenge,
                  "code_challenge_method": "S256"}
    opener = build_opener(HTTPCookieProcessor(http.cookiejar.CookieJar(policy=BrowserLocalCookiePolicy())), CaptureCode())
    try:
        with opener.open(IDP + "/realms/snapquest/protocol/openid-connect/auth?" + urlencode(parameters), timeout=15) as response:
            form = LoginForm()
            form.feed(response.read().decode())
        assert form.action, "Keycloak login form missing"
        form.hidden.update({"username": identity["username"], "password": identity["password"]})
        login_request = Request(form.action, data=urlencode(form.hidden).encode(),
                                headers={"Origin": IDP, "Referer": IDP + "/realms/snapquest/"})
        try:
            with opener.open(login_request, timeout=15) as response:
                response.read()
        except HTTPError as error:
            # Keep diagnostics private; never include credentials or headers in output.
            Path('/private/tmp/snapquest-keycloak-login-error.html').write_bytes(error.read())
            raise AssertionError(f'Keycloak login HTTP {error.code}; private diagnostic saved') from None
        raise AssertionError("Keycloak did not complete Authorization Code login")
    except CodeReceived as callback:
        query = parse_qs(urlsplit(str(callback)).query)
        assert query.get("state") == [state], "OIDC state mismatch"
        code = query["code"][0]
    form = {"grant_type": "authorization_code", "client_id": client_id, "code": code,
            "redirect_uri": CALLBACK, "code_verifier": verifier}
    with urlopen(Request(IDP + "/realms/snapquest/protocol/openid-connect/token", data=urlencode(form).encode()), timeout=15) as response:
        return json.load(response)


def api(method, token=None, expected=200):
    headers = {"Accept": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    request = Request(BASE + "/api/v1/users/me", method=method, headers=headers,
                      data=b"" if method == "PUT" else None)
    try:
        with urlopen(request, timeout=20) as response:
            status, body = response.status, json.load(response)
    except HTTPError as error:
        status, body = error.code, json.load(error)
    assert status == expected, f"{method} /users/me: expected {expected}, got {status}"
    if status == 200:
        assert set(body) == {"id", "keycloakSubject", "username", "email", "roles"}
    return body


def database(subject, delete=False):
    container = subprocess.check_output(["docker", "ps", "--quiet", "--filter",
                                         f"label=com.docker.swarm.service.name={STACK}_postgres"], text=True).strip()
    assert container and "\n" not in container, "Expected one running stack PostgreSQL"
    command = 'export PGPASSWORD="$(cat /run/secrets/contest_db_password)"; exec psql -X -h 127.0.0.1 -U "$CONTEST_DB_USER" -d "$CONTEST_DB_NAME" -At -v ON_ERROR_STOP=1 "$@"'
    sql = "DELETE FROM user_profiles WHERE keycloak_subject = :'subject';" if delete else \
          "SELECT COALESCE(json_agg(p), '[]'::json) FROM (SELECT id, keycloak_subject, username, email FROM user_profiles WHERE keycloak_subject = :'subject') p;"
    result = subprocess.run(["docker", "exec", "-i", container, "/bin/bash", "-c", command,
                             "profile-test", "--set=subject=" + subject], input=sql, text=True,
                            capture_output=True, check=True)
    return None if delete else json.loads(result.stdout)


def wait_ready():
    for _ in range(90):
        try:
            with urlopen(BASE + "/actuator/health/readiness", timeout=3) as response:
                if json.load(response)["status"] == "UP":
                    return
        except Exception:
            pass
        time.sleep(1)
    raise AssertionError("Contest readiness did not recover")


def main():
    admin = KeycloakAdmin()
    reconcile(admin)
    users, clients, results = [], [], []

    def passed(label):
        results.append(label)
        print("PASS", label, flush=True)

    def user(roles):
        identity = admin.create_user("sq-test-" + secrets.token_hex(6), roles)
        users.append(identity)
        return identity

    try:
        for method in ("GET", "PUT"):
            api(method, expected=401)
            api(method, "not-a-jwt", expected=401)
        passed("GET/PUT reject absent and malformed JWT")
        identity = user(["participant"])
        tokens = login(identity)
        token = tokens["access_token"]
        with urlopen(Request(IDP + "/realms/snapquest/protocol/openid-connect/userinfo",
                             headers={"Authorization": "Bearer " + token}), timeout=10) as response:
            assert json.load(response)["sub"] == identity["id"]
        passed("real Keycloak Authorization Code + PKCE and user identity")
        api("GET", token, expected=404)
        assert database(identity["id"]) == []
        passed("GET before initialization is 404 and does not write")
        first = api("PUT", token)
        assert first["keycloakSubject"] == identity["id"]
        assert first["username"] == identity["username"] and first["email"] == identity["email"]
        assert first["roles"] == ["participant"]
        assert api("PUT", token) == first and api("GET", token) == first
        assert len(database(identity["id"])) == 1
        passed("PUT creates through JPA; repeated PUT and GET reuse one persistent profile")
        # A modified signature must fail without interpreting or decoding the JWT.
        parts = token.split(".")
        parts[2] = ("A" if parts[2][0] != "A" else "B") + parts[2][1:]
        api("GET", ".".join(parts), expected=401)
        passed("tampered Keycloak signature is rejected")
        representation = admin.get("/users/" + identity["id"])
        representation["email"] = "changed-" + identity["email"]
        admin.request("PUT", admin.realm_path + "/users/" + identity["id"], representation)
        admin.set_roles(identity["id"], ["organizer"])
        newer = login(identity)["access_token"]
        refreshed = api("PUT", newer)
        assert refreshed["id"] == first["id"] and refreshed["email"] == first["email"]
        assert refreshed["roles"] == ["organizer"]
        assert api("GET", token)["roles"] == ["participant"]
        passed("first metadata preserved; roles come only from the current token")
        concurrent = user(["evaluator"])
        concurrent_token = login(concurrent)["access_token"]
        barrier = threading.Barrier(2)

        def initialize():
            barrier.wait(timeout=10)
            return api("PUT", concurrent_token)

        with ThreadPoolExecutor(max_workers=2) as pool:
            answers = list(pool.map(lambda _: initialize(), range(2)))
        assert answers[0]["id"] == answers[1]["id"]
        assert len(database(concurrent["id"])) == 1
        passed("two concurrent real HTTP PUTs yield one PostgreSQL row and the same ID")
        without_role = user([])
        forbidden_token = login(without_role)["access_token"]
        api("GET", forbidden_token, expected=403)
        api("PUT", forbidden_token, expected=403)
        assert database(without_role["id"]) == []
        passed("valid JWT without SnapQuest role is 403 and creates no profile")
        for role in ROLES:
            admin.set_roles(without_role["id"], [role])
            body = api("PUT", login(without_role)["access_token"])
            assert body["roles"] == [role]
        passed("all four existing SnapQuest roles are accepted")
        no_audience = admin.create_public_client("sq-no-aud-" + secrets.token_hex(5), CALLBACK, audience=False)
        clients.append(no_audience)
        api("GET", login(identity, no_audience["clientId"])["access_token"], expected=401)
        passed("correctly signed Keycloak token with wrong audience is rejected")
        expiring_client = admin.create_public_client("sq-expiry-" + secrets.token_hex(5), CALLBACK, lifespan=1)
        clients.append(expiring_client)
        expiring = login(identity, expiring_client["clientId"])
        assert expiring["expires_in"] <= 10
        expiration_deadline = time.monotonic() + expiring["expires_in"] + 65
        subprocess.run(["docker", "service", "update", "--force", "--detach=true", STACK + "_contest-service"],
                       check=True, stdout=subprocess.DEVNULL)
        # Wait for the replacement container, not the still-draining old task.
        time.sleep(4)
        wait_ready()
        assert api("GET", newer)["id"] == first["id"]
        assert database(identity["id"])[0]["id"] == first["id"]
        passed("profile survives an actual application restart and schema initialization")
        print("Waiting for short-lived real token expiry including Spring clock tolerance...", flush=True)
        while time.monotonic() < expiration_deadline:
            time.sleep(min(2, expiration_deadline - time.monotonic()))
        api("GET", expiring["access_token"], expected=401)
        passed("expired real Keycloak access token is rejected")
        output = Path(__file__).parent / "results"
        output.mkdir(exist_ok=True)
        (output / "keycloak-profiles.json").write_text(json.dumps({"passed": results, "count": len(results)}, indent=2))
        print(f"PASS {len(results)} end-to-end scenarios", flush=True)
    finally:
        for identity in users:
            database(identity["id"], delete=True)
            admin.request("DELETE", admin.realm_path + "/users/" + identity["id"])
        for client in clients:
            admin.request("DELETE", admin.realm_path + "/clients/" + client["id"])


if __name__ == "__main__":
    main()
