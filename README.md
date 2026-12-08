# SnapQuest

A distributed photography contest platform with Keycloak login, persistent user profiles and contest creation/browsing.
Java/Spring Boot services and Flutter Web (served by Nginx) run with PostgreSQL, Keycloak, Redis and MinIO in Docker Swarm.
Contest Service is functional; Evaluation Service is a starter without full evaluation features.

## Run
Requires Java 21, Maven, Flutter SDK on PATH and Docker Desktop.
Follow the [infrastructure instructions](infrastructure/README.md) to prepare configuration, images, Docker Secrets and an active Swarm.
```sh
set -a; source infrastructure/.env; set +a
docker stack deploy --compose-file infrastructure/stack.yml --resolve-image never "$STACK_NAME"
```
Default URLs: [frontend](http://localhost:8088), [Keycloak](http://localhost:8080), [Swagger UI](http://localhost:8081/swagger-ui.html).

Local Flutter: `cd frontend && flutter run -d chrome --web-port 5173` (login/API calls require the running stack).
Frontend release, from `frontend/`: `flutter build web --release --no-web-resources-cdn`.
Configure public browser URLs with `--dart-define=KEYCLOAK_ISSUER=...` and `--dart-define=CONTEST_API_URL=...`; defaults target local Keycloak and Contest Service.

[Tests](tests/README.md) · [Further documentation](docs/).
