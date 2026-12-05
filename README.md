# SnapQuest – Sisteme Concurente și Distribuite

Platformă web distribuită pentru organizarea și evaluarea concursurilor fotografice, proiect universitar SCD 2026–2027.

`feature/project-setup` păstrează infrastructura validată la commitul `1286b4f`. Pe `feature/backend-openapi-first`, Contest Service primește infrastructura OpenAPI-first; Evaluation și stack-ul Swarm păstrează configurația existentă. Milestone 2 este pe **11 decembrie 2026**.

## Ce există în această etapă

- `contest-service`: Java 21 / Spring Boot 4.2.0, OpenAPI Generator 7.28.0 și springdoc 3.2.1; contract inițial fără operații de business.
- `evaluation-service`: aceeași bază Spring Boot, cu **două replici în Swarm**.
- Spring Data JPA/Hibernate și driver PostgreSQL în ambele backenduri; conexiune la baze distincte, fără entități de business încă.
- Keycloak, o singură instanță PostgreSQL, Redis și MinIO în stack.
- Configurația containerului frontend, cu Nginx inclus. Proiectul Flutter va fi generat cu SDK-ul oficial după instalare; frontendul are inițial **zero replici**.
- Health-check-uri și instrucțiuni reproductibile pentru Docker Swarm local.

SSO în aplicație, profilul automat, autorizarea API-urilor și funcționalitățile concursurilor urmează în etapa următoare. Starea M2 este în [docs/milestone-2.md](docs/milestone-2.md).

Configurarea generatorului, IntelliJ și Swagger UI sunt explicate în [contest-service/README.md](contest-service/README.md). [Contractul propus pentru concursuri](docs/proposals/contest-api-v1.md) și [variantele pentru schema PostgreSQL și accesul local](docs/proposals/postgresql-schema-and-local-access.md) așteaptă aprobare; nu sunt implementate. Verificările noii etape sunt în [docs/openapi-first-verification.md](docs/openapi-first-verification.md).

## Cerințe pe macOS

Ai nevoie de Git, JDK 21, Maven (versiunea verificată: 3.9.16), Docker Desktop pornit și Python 3 pentru scripturile de verificare. Contest Service folosește Maven direct; wrapperul rămâne numai în Evaluation Service. SDK-ul Flutter este necesar numai pentru frontend. Pentru compilare și descărcarea imaginilor este necesar acces la internet.

Din rădăcina repository-ului:

```sh
git branch --show-current
java -version
mvn -version
docker version
docker info
python3 --version
openssl version
```

Branch-ul trebuie să fie `feature/project-setup`. Comenzile de mai jos nu schimbă branch-ul, remote-ul sau configurația Git. Dacă ai mai multe JDK-uri, poți selecta Java 21 doar în terminalul curent:

```sh
export JAVA_HOME="$(/usr/libexec/java_home -v 21)"
export PATH="$JAVA_HOME/bin:$PATH"
```

Pe Apple Silicon, imaginile trebuie să suporte `linux/arm64`; cele alese sunt verificate prin construirea/pornirea locală atunci când este posibil. Rezultatele efective sunt în [docs/verification.md](docs/verification.md).

## Instalarea Flutter înainte de generarea proiectului

Pașii compleți sunt în [frontend/README.md](frontend/README.md). Pe macOS Apple Silicon descarcă SDK-ul stable **ARM64** din [pagina oficială Flutter](https://docs.flutter.dev/install/manual), extrage-l în `$HOME/development/flutter` și adaugă în `~/.zprofile`:

```sh
export PATH="$HOME/development/flutter/bin:$PATH"
```

Într-un terminal nou:

```sh
flutter --version
dart --version
flutter config --enable-web
flutter doctor -v
flutter devices
```

Nu este necesar să configurezi Android/iOS pentru acest proiect web. Fișierele generate de Flutter nu sunt scrise manual în acest branch.

## Configurația locală și credențialele

Toate comenzile următoare se execută din rădăcina repository-ului, în același terminal, dacă nu se precizează altfel.

La prima configurare:

```sh
cp infrastructure/.env.example infrastructure/.env
```

Editează `infrastructure/.env` dacă porturile sunt ocupate. Fișierul conține numai setări nesensibile: nume de imagini, DNS, nume de baze/utilizatori și URL-uri publice. Dacă modifici un port public, actualizează și URL-ul public corespunzător.

Încarcă **explicit** variabilele la fiecare terminal nou:

```sh
set -a
source infrastructure/.env
set +a
```

`docker stack deploy` nu încarcă automat `.env`. Stack-ul nu folosește `build:`, `depends_on`, `profiles` sau `container_name`; imaginile sunt construite separat. Parametrii obligatorii lipsă opresc validarea configurației.

Generează fișierele locale pentru parole:

```sh
bash infrastructure/scripts/create-secrets.sh
```

Scriptul folosește `openssl`, scrie în `infrastructure/.secrets/`, aplică permisiuni restrictive și păstrează fișierele existente. Valorile nu sunt afișate. `.env` și `.secrets/` sunt ignorate de Git; `.env.example` este versionat. Nu șterge sau regenera parolele la fiecare pornire: PostgreSQL inițializează utilizatorii doar pe un volum nou.

## Construirea backendurilor

Pentru generarea contractului și compilarea Contest cu Maven, respectiv compilarea Evaluation cu wrapperul existent:

```sh
mvn -f contest-service/pom.xml --batch-mode --no-transfer-progress clean verify
./evaluation-service/mvnw -f evaluation-service/pom.xml --batch-mode --no-transfer-progress verify
```

Aceste comenzi compilează și împachetează aplicațiile. Faza `generate-sources` validează contractul Contest și va genera interfețe/DTO-uri când vor exista operații/scheme aprobate. Nu există încă teste unitare de business. Verificarea separată `bash tests/openapi-generator-compatibility.sh` compilează interfața și DTO-ul unei fixture tehnice într-un proiect temporar, fără a le include în aplicație.

Pentru acest branch, după încărcarea `.env`, folosește un tag nou pentru Contest, păstrând imaginea prototipului:

```sh
export CONTEST_IMAGE=snapquest/contest-service:openapi-first
```

Construiește imaginile:

```sh
docker build --tag "$CONTEST_IMAGE" contest-service
docker build --tag "$EVALUATION_IMAGE" evaluation-service
docker build --tag "$MINIO_IMAGE" infrastructure/minio
```

Dockerfile-urile au o etapă Maven/JDK pentru compilare și o etapă JRE pentru rulare. Aplicația rulează cu utilizator fără privilegii root. JAR-ul compilat pe host nu este necesar la `docker build`.

Imaginea MinIO se construiește separat din binarul publicat în release-ul oficial GitHub, verificat cu SHA-256 fixat în Dockerfile pentru ARM64 și AMD64. Registrul Quay a răspuns HTTP 401, iar Docker Hub a refuzat descărcarea imaginii istorice la verificare. Nu este necesar un compilator Go sau alt serviciu pentru acest build. MinIO rulează tot fără root.

## Pornirea pe un singur nod Docker Swarm

Verifică întâi dacă Docker este deja în Swarm:

```sh
docker info --format '{{.Swarm.LocalNodeState}}'
```

Doar dacă rezultatul este `inactive`, inițializează nodul local:

```sh
docker swarm init
```

Dacă Docker raportează mai multe interfețe, alege adresa nodului Docker indicată de acesta și rulează `docker swarm init --advertise-addr ADRESA_NODULUI`. Nu reinițializa un Swarm existent.

La **prima** configurare a acestui prefix de secrete, înregistrează fișierele generate:

```sh
for secret_file in infrastructure/.secrets/*; do
  docker secret create "${SECRET_PREFIX}_$(basename "$secret_file")" "$secret_file"
done
```

La deploy-urile următoare păstrează aceleași Secrets; nu repeta crearea dacă există deja. Docker nu permite citirea înapoi a valorilor Secrets. Păstrează fișierele locale pentru accesul administrativ și pentru recuperare.

Validează și lansează configurația:

```sh
docker stack config --compose-file infrastructure/stack.yml > /dev/null
docker stack deploy --compose-file infrastructure/stack.yml --resolve-image never "$STACK_NAME"
docker stack services "$STACK_NAME"
docker stack ps "$STACK_NAME" --no-trunc
```

`--resolve-image never` permite utilizarea imaginilor backend și MinIO construite local pe acest **singur nod**. Workerul poate descărca celelalte imagini ale infrastructurii dacă lipsesc. Pentru un cluster cu mai multe noduri va fi necesar un registry accesibil tuturor nodurilor; nu adăugăm un registry în acest proiect.

Starea așteptată după inițializare: Contest `1/1`, Evaluation **`2/2`**, PostgreSQL/Keycloak/Redis/MinIO `1/1`, frontend `0/0`. Swarm pornește serviciile independent; backendurile sau Keycloak se pot reporni până când PostgreSQL termină inițializarea. Urmărește progresul cu comenzile de mai sus.

## Verificarea serviciilor

```sh
bash tests/smoke-health.sh
bash tests/smoke-contest-openapi.sh
curl --fail http://localhost:8081/actuator/health
curl --fail http://localhost:8082/actuator/health
curl --fail http://localhost:8080/realms/snapquest/.well-known/openid-configuration
curl --fail http://localhost:9000/minio/health/live
```

Folosește porturile din `.env` dacă le-ai schimbat. Scriptul de health preia automat `CONTEST_HTTP_PORT` și `EVALUATION_HTTP_PORT` exportate. Verifică `health`, `liveness` și `readiness` pentru fiecare backend. `health` și `readiness` includ conexiunea PostgreSQL; `liveness` verifică starea procesului. Un răspuns sănătos este HTTP 200 cu `{"status":"UP"}`. Detaliile conexiunii nu sunt expuse.

Testul prin portul public verifică serviciul Evaluation ca întreg; dovada celor două replici este `docker service ps "${STACK_NAME}_evaluation-service"` și verificarea sănătății fiecărui container, descrise în [tests/README.md](tests/README.md).

| Componentă | Adresă implicită pe macOS |
| --- | --- |
| Contest Service | `http://localhost:8081/actuator/health` |
| Swagger UI Contest | `http://localhost:8081/swagger-ui.html` |
| Contract YAML Contest | `http://localhost:8081/openapi/contest-api.yaml` |
| Evaluation Service | `http://localhost:8082/actuator/health` |
| Keycloak Admin Console | `http://localhost:8080/admin/` |
| MinIO API / Console | `http://localhost:9000` / `http://localhost:9001` |
| Frontend, după activare | `http://localhost:8088` |

Administratorul Keycloak este `KEYCLOAK_ADMIN_USER`, iar parola se află în `infrastructure/.secrets/keycloak_admin_password`. Contul MinIO este în fișierele `minio_root_user` și `minio_root_password`. Deschide local fișierele când ai nevoie de autentificare; nu le copia în documentație sau capturi de ecran.

## Activarea frontendului după instalarea Flutter

Urmează [frontend/README.md](frontend/README.md) pentru generare cu `flutter create`. Apoi:

```sh
cd frontend
flutter analyze
flutter test
flutter build web --release
cd ..
docker build --tag "$FRONTEND_IMAGE" frontend
export FRONTEND_REPLICAS=1
docker stack deploy --compose-file infrastructure/stack.yml --resolve-image never "$STACK_NAME"
```

Actualizează și `FRONTEND_REPLICAS=1` în fișierul local `.env` pentru pornirile viitoare. Nginx este inclus în imaginea `frontend`, fără un serviciu Nginx separat. Codul rulat în browser va utiliza URL-uri publice, nu nume DNS Docker. Integrarea API/SSO a frontendului nu este încă implementată.

## PostgreSQL, rețele și persistență

Există o singură instanță PostgreSQL, fără port public, cu baze și roluri distincte:

| Componentă | Bază de date | Utilizator implicit |
| --- | --- | --- |
| Contest | `snapquest_contest` | `snapquest_contest` |
| Evaluation | `snapquest_evaluation` | `snapquest_evaluation` |
| Keycloak | `snapquest_keycloak` | `snapquest_keycloak` |

Fiecare rol are acces doar la baza proprie și nu este superuser. Nu există legături SQL sau chei străine între bazele microserviciilor; relațiile conceptuale din M1 vor fi tratate la implementarea API-urilor. Inițializarea nu creează tabele sau date de business.

Separarea overlay-urilor, scopul fiecărui fișier și citirea Secrets sunt explicate în [docs/project-structure.md](docs/project-structure.md). Volumele locale `postgres_data`, `redis_data` și `minio_data` supraviețuiesc opririi stack-ului. Datele Keycloak sunt în PostgreSQL. Volumele locale și un singur nod nu oferă replicare sau toleranță la pierderea nodului.

## Oprire și depanare

```sh
docker service logs --tail 100 "${STACK_NAME}_contest-service"
docker service logs --tail 100 "${STACK_NAME}_evaluation-service"
docker service logs --tail 100 "${STACK_NAME}_postgres"
docker service logs --tail 100 "${STACK_NAME}_keycloak"
docker stack rm "$STACK_NAME"
```

`docker stack rm` oprește serviciile și elimină rețelele/configurile stack-ului, păstrând volumele și Secrets externe. Nu folosi comenzi de ștergere a volumelor pentru o simplă repornire. Pentru redeploy după oprire, așteaptă eliberarea serviciilor și rețelelor.

- Dacă un port este ocupat, schimbă portul public în `.env`, URL-urile asociate și exportă din nou variabilele. Portul intern al containerului rămâne același.
- Dacă un backend nu se conectează la PostgreSQL, verifică numele bazei/utilizatorului, Secret-ul și logurile PostgreSQL. Un volum existent nu reexecută `init-databases.sh`; schimbarea parolei dintr-un fișier nu schimbă parola rolului din bază.
- Dacă modifici fișierele montate ca Docker Configs, Swarm nu le modifică în loc. În acest setup local poți opri stack-ul, aștepta eliminarea config-urilor și recrea stack-ul, păstrând volumele. Schimbările realm-ului importat nu suprascriu un realm Keycloak deja existent; gestionează-l explicit prin consola Keycloak.
- Dacă folosești Java în afara Swarm, baza de date trebuie să fie accesibilă separat: configurează `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USER` și `DB_PASSWORD` sau un director configtree cu `spring.datasource.password`. Stack-ul nu publică PostgreSQL pe macOS; pornirea directă a JAR-ului nu beneficiază de DNS-ul intern Docker.
- Keycloak rulează cu `start-dev` și HTTP pentru laborator. Redis este doar pornit și protejat cu parolă; caching-ul și rate-limiting-ul nu sunt implementate. Nu există încă bucket, politici de upload sau cont aplicație MinIO.

## Referințe

- [Spring Boot: cerințe](https://docs.spring.io/spring-boot/system-requirements.html), [configtree pentru Secrets](https://docs.spring.io/spring-boot/reference/features/external-config.html#features.external-config.files.configtree), [Actuator](https://docs.spring.io/spring-boot/reference/actuator/endpoints.html).
- [Docker: stack în Swarm](https://docs.docker.com/engine/swarm/stack-deploy/), [variabile și limitele `.env`](https://docs.docker.com/compose/how-tos/environment-variables/variable-interpolation/), [Docker Secrets](https://docs.docker.com/engine/swarm/secrets/).
- [PostgreSQL: imaginea oficială](https://hub.docker.com/_/postgres), [Keycloak: containere](https://www.keycloak.org/server/containers), [import realm](https://www.keycloak.org/server/importExport).
- [MinIO: repository oficial](https://github.com/minio/minio) și [release-ul folosit](https://github.com/minio/minio/releases/tag/RELEASE.2025-09-07T16-13-09Z). Distribuția comunitară a fost arhivată; stack-ul păstrează componenta agreată folosind binarul oficial istoric, cu checksum verificat. Această versiune nu beneficiază de mentenanță comunitară curentă.
