# Contest Service

Java 21/Spring Boot backend for Keycloak-authenticated profiles, organizer contest creation and public contest browsing.
The OpenAPI contract is `src/main/openapi/contest-api.yaml`; Maven generates REST interfaces and DTOs under ignored `target/generated-sources/`.

## Build and test
From the repository root, using Java 21 and Maven; these tests do not require Docker:
```sh
mvn -f contest-service/pom.xml --batch-mode --no-transfer-progress clean verify
```

## Run and API
Deploy through the [infrastructure instructions](../infrastructure/README.md); startup requires PostgreSQL and Keycloak connectivity.
Default API: `http://localhost:8081/api/v1/contests`; profiles: `http://localhost:8081/api/v1/users/me`.
[Swagger UI](http://localhost:8081/swagger-ui.html) supports Keycloak login; health: `http://localhost:8081/actuator/health`.

Profile access requires a valid JWT and a SnapQuest role; contest creation requires the organizer role and an initialized profile.
