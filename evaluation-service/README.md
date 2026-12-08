# Evaluation Service

Java 21/Spring Boot starter for SnapQuest's evaluation component, with PostgreSQL/JPA configuration and Actuator health checks.
Full evaluation functionality is not implemented yet.

## Build
From the repository root, using Java 21 and the existing Maven Wrapper:
```sh
./evaluation-service/mvnw -f evaluation-service/pom.xml --batch-mode --no-transfer-progress verify
```
There are currently no Java tests in this service; this command verifies the build.

## Run
Follow the [infrastructure instructions](../infrastructure/README.md); deployment requires an active Docker Swarm, PostgreSQL and the configured Docker Secrets.
The stack runs two replicas, using the separate `snapquest_evaluation` database.
Default health endpoint: `http://localhost:8082/actuator/health`.
