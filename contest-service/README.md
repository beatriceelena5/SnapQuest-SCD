# Contest Service

Java 21, Spring Boot 4.2.0, OpenAPI Generator 7.28.0 and springdoc-openapi 3.2.1. This service uses Maven directly and has no Maven Wrapper. Development takes place on `feature/microservices`.

## REST operations

| Method and path | Access | Success |
| --- | --- | --- |
| `PUT /api/v1/users/me` | Valid JWT and a SnapQuest role | 200, initialized or reused profile |
| `GET /api/v1/users/me` | Valid JWT and a SnapQuest role | 200, existing profile |
| `POST /api/v1/contests` | Valid JWT, organizer role and existing local profile | 201, contest and Location |
| `GET /api/v1/contests` | Public | 200, including an empty list |
| `GET /api/v1/contests/{contestId}` | Public | 200, contest details |

A supplied invalid bearer token is rejected even on public operations. A missing organizer profile produces 409 and must be initialized with PUT before creating a contest. Contest creation does not create profiles implicitly.

The organizer is resolved exclusively from the validated JWT subject and its local profile. Username and email are captured when the profile is first created; roles always come from the current token. The four accepted realm roles are `participant`, `organizer`, `evaluator` and `administrator`.

Contest creation requires the existing eight fields. Only the start and end of each individual interval are compared. Historical dates and overlapping registration/judging periods remain valid. API dates use OffsetDateTime; JPA stores their instants in PostgreSQL TIMESTAMPTZ columns.

## OpenAPI-first build

The source contract is `src/main/openapi/contest-api.yaml`. Maven validates it and generates the REST interfaces and DTOs during `generate-sources`, under `target/generated-sources/openapi/src/main/java`.

The generated types include `UsersApi`, `ContestsApi`, `UserProfileResponse`, `ContestCreateRequest`, `ContestResponse`, `UserRole` and `ProblemResponse`. Controllers implement the interfaces; entities, services, repositories and mappers are maintained manually. Generated sources are ignored by Git and must not be edited directly.

| Generator option | Purpose |
| --- | --- |
| `generatorName=spring`, `library=spring-boot` | Spring MVC server interfaces and models |
| `interfaceOnly=true`, `skipDefaultInterface=true` | Require manual controller implementations |
| `useSpringBoot4=true`, `useSpringBoot3=false` | Spring Boot 4 and Jakarta compatibility |
| `useJackson3=true`, `useJspecify=true` | Match the existing Jackson and nullability APIs |
| `useBeanValidation=true` | Generate the contract's constraints, including its non-blank field annotations |
| `useTags=true` | Group interfaces by the existing operation tags |
| `openApiNullable=false` | Keep ordinary nullable username/email fields and required contest properties |
| `addCompileSourceRoot=true` | Compile generated sources automatically |
| `skipValidateSpec=false` | Reject invalid specifications |
| `generateSupportingFiles=false` | Keep the POM, application and configuration manually maintained |

## Lombok and Java style

Spring Boot manages Lombok 1.18.48. The POM declares it with provided scope, registers it in the Maven compiler's annotation processor path and excludes it from the executable JAR.

`Contest` and `UserProfile` use `@Getter` and `@NoArgsConstructor(access = AccessLevel.PROTECTED)`. Their business constructors and JPA field mappings are preserved. They do not generate public setters, equality, hash codes or relationship-printing methods.

`ContestController`, `UserProfileController`, `ContestService` and `ProblemResponses` use `@RequiredArgsConstructor` for their final dependencies. `UserProfileService` retains its manual constructor because it configures the read/write transaction templates. `OpenApiResourceConfiguration` retains its constructor for explicit `@Value` injection.

Main and test sources declare local variable types explicitly. Standard Java collections and Optional remain in use. Invalid field names are collected, deduplicated and sorted before being joined with `String.join`.

## Packages and error handling

| Package | Responsibility |
| --- | --- |
| `controller` | Implement generated REST interfaces and construct success responses |
| `service` | Apply validations and coordinate transactions |
| `repository` | Declare Spring Data JPA persistence operations |
| `entity` | Define persistence mappings |
| `mapper` | Convert between generated DTOs and entities |
| `config` | Configure security, role conversion and the served OpenAPI resource |
| `exception` | Application exceptions, HTTP handlers and shared problem responses |

```text
ro.snapquest.contest.exception
├── ApiExceptionHandler
├── ContestExceptionHandler
├── ContestNotFoundException
├── InvalidContestException
├── OrganizerProfileRequiredException
├── ProfileNotFoundException
└── ProblemResponses
```

`ContestExceptionHandler` keeps its priority and applies only to ContestController. `ApiExceptionHandler` retains global profile/database/unexpected-error handling. Resource Server authentication and authorization errors use the same ProblemResponses component.

Errors retain `application/problem+json` with `type`, `title`, `status` and `detail`: 400 for invalid input, 401 for missing/invalid authentication, 403 for insufficient roles, 404 for missing resources, 409 for a missing organizer profile, 503 for database unavailability and 500 for unexpected failures. Responses do not expose private diagnostics.

## Persistence, security and configuration

`application.properties` preserves PostgreSQL environment variables, Docker Secrets, Hikari settings, JPA, SQL initialization, JWT validation, CORS and Actuator. In Swarm the database password is mounted as `/run/secrets/spring.datasource.password`; `spring.config.import=optional:configtree:${SNAPQUEST_SECRETS_DIR:/run/secrets/}` loads it without embedding a password in the image.

`db/schema.sql` creates missing tables idempotently; `ddl-auto=validate` verifies mappings. The unique Keycloak subject constraint protects profiles against concurrent insertion. A conflicting profile insert rolls back before the winner is read in a separate REQUIRES_NEW transaction. Other integrity errors are propagated. Contest creation and read-only queries retain their existing transactions.

Spring Security OAuth2 Resource Server verifies signature, issuer, expiration, audience and required claims. The public `KEYCLOAK_ISSUER_URI` is separate from the internal `KEYCLOAK_JWK_SET_URI`. CORS keeps the exact configured frontend origins: GET/PUT for profiles, GET/POST for the contest collection and GET for contest details. No service credentials are stored in this directory.

## Maven and IntelliJ IDEA

From the repository root:

```sh
mvn -f contest-service/pom.xml --batch-mode --no-transfer-progress clean verify
```

In IntelliJ, import `contest-service/pom.xml`, select JDK 21 for the project and Maven, and reload the Maven project. Enable annotation processing for Lombok if the editor does not recognize generated members. Running Maven `generate-sources` registers the OpenAPI output; `verify` includes generation, compilation, the existing Java tests and JAR packaging.

Compilation and the existing unit/MVC tests do not require a live database. Full application startup requires PostgreSQL. Local database access options remain documented in `../docs/proposals/postgresql-schema-and-local-access.md`; this refactoring does not expose a database port or change the connection strategy.

## Test categories

```text
src/test/java/ro/snapquest/contest/
├── unit/service/
│   ├── ContestServiceTest.java
│   └── UserProfileServiceTest.java
└── integration/web/
    ├── ContestSecurityTest.java
    └── ProfileSecurityTest.java
```

`@Tag("unit")` identifies isolated service tests with mocked persistence and transaction dependencies. These tests do not start an application context or require Docker.

`@Tag("integration")` identifies web-layer integration tests using `@WebMvcTest`, MockMvc and Spring Security. They verify controller integration, JWT validation, roles, HTTP responses and CORS with mocked services. They do not start the complete application or use a live PostgreSQL or Keycloak instance. They are not end-to-end tests.

Run the following commands from `contest-service/`:

```sh
mvn clean verify
mvn clean verify -Dgroups=unit
mvn clean verify -Dgroups=integration
```

The existing Maven Surefire/JUnit Jupiter configuration supports tag filtering through `-Dgroups`; no additional plugin, profile or framework is needed. The default command runs both categories. Each command also regenerates OpenAPI sources and processes Lombok during compilation.

## Swagger UI

Swagger UI is at `http://localhost:8081/swagger-ui.html`. It reads `/openapi/contest-api.yaml`, copied into the JAR by Maven. OpenApiResourceConfiguration substitutes the configured public OIDC issuer in the served document; the source contract retains its placeholder URL.

The existing public `snapquest-swagger` client uses Authorization Code + PKCE, without a client secret. Public contest GET operations have an explicit empty security declaration. For protected operations, use Authorize, log in through Keycloak and execute the request. Initialize a new profile through Users before creating a contest.

## References

- [Lombok Maven setup](https://projectlombok.org/setup/maven)
- [Lombok constructor generation](https://projectlombok.org/features/constructor)
- [OpenAPI Spring generator options](https://github.com/OpenAPITools/openapi-generator/blob/v7.28.0/docs/generators/spring.md)
- [springdoc-openapi](https://springdoc.org/)

The broader integration guides and historical verification reports remain under `../docs/`. They are outside this service-only refactoring scope.
