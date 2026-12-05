# Concursuri SnapQuest — ghid pentru Milestone 2

Etapa extinde commitul Flutter SSO `83ea839`, deja creat și publicat, pe același branch `feature/backend-openapi-first`. Codul concursurilor rămâne necomis până la aprobare. `main`, `feature/project-setup` și Evaluation Service sunt păstrate.

## Contractul și fluxul

[Contractul OpenAPI](../contest-service/src/main/openapi/contest-api.yaml) precedă implementarea. Maven generează `ContestsApi`, `ContestCreateRequest` și `ContestResponse` în `target/generated-sources/openapi/src/main/java`. Acestea nu sunt editate manual sau versionate. Același YAML este servit Swagger UI la `/openapi/contest-api.yaml`.

| Metodă | Adresă | Acces | Succes |
| --- | --- | --- | --- |
| POST | `/api/v1/contests` | `organizer`, JWT valid | 201, corp și Location |
| GET | `/api/v1/contests` | Public | 200, inclusiv [] |
| GET | `/api/v1/contests/{contestId}` | Public | 200 |

Cele opt proprietăți și toate erorile sunt în [contractul aprobat](proposals/contest-api-v1.md). Profilurile PUT/GET `/api/v1/users/me` și health-check-urile rămân disponibile. GET public are explicit `security: []`; dacă se trimite totuși un Bearer invalid, Spring îl respinge cu 401.

```text
Flutter → Keycloak Authorization Code + PKCE → access token
        → PUT /users/me → GET /users/me → profil + roluri curente
        → formular → POST /contests (8 câmpuri, Bearer access token)
        → Spring Security (semnătură, emitent, timp, audiență, organizer)
        → ContestController → ContestService → ContestRepository → PostgreSQL
        → 201 + DTO + Location → GET listă → GET detalii
```

Organizatorul se caută numai prin subiectul autentificat. Flutter nu trimite `organizerId`. O cerere POST fără profil primește 409 și nu creează profil; inițializarea rămâne în fluxul de după login.

## Fișiere și responsabilități

Căile Java sunt relative la `contest-service/src/main/java/ro/snapquest/contest/`.

| Fișier / clasă | Rol |
| --- | --- |
| `contest-service/src/main/openapi/contest-api.yaml` | Cele trei operații și cele două DTO-uri noi; profilurile sunt păstrate |
| `controller/ContestController.java` | Implementează interfața generată; preia subiectul validat, construiește răspunsurile HTTP și Location |
| `controller/ContestExceptionHandler.java` | Transformă validarea, profilul lipsă, concursul absent și conexiunea DB indisponibilă în ProblemResponse; se aplică numai controllerului de concursuri |
| `service/ContestService.java` | Validare DTO, cele două comparații temporale, căutarea profilului, tranzacții de creare/citire |
| `service/InvalidContestException.java` | Interval temporal invalid |
| `service/OrganizerProfileRequiredException.java` | Profil absent, fără inițializare implicită |
| `service/ContestNotFoundException.java` | Identificator valid, concurs absent |
| `repository/ContestRepository.java` | Acces Spring Data JPA la concursuri |
| `entity/Contest.java` | Entitatea JPA și relația obligatorie cu UserProfile |
| `mapper/ContestMapper.java` | DTO ↔ entitate; OffsetDateTime ↔ Instant; UUID-ul organizatorului local |
| `config/SecurityConfiguration.java` | GET public, POST organizer, CORS pentru GET/POST și expunerea Location; validarea JWT existentă rămâne activă |
| `contest-service/src/main/resources/application.properties` | Respinge proprietățile JSON necunoscute; păstrează SQL init, validate, Secrets și JWT |
| `contest-service/src/main/resources/db/schema.sql` | Adaugă idempotent contests, fără ștergerea profilurilor sau a datelor |
| `ContestServiceTest`, `ContestSecurityTest` | Reguli, autorizare, HTTP și CORS în teste Java |
| `frontend/lib/models/contest.dart` | Model Dart, exact opt câmpuri trimise, validare și conversii locale/UTC |
| `frontend/lib/services/contest_api.dart` | GET public, POST cu access token, tratarea sigură a erorilor HTTP |
| `frontend/lib/pages/contest_list_page.dart` | Listă din API, încărcare, listă goală, reîncercare, creare și refresh |
| `frontend/lib/pages/contest_create_page.dart` | Formular organizer, validare, alegere Boolean obligatorie și POST |
| `frontend/lib/pages/contest_detail_page.dart` | GET independent și afișarea metadatelor persistate |
| `frontend/lib/auth/session_controller.dart` | Disponibilitatea butonului din rolurile profilului curent |
| `frontend/lib/app.dart`, `main.dart` | Injecția API-ului și navigarea din pagina existentă; login/logout/profil sunt păstrate |
| `frontend/test/contest_test.dart`, `contest_pages_test.dart` | Modele, client HTTP, formular, listă, detalii și regresia sesiunii |
| `tests/contests_e2e.py` | Code+PKCE, API și PostgreSQL reale, erori și restart Swarm |
| `tests/ContestsBrowserCheck.java`, `contests_browser_e2e.py` | Formular real Chrome/Flutter, Keycloak, CORS, repornire și verificare SQL |
| `infrastructure/.env.example` | Tagurile imaginilor acestei etape; serviciile, rețelele și volumele rămân aceleași |
| `README.md`, `contest-service/README.md`, `frontend/README.md` | Starea implementată, buildul pe macOS, Swagger, structura Dart și linkurile demonstrației |
| `docs/proposals/contest-api-v1.md` | Înlocuiește propunerea veche cu aprobarea efectivă: trei operații, opt câmpuri, citire publică și numai două comparații temporale |
| `docs/project-structure.md`, `docs/milestone-2.md` | Structura actuală și cerințele implementate pentru laborator |
| `docs/flutter-sso-verification.md` | Marchează corect raportul ca istoric al commitului deja publicat `83ea839` |
| `docs/contests-m2.md`, `docs/contests-verification.md`, `tests/README.md` | Explicația codului, pașii demonstrației și testele reproductibile, cu rezultate și limite explicite |

DTO-urile nu sunt entități. Maparea răspunsurilor are loc în tranzacție, pentru ca relația JPA lazy să nu ajungă în serializarea HTTP. Citirile folosesc tranzacții read-only și nu inițializează profiluri.

## Persistență

În aceeași bază `snapquest_contest`, `contests` are:

| Coloană | Tip / constrângere |
| --- | --- |
| id | UUID, primary key, generat de JPA |
| organizer_id | UUID NOT NULL, foreign key spre user_profiles.id, fără cascade delete |
| title | VARCHAR(200) NOT NULL, text netrivial |
| description | TEXT NOT NULL, maximum 5.000 caractere, text netrivial |
| registration_starts_at, registration_ends_at | TIMESTAMPTZ NOT NULL; start < end |
| judging_starts_at, judging_ends_at | TIMESTAMPTZ NOT NULL; start < end |
| public_vote_limit | INTEGER NOT NULL, >= 1 |
| allow_participant_voting | BOOLEAN NOT NULL, fără default |

`CREATE TABLE IF NOT EXISTS` adaugă tabela la pornire în volumul existent. `spring.sql.init.mode=always` aplică scriptul, iar `ddl-auto=validate` verifică maparea. Nu se recreează baza, profilurile sau volumul. Strategia este aceeași în Docker și în IntelliJ, cu o conexiune PostgreSQL configurată separat conform [opțiunilor existente](proposals/postgresql-schema-and-local-access.md). Scriptul nu este un sistem de migrare pentru viitoare modificări ale tabelelor existente.

## Rulare pe macOS și actualizarea stack-ului existent

Ai nevoie de Docker Desktop pornit, JDK 21, Maven și Flutter SDK. Instalarea permanentă și configurarea PATH sunt în [README frontend](../frontend/README.md#sdk-pe-macos). SDK-ul temporar verificat se află în `/private/tmp/snapquest-flutter-sdk` și nu este în Git.

Din rădăcina repository-ului, încarcă fișierul local existent, fără a-l suprascrie:

```sh
set -a
source infrastructure/.env
set +a
export CONTEST_IMAGE=snapquest/contest-service:contests
export FRONTEND_IMAGE=snapquest/frontend:contests
export FRONTEND_REPLICAS=1
```

Pentru stack-ul verificat aici, păstrează `STACK_NAME=snapquest-setup-check` și `SECRET_PREFIX=snapquest_setup_check`. Nu recrea Secrets. Construiește imaginile din sursele actuale:

```sh
mvn -f contest-service/pom.xml --batch-mode --no-transfer-progress clean verify
cd frontend
flutter pub get
flutter analyze
flutter test
cd ..
bash infrastructure/scripts/build-frontend.sh
docker build -t "$CONTEST_IMAGE" contest-service
docker build -t "$FRONTEND_IMAGE" frontend
docker stack config --compose-file infrastructure/stack.yml > /dev/null
```

Dacă SDK-ul nu este încă în PATH, exportă `FLUTTER_BIN=/private/tmp/snapquest-flutter-sdk/bin/flutter` pentru scriptul de build și folosește aceeași cale pentru analyze/test. URL-urile compilate trebuie să fie publice: `KEYCLOAK_PUBLIC_URL=http://localhost:8080`, `CONTEST_PUBLIC_URL=http://localhost:8081` în configurația locală. Nu folosi DNS Docker în browser.

Actualizează numai serviciile schimbate, păstrând toate volumele, Secrets și configurația realm-ului:

```sh
docker service update --no-resolve-image --force --detach=true --image "$CONTEST_IMAGE" "${STACK_NAME}_contest-service"
docker service update --no-resolve-image --force --detach=true --image "$FRONTEND_IMAGE" --replicas 1 "${STACK_NAME}_frontend"
docker stack services "$STACK_NAME"
bash tests/smoke-health.sh
```

Nu este necesară schimbarea Keycloak pentru concursuri: rolul organizer și clientul web există deja. Nu rula `docker stack rm`, nu șterge volumele și nu recrea PostgreSQL. Pentru un stack nou, urmează pașii Secrets/build/deploy din [README principal](../README.md); `docker stack deploy` nu face build și nu citește automat `.env`. Docker Configs existente sunt imutabile; această etapă nu le schimbă.

## Demonstrația din 11 decembrie 2026

1. Verifică `docker stack services "$STACK_NAME"`: Contest 1/1, frontend 1/1, Evaluation 2/2; rulează smoke-health.
2. Creează un utilizator demonstrativ: `python3 -B infrastructure/scripts/create-demo-user.py --role organizer`. Scriptul afișează calea fișierului privat cu datele de login. Nu partaja acel fișier și nu îl adăuga în Git. Conturile participant existente își păstrează rolurile.
3. Deschide **http://localhost:8088**, apasă **Concursuri** înainte de login: lista este publică. Revino cu săgeata din aplicație.
4. Apasă **Login** și autentifică-te în Keycloak cu organizatorul. Arată profilul și rolul organizer; Flutter a executat PUT și GET fără introducerea manuală a tokenului.
5. Apasă **Creează concurs**. Completează titlul și descrierea, limita `2`, apoi selectează explicit **Nepermis** sau **Permis** pentru votul participanților.
6. Pentru a arăta regulile aprobate, folosește ore locale: înscrieri `2026-12-10 10:00` → `2026-12-20 18:00`; jurizare `2026-12-15 10:00` → `2026-12-18 18:00`. Suprapunerea este permisă. Formularul trimite UTC cu offset, backendul compară momentele.
7. Apasă **Salvează concursul**. Arată mesajul de succes, noul concurs în listă și **Detalii**: descriere, perioade, limita și permisiunea stocate.
8. Repornește numai Contest: `docker service update --force --detach=true "${STACK_NAME}_contest-service"`. Așteaptă readiness cu `bash tests/smoke-health.sh`. Revino la profil cu săgețile, fă Logout și Login cu același cont; deschide lista și același concurs. Persistența și lipsa duplicatelor de profil sunt verificate și automat prin SQL.
9. Autentifică-te cu participant: butonul de creare lipsește, iar lista și detaliile rămân disponibile. Testul HTTP dovedește și 403 dacă un participant trimite POST direct.
10. Deschide **http://localhost:8081/swagger-ui.html**: tag-ul **Contests** arată cele trei operații. GET poate fi executat anonim. Pentru POST, apasă **Authorize**, folosește loginul Keycloak cu organizer și închide dialogul. Pentru un cont nou, execută mai întâi PUT din **Users**; altfel POST întoarce 409. Swagger folosește `snapquest-swagger`, Authorization Code + PKCE, fără secret. Nu include fragmentul curl cu Bearer în capturi.

Navigarea între paginile Flutter este în aplicație, fără rute persistente de deep-link pentru concursuri. După reload, intră din nou în Concursuri. La o eroare de transport în timpul POST, verifică lista înainte de a retrimite: POST nu este declarat idempotent. Datele testelor automate sunt eliminate după verificare; concursurile create manual rămân în baza persistentă.

Comenzile și rezultatele efectiv executate sunt în [raportul verificărilor](contests-verification.md) și [tests/README.md](../tests/README.md). Rulează testele E2E secvențial: unele repornesc Contest.

Nu sunt implementate fotografii, înscrieri, votare, jurizare, rezultate, clasamente, SnapPoints, caching sau rate-limiting. Cele două setări ale votului sunt configurație, fără voturi sau publicare de rezultate. Nu există editare sau ștergere. Nu estimăm procentul de realizare al aplicației fără o grilă de evaluare a laboratorului.
