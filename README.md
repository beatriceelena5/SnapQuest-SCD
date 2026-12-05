# SnapQuest – Sisteme Concurente și Distribuite

Platformă web distribuită pentru organizarea și evaluarea concursurilor fotografice, proiect universitar SCD 2026–2027.

`feature/project-setup` păstrează infrastructura validată la commitul `1286b4f`. Dezvoltarea continuă exclusiv pe `feature/backend-openapi-first`, unde Contest Service implementează autentificarea JWT, profilurile automate și concursurile OpenAPI-first. Milestone 2 este pe **11 decembrie 2026**.

Implementarea Keycloak/profiluri este publicată în commitul [`3cde8d8`](https://github.com/beatriceelena5/SnapQuest-SCD/commit/3cde8d855b8451074dc4b4500dadb9d516837679), iar integrarea Flutter SSO în [`83ea839`](https://github.com/beatriceelena5/SnapQuest-SCD/commit/83ea839). Etapa curentă adaugă crearea și citirea publică a concursurilor, fără commit sau push nou până la aprobare.

## Ce există în această etapă

- `contest-service`: Java 21 / Spring Boot 4.2.0, OpenAPI Generator 7.28.0 și springdoc 3.2.1; `PUT /api/v1/users/me` inițializează idempotent profilul, `GET` îl citește.
- `evaluation-service`: aceeași bază Spring Boot, cu **două replici în Swarm**.
- Profiluri persistate prin Spring Data JPA/Hibernate, fără duplicate la cereri concurente; backendurile folosesc baze și roluri PostgreSQL distincte.
- Spring Security OAuth2 Resource Server validează JWT-urile Keycloak, inclusiv audiența; profilurile necesită un rol SnapQuest, iar crearea concursurilor necesită organizer. Citirea concursurilor este publică. Swagger oferă login Authorization Code + PKCE.
- Keycloak, o singură instanță PostgreSQL, Redis și MinIO în stack.
- Aplicație Flutter Web reală: Login Keycloak cu Code + PKCE, inițializare automată PUT, citire GET, profil și Logout. Nginx servește aplicația în **o singură replică frontend**.
- Health-check-uri și instrucțiuni reproductibile pentru Docker Swarm local.
- Concursuri OpenAPI-first: POST numai pentru organizer, listă și detalii publice, formular Flutter, persistență JPA și verificare după restart. Exact opt câmpuri de creare aprobate; fără votare sau jurizare implementată.

Fluxul Flutter → Keycloak → JWT → Contest → PostgreSQL rulează în Swarm pentru profiluri și concursuri. **[Ghidul concursurilor și demonstrația M2](docs/contests-m2.md)** explică implementarea, schema și pașii exacți; [raportul concursurilor](docs/contests-verification.md) conține verificările acestei etape. Starea M2 este în [docs/milestone-2.md](docs/milestone-2.md).

**[Ghidul Keycloak și profilurilor](docs/keycloak-profiles.md)** explică autentificarea și tranzacțiile. Configurarea generatorului și IntelliJ este în [contest-service/README.md](contest-service/README.md), iar [contractul concursurilor](docs/proposals/contest-api-v1.md) este aprobat și implementat. Strategia SQL este idempotentă pentru profiluri și concursuri; [accesul local PostgreSQL din IntelliJ](docs/proposals/postgresql-schema-and-local-access.md) rămâne o alegere separată. [Raportul Flutter SSO](docs/flutter-sso-verification.md) păstrează verificările istorice ale commitului `83ea839`.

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

Branch-ul de lucru trebuie să fie `feature/backend-openapi-first`. Comenzile de mai jos nu schimbă branch-ul, remote-ul sau configurația Git. Dacă ai mai multe JDK-uri, poți selecta Java 21 doar în terminalul curent:

```sh
export JAVA_HOME="$(/usr/libexec/java_home -v 21)"
export PATH="$JAVA_HOME/bin:$PATH"
```

Pe Apple Silicon, imaginile trebuie să suporte `linux/arm64`; cele alese sunt verificate prin construirea/pornirea locală atunci când este posibil. Rezultatele efective sunt în [docs/verification.md](docs/verification.md).

## Instalarea Flutter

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

Nu este necesar să configurezi Android/iOS pentru acest proiect web. Proiectul a fost generat cu SDK-ul oficial Flutter **3.50.2 / Dart 3.14.2**; nu mai rula `flutter create` peste sursele implementate. Alternativa verificată de instalare din sursa oficială este în [frontend/README.md](frontend/README.md#sdk-pe-macos).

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

Faza `generate-sources` validează contractul Contest și generează interfețele/DTO-urile în `target/generated-sources`. `verify` execută testele Java pentru profiluri, concursuri și securitate, apoi împachetează aplicația. Verificarea separată `bash tests/openapi-generator-compatibility.sh` compilează interfața și DTO-ul unei fixture tehnice într-un proiect temporar, fără a le include în aplicație.

Pentru acest branch, după încărcarea `.env`, folosește un tag nou pentru Contest, păstrând imaginea prototipului:

```sh
export CONTEST_IMAGE=snapquest/contest-service:contests
export FRONTEND_IMAGE=snapquest/frontend:contests
```

Construiește imaginile:

```sh
docker build --tag "$CONTEST_IMAGE" contest-service
docker build --tag "$EVALUATION_IMAGE" evaluation-service
docker build --tag "$MINIO_IMAGE" infrastructure/minio
```

Dockerfile-urile au o etapă Maven/JDK pentru compilare și o etapă JRE pentru rulare. Aplicația rulează cu utilizator fără privilegii root. JAR-ul compilat pe host nu este necesar la `docker build`.

Imaginea MinIO se construiește separat din binarul publicat în release-ul oficial GitHub, verificat cu SHA-256 fixat în Dockerfile pentru ARM64 și AMD64. Registrul Quay a răspuns HTTP 401, iar Docker Hub a refuzat descărcarea imaginii istorice la verificare. Nu este necesar un compilator Go sau alt serviciu pentru acest build. MinIO rulează tot fără root.

Construiește și frontendul real înainte de deploy:

```sh
bash infrastructure/scripts/build-frontend.sh
docker build --tag "$FRONTEND_IMAGE" frontend
```

Scriptul folosește Flutter din PATH sau din `FLUTTER_BIN` și include URL-urile publice Keycloak/Contest din variabile. `frontend/build/web` rămâne ignorat de Git, dar este copiat în imaginea Nginx.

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
for secret_name in postgres_admin_password contest_db_password evaluation_db_password keycloak_db_password keycloak_admin_password redis_password minio_root_user minio_root_password; do
  docker secret create "${SECRET_PREFIX}_${secret_name}" "infrastructure/.secrets/${secret_name}"
done
```

La deploy-urile următoare păstrează aceleași Secrets; nu repeta crearea dacă există deja. Docker nu permite citirea înapoi a valorilor Secrets. Păstrează fișierele locale pentru accesul administrativ și pentru recuperare.

Pentru un stack nou, validează și lansează configurația:

```sh
docker stack config --compose-file infrastructure/stack.yml > /dev/null
docker stack deploy --compose-file infrastructure/stack.yml --resolve-image never "$STACK_NAME"
docker stack services "$STACK_NAME"
docker stack ps "$STACK_NAME" --no-trunc
```

`--resolve-image never` permite utilizarea imaginilor backend și MinIO construite local pe acest **singur nod**. Workerul poate descărca celelalte imagini ale infrastructurii dacă lipsesc. Pentru un cluster cu mai multe noduri va fi necesar un registry accesibil tuturor nodurilor; nu adăugăm un registry în acest proiect.

Starea așteptată după inițializare: Contest `1/1`, Evaluation **`2/2`**, PostgreSQL/Keycloak/Redis/MinIO `1/1`, frontend **`1/1`**. Swarm pornește serviciile independent; backendurile sau Keycloak se pot reporni până când PostgreSQL termină inițializarea. Urmărește progresul cu comenzile de mai sus.

Pentru stack-ul persistent deja creat, Docker Configs existente nu pot fi rescrise în loc. Folosește [actualizarea țintită a Contest și frontendului](frontend/README.md#build-și-swarm) și helperul administrativ pentru realm, fără oprirea bazelor sau a Evaluation. Mediul verificat folosește `STACK_NAME=snapquest-setup-check` și `SECRET_PREFIX=snapquest_setup_check`.

După pornirea Keycloak, aplică și configurația clienților în realm-ul persistent și creează explicit un utilizator demonstrativ:

```sh
python3 -B infrastructure/scripts/keycloak_admin.py
python3 -B infrastructure/scripts/create-demo-user.py --role participant
```

Credențialele sunt scrise numai într-un fișier privat ignorat de Git. Deschide frontendul pe `http://localhost:8088` și apasă Login. [Ghidul Flutter](frontend/README.md#demonstrație-milestone-2) descrie demonstrația; [ghidul backendului](docs/keycloak-profiles.md#demonstrație-prin-swagger-ui) păstrează și varianta Swagger. Politica de înregistrare publică nu este modificată.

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
| Frontend Flutter / Nginx | `http://localhost:8088` |

Administratorul Keycloak este `KEYCLOAK_ADMIN_USER`, iar parola se află în `infrastructure/.secrets/keycloak_admin_password`. Contul MinIO este în fișierele `minio_root_user` și `minio_root_password`. Deschide local fișierele când ai nevoie de autentificare; nu le copia în documentație sau capturi de ecran.

## Verificarea frontendului

Sursele sunt deja generate și implementate. Pentru verificare:

```sh
cd frontend
flutter analyze
flutter test
cd ..
STACK_NAME=snapquest-setup-check python3 -B tests/flutter_web_e2e.py
```

`.env.example` activează `FRONTEND_REPLICAS=1`; păstrează această valoare și în configurația locală folosită. Nginx este inclus în imaginea `frontend`, fără un serviciu separat. Browserul folosește URL-uri publice. Contest permite CORS numai pentru originile exacte `FRONTEND_PUBLIC_URL` și `FRONTEND_DEV_URL`, cu GET/PUT și antetele necesare, fără wildcard și fără autentificare prin cookie.

## PostgreSQL, rețele și persistență

Există o singură instanță PostgreSQL, fără port public, cu baze și roluri distincte:

| Componentă | Bază de date | Utilizator implicit |
| --- | --- | --- |
| Contest | `snapquest_contest` | `snapquest_contest` |
| Evaluation | `snapquest_evaluation` | `snapquest_evaluation` |
| Keycloak | `snapquest_keycloak` | `snapquest_keycloak` |

Fiecare rol are acces doar la baza proprie și nu este superuser. Nu există legături SQL sau chei străine între bazele microserviciilor; relațiile conceptuale din M1 vor fi tratate la implementarea API-urilor. Contest aplică acum scriptul idempotent `db/schema.sql` pentru `user_profiles`, apoi Hibernate validează schema. Inițializarea bazei PostgreSQL și schema aplicației sunt pași separați.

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
- Dacă modifici fișierele montate ca Docker Configs, Swarm nu le modifică în loc. În acest setup local poți opri stack-ul, aștepta eliminarea config-urilor și recrea stack-ul, păstrând volumele. Schimbările realm-ului importat nu suprascriu un realm Keycloak deja existent; pentru clienți și audiența API rulează `python3 -B infrastructure/scripts/keycloak_admin.py`.
- Dacă folosești Java în afara Swarm, baza de date trebuie să fie accesibilă separat: configurează `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USER` și `DB_PASSWORD` sau un director configtree cu `spring.datasource.password`. Stack-ul nu publică PostgreSQL pe macOS; pornirea directă a JAR-ului nu beneficiază de DNS-ul intern Docker.
- Keycloak rulează cu `start-dev` și HTTP pentru laborator. Redis este doar pornit și protejat cu parolă; caching-ul și rate-limiting-ul nu sunt implementate. Nu există încă bucket, politici de upload sau cont aplicație MinIO.

## Referințe

- [Spring Boot: cerințe](https://docs.spring.io/spring-boot/system-requirements.html), [configtree pentru Secrets](https://docs.spring.io/spring-boot/reference/features/external-config.html#features.external-config.files.configtree), [Actuator](https://docs.spring.io/spring-boot/reference/actuator/endpoints.html).
- [Docker: stack în Swarm](https://docs.docker.com/engine/swarm/stack-deploy/), [variabile și limitele `.env`](https://docs.docker.com/compose/how-tos/environment-variables/variable-interpolation/), [Docker Secrets](https://docs.docker.com/engine/swarm/secrets/).
- [PostgreSQL: imaginea oficială](https://hub.docker.com/_/postgres), [Keycloak: containere](https://www.keycloak.org/server/containers), [import realm](https://www.keycloak.org/server/importExport).
- [MinIO: repository oficial](https://github.com/minio/minio) și [release-ul folosit](https://github.com/minio/minio/releases/tag/RELEASE.2025-09-07T16-13-09Z). Distribuția comunitară a fost arhivată; stack-ul păstrează componenta agreată folosind binarul oficial istoric, cu checksum verificat. Această versiune nu beneficiază de mentenanță comunitară curentă.
