#!/usr/bin/env python3
"""Automate the real contest form in Flutter Web; inspect PostgreSQL and clean own data."""
from datetime import datetime
import json
import os
from pathlib import Path
import secrets
import subprocess
import sys
import tempfile

from contests_e2e import contest_database
from keycloak_profile_e2e import KeycloakAdmin, database, require_runtime, check_keycloak_configuration


def main():
    require_runtime("contests-browser", browser=True, restarts=True)
    admin = KeycloakAdmin()
    check_keycloak_configuration(admin, browser=True)
    users = []
    try:
        for roles in (["organizer"], ["participant"]):
            users.append(admin.create_user("sq-contests-ui-" + secrets.token_hex(5), roles))
        with tempfile.TemporaryDirectory(prefix="snapquest-contests-test-") as temporary:
            directory = Path(temporary)
            identities = directory / "identities.json"
            with os.fdopen(os.open(identities, os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600), "w") as output:
                json.dump({"organizer": users[0], "participant": users[1], "title": "Light UI " + secrets.token_hex(4)}, output)
            classpath_file = directory / "classpath.txt"
            command = ["mvn", "-f", "contest-service/pom.xml", "--batch-mode", "--no-transfer-progress"]
            if os.getenv("SNAPQUEST_MAVEN_REPO_LOCAL"):
                command.append("-Dmaven.repo.local=" + os.environ["SNAPQUEST_MAVEN_REPO_LOCAL"])
            command += ["dependency:build-classpath", "-Dmdep.outputFile=" + str(classpath_file)]
            subprocess.run(command, check=True, stdout=subprocess.DEVNULL)
            classpath = classpath_file.read_text().strip()
            subprocess.run(["javac", "-proc:none", "-cp", classpath, "-d", temporary,
                "tests/SwaggerUiBrowserCheck.java", "tests/FlutterWebBrowserCheck.java", "tests/ContestsBrowserCheck.java"], check=True)
            subprocess.run(["java", "-cp", temporary + os.pathsep + classpath,
                            "ContestsBrowserCheck", str(identities)], check=True)
            result_file = Path("tests/results/contests-browser.json")
            result = json.loads(result_file.read_text())
            rows = contest_database(users[0]["id"])
            assert len(rows) == 1 and rows[0]["id"] == result["contestId"]
            assert rows[0]["organizer_id"] == result["organizerProfileId"]
            assert rows[0]["timestamp_type"] == "timestamp with time zone"
            for api_field, column in (("registrationStartsAt", "registration_starts_at"), ("registrationEndsAt", "registration_ends_at"),
                                      ("judgingStartsAt", "judging_starts_at"), ("judgingEndsAt", "judging_ends_at")):
                assert datetime.fromisoformat(rows[0][column]) == datetime.fromisoformat(result["timestamps"][api_field].replace("Z", "+00:00"))
            assert rows[0]["allow_participant_voting"] is False and rows[0]["public_vote_limit"] == 2
            assert len(database(users[0]["id"])) == 1
            assert contest_database(users[1]["id"]) == []
            result["postgresql"] = {"organizerProfiles": 1, "organizerContests": 1, "participantContests": 0}
            result_file.write_text(json.dumps(result, indent=2))
            print("PASS PostgreSQL contains the browser-created contest and one reused organizer profile", flush=True)
    finally:
        for identity in users:
            contest_database(identity["id"], delete=True)
            database(identity["id"], delete=True)
            admin.request("DELETE", admin.realm_path + "/users/" + identity["id"])


if __name__ == "__main__":
    try:
        main()
    except subprocess.CalledProcessError:
        sys.exit("FAIL contests browser verification; see diagnostic above. Own temporary identities/data were cleaned.")
