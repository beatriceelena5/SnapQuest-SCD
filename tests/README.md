# Verificări pentru structura inițială

Comenzile se execută din rădăcina repository-ului. Exportă mai întâi configurația locală:

```sh
set -a
source infrastructure/.env
set +a
```

## Compilare și configurație

```sh
./contest-service/mvnw -f contest-service/pom.xml --batch-mode --no-transfer-progress verify
./evaluation-service/mvnw -f evaluation-service/pom.xml --batch-mode --no-transfer-progress verify
docker stack config --compose-file infrastructure/stack.yml > /dev/null
bash -n infrastructure/postgres/init-databases.sh
bash -n infrastructure/keycloak/start.sh
bash -n infrastructure/keycloak/healthcheck.sh
sh -n infrastructure/redis/start.sh
sh -n infrastructure/minio/start.sh
bash -n infrastructure/scripts/create-secrets.sh
bash -n tests/smoke-health.sh
bash -n tests/database-isolation.sh
python3 -m json.tool infrastructure/keycloak/snapquest-realm.json > /dev/null
git diff --check
```

`mvn verify` compilează și împachetează aplicațiile, dar nu trebuie raportat ca test de business: nu există încă astfel de teste Java. `docker stack config` validează formatul Swarm și interpolarea; nu dovedește că imaginile pot fi descărcate sau că serviciile pornesc.

## Health după deploy

```sh
bash tests/smoke-health.sh
docker stack services "$STACK_NAME"
docker service ps "${STACK_NAME}_evaluation-service"
docker ps --filter "label=com.docker.swarm.service.name=${STACK_NAME}_evaluation-service"
```

Scriptul verifică HTTP 200 și JSON `status=UP` pentru `health`, `liveness`, `readiness`, la ambele servicii. În caz de eșec încearcă din nou cu întârziere și returnează un cod nenul. Poți configura `HEALTH_ATTEMPTS`, `HEALTH_DELAY_SECONDS`, `CONTEST_BASE_URL` și `EVALUATION_BASE_URL`.

Portul public Evaluation este echilibrat între replici; cererile HTTP repetate nu sunt o dovadă că au fost verificate ambele procese. Pe nodul local, verifică health-ul fiecărui container:

```sh
for container_id in $(docker ps --quiet --filter "label=com.docker.swarm.service.name=${STACK_NAME}_evaluation-service"); do
  docker inspect --format '{{.Name}} {{.State.Health.Status}}' "$container_id"
  docker exec "$container_id" curl --fail --silent http://127.0.0.1:8080/actuator/health/readiness
done
```

Așteaptă două containere active și sănătoase. Configurația declarată `replicas: 2` singură nu demonstrează pornirea lor.

## Izolarea bazelor de date

```sh
bash tests/database-isolation.sh
```

Testul folosește `psql` din containerul PostgreSQL existent, nu pornește alt server. Citește parolele din Secrets doar în container și nu le afișează. Verifică autentificarea fiecărui rol în baza proprie, refuzul conectării la celelalte baze și lipsa privilegiilor administrative. Necesită Docker și stack-ul pornit.

## Serviciile open-source

```sh
curl --fail "${KEYCLOAK_PUBLIC_URL}/realms/snapquest/.well-known/openid-configuration"
curl --fail "http://localhost:${MINIO_API_PORT}/minio/health/live"
```

Docker verifică PostgreSQL cu `pg_isready`, Keycloak prin `/health/ready` pe portul intern 9000, Redis prin PING autentificat și MinIO prin endpointul său de health. Inspectează starea health a containerelor pentru confirmare.

Nu există încă teste de SSO în aplicație, ORM cu entități de business sau concurență a voturilor/SnapPoints. După generarea frontendului, adaugă `flutter analyze`, `flutter test`, `flutter build web --release`, construirea imaginii și verificarea paginii servite de Nginx.

Rezultatele verificărilor executate efectiv sunt în [docs/verification.md](../docs/verification.md).
