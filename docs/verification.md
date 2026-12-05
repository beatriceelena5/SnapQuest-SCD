# Verificări executate – 3 decembrie 2026

## Mediu

- macOS 26.5.2, Apple Silicon (`aarch64` / `linux/arm64` în Docker).
- Amazon Corretto Java 21.0.11, Maven local și wrapper 3.9.16.
- Docker Engine 29.5.2 în Docker Desktop, 10 CPU și aproximativ 8 GB RAM alocați.
- Branch: `feature/project-setup`; remote-ul Git a rămas neschimbat.
- Flutter și Dart nu sunt în PATH. Nu au fost instalate și nu au fost fabricate fișiere generate de Flutter.

## Compilare și imagini

| Comandă / verificare | Rezultat |
| --- | --- |
| `mvn ... maven-wrapper-plugin:3.3.4:wrapper -Dmaven=3.9.16 -Dtype=only-script` în Contest | PASS; wrapper oficial generat și copiat în Evaluation |
| `./mvnw --batch-mode --no-transfer-progress -Dmaven.repo.local=/private/tmp/snapquest-maven-repository verify`, în fiecare backend | PASS; ambele JAR-uri compilate și împachetate |
| `docker build --tag snapquest/contest-service:setup contest-service` | PASS, ARM64 |
| `docker build --quiet --tag snapquest/evaluation-service:setup evaluation-service` | PASS, ARM64 |
| `docker build --quiet --tag snapquest/minio:RELEASE.2025-09-07T16-13-09Z infrastructure/minio` | PASS, descărcare oficială și SHA-256 ARM64 verificat |
| `docker run --rm --entrypoint nginx --mount type=bind,source=.../frontend/nginx/default.conf,target=/etc/nginx/conf.d/default.conf,readonly nginx:1.30.0-alpine -t` | PASS, configurație Nginx validă |

Maven a raportat explicit `No tests to run`: acestea sunt verificări de compilare, nu teste unitare de business. Dependențele Maven descărcate pentru verificare au fost păstrate într-un cache temporar separat. Nu au fost adăugate dependențe de test sau baze de date substitut.

## Configurație statică și Git

- `docker stack config --compose-file infrastructure/stack.yml`, după exportarea variabilelor din `.env.example`: **PASS**, format acceptat de CLI-ul Swarm, cu cele două replici Evaluation și frontend `0`.
- Aceeași comandă cu `POSTGRES_IMAGE` eliminat din mediu: refuzată cu cod nenul, conform așteptării.
- `bash -n` / `sh -n` pentru toate scripturile din `infrastructure/` și `tests/`: **PASS**.
- Parsarea ambelor `pom.xml` cu biblioteca XML standard Python și parsarea realm-ului cu biblioteca JSON: **PASS**.
- `git diff --check`: **PASS**.
- `git check-ignore`: PDF-ul M1, `.env`, `.secrets/`, `target/` și `frontend/build/` sunt ignorate; Markdown din `docs/`, `.env.example` și viitorul `pubspec.lock` pot fi versionate.
- Valorile parolelor generate au fost comparate cu toate fișierele versionate sau neignorate: nicio parolă găsită în fișierele care pot intra în Git.

## Test real în Docker Swarm

Swarm era inactiv și a fost inițializat ca manager pe un singur nod cu `docker swarm init`. Tokenul worker afișat la inițializare a fost rotit fără afișarea noii valori.

Au fost generate fișiere locale cu `bash infrastructure/scripts/create-secrets.sh` și înregistrate opt Docker Secrets cu prefixul de test. Configurația folosită:

```sh
set -a
source infrastructure/.env.example
set +a
export STACK_NAME=snapquest-setup-check
export SECRET_PREFIX=snapquest_setup_check
docker stack deploy --compose-file infrastructure/stack.yml --resolve-image never "$STACK_NAME"
```

Deploy-ul real a fost acceptat, inclusiv fișierele montate prin Docker Configs și Secrets externe. Nu s-au folosit `docker compose up`, `build:` în stack sau încărcare implicită `.env`.

| Serviciu | Replici finale | Container health |
| --- | --- | --- |
| Contest | 1/1 | healthy |
| Evaluation | 2/2 | ambele healthy |
| PostgreSQL | 1/1 | healthy |
| Keycloak | 1/1 | healthy |
| Redis | 1/1 | healthy, PING autentificat |
| MinIO | 1/1 | healthy |
| Frontend | 0/0 | intenționat inactiv până la generarea Flutter |

Backendurile au avut câte o încercare inițială eșuată înainte de disponibilitatea PostgreSQL. Politica de restart Swarm le-a repornit; toate au rămas sănătoase după inițializare. Stack-ul nu presupune o ordine de pornire a componentelor.

### Health backenduri

`bash tests/smoke-health.sh`: **6 verificări PASS**:

- Contest: `/actuator/health`, `/actuator/health/liveness`, `/actuator/health/readiness`.
- Evaluation: aceleași trei endpointuri.

Au fost verificate răspunsul HTTP și JSON `status=UP`. Conexiunile PostgreSQL au funcționat cu parolele montate ca `spring.datasource.password`, fără parole în mediul stack-ului.

Separat, `docker service ps` a confirmat două task-uri Evaluation active. Fiecare container Evaluation a fost inspectat și interogat direct cu `docker exec ... curl http://127.0.0.1:8080/actuator/health/readiness`: **ambele UP**, nu doar endpointul echilibrat al serviciului.

### Izolare PostgreSQL

```sh
STACK_NAME=snapquest-setup-check bash tests/database-isolation.sh
```

**18 verificări PASS**: pentru fiecare dintre cei trei utilizatori s-au verificat conectarea la baza proprie, absența privilegiilor administrative și refuzul accesului la celelalte două baze, `postgres` și `template1`. Autentificarea a folosit TCP și parola proprie, nu conexiunea locală de încredere prin socket.

Testul a rulat `psql` în containerul PostgreSQL al stack-ului; nu a creat o a doua instanță. Containerele PostgreSQL preexistente pe sistem nu au fost folosite de SnapQuest.

### Keycloak

- `curl --fail http://localhost:8080/realms/snapquest/.well-known/openid-configuration`: **PASS**; issuer-ul este `http://localhost:8080/realms/snapquest`.
- Verificare suplimentară cu Python `urllib` prin API-ul administrativ local, folosind parola din fișier și păstrând tokenul doar în memorie: **PASS** pentru cele patru roluri M1, client public, Authorization Code, PKCE S256, Direct Access Grants/Implicit Flow dezactivate și redirect-uri/origini substituite corect pentru porturile 8088/5173.
- Health-check-ul intern pe portul 9000: **healthy**.

Aceste verificări validează serverul și configurația realm-ului. Nu reprezintă un test al SSO în Flutter sau al validării JWT în backenduri, care nu sunt implementate încă.

### MinIO și problema distribuției

Prima imagine propusă, `quay.io/minio/minio:RELEASE.2025-09-07T16-13-09Z`, nu a putut fi descărcată: `docker pull` a primit **HTTP 401 Unauthorized**. Încercarea `minio/minio` pe Docker Hub a primit **pull access denied**. Aceste erori au fost reproduse cu acces la motorul Docker, în afara sandboxului.

Soluția inclusă în proiect construiește imaginea aceleiași componente din [binarul oficial GitHub](https://github.com/minio/minio/releases/tag/RELEASE.2025-09-07T16-13-09Z), verificat cu suma publicată SHA-256. Nu folosește un fork, registry neoficial sau compilator Go. Checksum-urile ARM64 și AMD64 sunt fixate în Dockerfile; build-ul și pornirea au fost executate efectiv pe ARM64.

- `curl --fail http://localhost:9000/minio/health/live`: **PASS**, HTTP 200.
- Container health: **healthy**.
- `docker exec ... /usr/local/bin/minio --version`: `RELEASE.2025-09-07T16-13-09Z`, commit `07c3a429bfed433e49018cb0f78a52145d4bedeb`, `linux/arm64`.

MinIO comunitar este arhivat, conform [repository-ului oficial](https://github.com/minio/minio). Aceasta rămâne o limitare a versiunii istorice folosite, chiar dacă build-ul și rularea locală au trecut.

## Ce nu este verificat sau implementat

- Generarea proiectului Flutter, `flutter analyze`, `flutter test`, `flutter build web`, build-ul imaginii frontend și servirea aplicației Flutter: **amânate**, SDK indisponibil în PATH. Doar configurația Nginx a fost verificată în imaginea reală.
- Mac Intel / Linux AMD64: checksum-ul oficial este configurat pentru MinIO, dar build-ul și rularea pe această arhitectură nu au fost executate.
- Cluster cu mai multe noduri, registry distribuit și toleranță la pierderea nodului: în afara setup-ului local solicitat.
- Login în aplicație, autorizare, profil automat, persistarea unei entități prin ORM, upload, voturi, jurizare, SnapPoints și funcționalități Redis: nu sunt implementate și nu sunt raportate ca teste trecute.

## Starea resurselor locale

După verificare, stack-ul `snapquest-setup-check` este oprit prin `docker stack rm`. Swarm rămâne activ; imaginile construite, fișierele locale ignorate, cele opt Secrets externe `snapquest_setup_check_*` și cele trei volume de test sunt păstrate. Porturile aplicației sunt eliberate pentru deploy-ul normal cu `STACK_NAME=snapquest`.

Nu au fost făcute commit, push, merge, modificări pe `main`, schimbări de remote sau configurări Git globale. Nu au fost modificate containerele PostgreSQL preexistente.
