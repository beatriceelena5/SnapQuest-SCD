#!/usr/bin/env python3
"""Run the real Flutter/Keycloak browser flow; verify one PostgreSQL profile and clean only own fixtures."""
import json
import os
from pathlib import Path
import secrets
import subprocess
import sys
import tempfile

from keycloak_profile_e2e import KeycloakAdmin, database, require_runtime, check_keycloak_configuration


def main():
    require_runtime("flutter-browser", browser=True, restarts=False)
    admin = KeycloakAdmin()
    check_keycloak_configuration(admin, browser=True)
    users = []
    try:
        for roles in (["participant"], []):
            users.append(admin.create_user("sq-flutter-" + secrets.token_hex(6), roles))
        with tempfile.TemporaryDirectory(prefix="snapquest-flutter-test-") as temporary:
            directory = Path(temporary)
            credentials = directory / "identities.json"
            with os.fdopen(os.open(credentials, os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600), "w") as output:
                json.dump({"participant": users[0], "withoutRole": users[1]}, output)
            classpath_file = directory / "classpath.txt"
            command = ["mvn", "-f", "contest-service/pom.xml", "--batch-mode", "--no-transfer-progress"]
            if os.getenv("SNAPQUEST_MAVEN_REPO_LOCAL"):
                command.append("-Dmaven.repo.local=" + os.environ["SNAPQUEST_MAVEN_REPO_LOCAL"])
            command += ["dependency:build-classpath", "-Dmdep.outputFile=" + str(classpath_file)]
            subprocess.run(command, check=True, stdout=subprocess.DEVNULL)
            classpath = classpath_file.read_text().strip()
            subprocess.run(["javac", "-proc:none", "-cp", classpath, "-d", temporary,
                            "tests/SwaggerUiBrowserCheck.java", "tests/FlutterWebBrowserCheck.java"], check=True)
            subprocess.run(["java", "-cp", temporary + os.pathsep + classpath,
                            "FlutterWebBrowserCheck", str(credentials)], check=True)
            rows = database(users[0]["id"])
            result = json.loads(Path("tests/results/flutter-browser.json").read_text())
            assert len(rows) == 1 and rows[0]["id"] == result["profileId"]
            assert database(users[1]["id"]) == []
            print("PASS PostgreSQL contains one reused participant profile and no forbidden profile", flush=True)
            result["postgresql"] = {"participantRows": 1, "withoutRoleRows": 0}
            Path("tests/results/flutter-browser.json").write_text(json.dumps(result, indent=2))
    finally:
        for identity in users:
            database(identity["id"], delete=True)
            admin.request("DELETE", admin.realm_path + "/users/" + identity["id"])


if __name__ == "__main__":
    try:
        main()
    except subprocess.CalledProcessError:
        sys.exit("FAIL Flutter browser verification; see the diagnostic above. Temporary identities were cleaned.")
