# SnapQuest tests

Build, unit, web integration and live E2E checks. Run from the repository root with Java 21, Maven, Flutter SDK on PATH and Python 3.

```sh
mvn -f contest-service/pom.xml --batch-mode --no-transfer-progress clean verify
./evaluation-service/mvnw -f evaluation-service/pom.xml --batch-mode --no-transfer-progress verify
(cd frontend && flutter analyze && flutter test && flutter build web --release --no-web-resources-cdn)
bash tests/openapi-generator-compatibility.sh
python3 -B tests/test_e2e_prerequisites.py
python3 -B infrastructure/scripts/test_demo_users.py
```

Live E2E requires Chrome, a running Swarm stack, the current frontend and real Keycloak/PostgreSQL.
Set `KEYCLOAK_ADMIN_PASSWORD_FILE` to an existing private file and use your stack's name below.
```sh
STACK_NAME=snapquest-setup-check python3 -B tests/flutter_web_e2e.py
```
`flutter_web_e2e.py` does not restart services; `keycloak_profile_e2e.py`, `contests_e2e.py` and `contests_browser_e2e.py` restart Contest Service and must run sequentially.
Latest real E2E results: **NOT RUN** (the stack was stopped).
