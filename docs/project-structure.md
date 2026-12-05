# Structura și configurația proiectului

## Directoare

```text
SnapQuest-SCD/
├── .gitignore
├── README.md
├── contest-service/
│   ├── pom.xml
│   ├── Dockerfile, .dockerignore
│   ├── README.md
│   └── src/
│       ├── main/
│       │   ├── openapi/contest-api.yaml
│       │   ├── java/ro/snapquest/contest/
│       │   │   ├── ContestServiceApplication.java
│       │   │   ├── controller/ (UserProfileController, ApiExceptionHandler,
│       │   │   │                ContestController, ContestExceptionHandler)
│       │   │   ├── service/ (UserProfileService, ProfileNotFoundException,
│       │   │   │             ContestService și excepțiile concursurilor)
│       │   │   ├── repository/ (UserProfileRepository, ContestRepository)
│       │   │   ├── entity/ (UserProfile, Contest)
│       │   │   ├── mapper/ (UserProfileMapper, ContestMapper)
│       │   │   └── config/ (SecurityConfiguration, KeycloakRoleConverter,
│       │   │               ProblemResponses, OpenApiResourceConfiguration)
│       │   └── resources/
│       │       ├── application.properties
│       │       └── db/schema.sql
│       └── test/java/ro/snapquest/contest/
│           ├── config/ (ProfileSecurityTest, ContestSecurityTest)
│           └── service/ (UserProfileServiceTest, ContestServiceTest)
├── evaluation-service/
│   ├── pom.xml, mvnw, mvnw.cmd, .mvn/wrapper/maven-wrapper.properties
│   ├── Dockerfile, .dockerignore
│   └── src/main/
│       ├── java/ro/snapquest/evaluation/EvaluationServiceApplication.java
│       └── resources/application.yml
├── frontend/
│   ├── README.md, Dockerfile, .dockerignore, .gitignore, .metadata
│   ├── pubspec.yaml, pubspec.lock, analysis_options.yaml
│   ├── lib/
│   │   ├── main.dart, app.dart
│   │   ├── config/app_config.dart
│   │   ├── auth/ (authentication_service, oidc_authentication_service, session_controller)
│   │   ├── models/ (user_profile.dart, contest.dart)
│   │   ├── services/ (profile_api.dart, contest_api.dart)
│   │   └── pages/ (login_page, profile_page, contest_list_page,
│   │               contest_create_page, contest_detail_page)
│   ├── web/ (index.html, manifest.json, favicon.png, icons/, auth/callback.html, auth/callback.js)
│   ├── test/ (app_test, session_controller_test, contest_test,
│   │          contest_pages_test, helpers/fake_authentication)
│   └── nginx/default.conf
├── infrastructure/
│   ├── .env.example
│   ├── stack.yml
│   ├── scripts/ (create-secrets.sh, keycloak_admin.py, create-demo-user.py, build-frontend.sh)
│   ├── postgres/init-databases.sh
│   ├── keycloak/start.sh, healthcheck.sh, snapquest-realm.json
│   ├── minio/Dockerfile, .dockerignore, start.sh
│   └── redis/start.sh
├── docs/
│   ├── project-structure.md
│   ├── milestone-2.md
│   ├── verification.md
│   ├── openapi-first-verification.md
│   ├── keycloak-profiles.md
│   ├── keycloak-profiles-verification.md
│   ├── flutter-sso-verification.md
│   ├── contests-m2.md
│   ├── contests-verification.md
│   └── proposals/
│       ├── contest-api-v1.md
│       └── postgresql-schema-and-local-access.md
└── tests/
    ├── README.md
    ├── smoke-health.sh
    ├── database-isolation.sh
    ├── smoke-contest-openapi.sh
    ├── openapi-generator-compatibility.sh
    ├── keycloak_profile_e2e.py
    ├── SwaggerUiBrowserCheck.java
    ├── FlutterWebBrowserCheck.java
    ├── flutter_web_e2e.py
    ├── contests_e2e.py
    ├── contests_browser_e2e.py
    ├── ContestsBrowserCheck.java
    └── fixtures/openapi-generator-compatibility.yaml
```

Structura Flutter a fost creată cu `flutter create` din SDK-ul oficial, apoi au fost implementate autentificarea, profilul, concursurile și testele. Cele șase pachete Contest conțin implementări funcționale; nu există clase sau pachete goale create pentru a simula structura. Testele Java sunt în `contest-service/src/test/java`; verificările între componente sunt în `tests/`. Sursele generate Java rămân sub `contest-service/target/generated-sources`, iar buildurile Flutter în `frontend/build`, ambele ignorate de Git.

## Flutter și integrarea browserului

`OidcAuthenticationService` adaptează `oidc` la clientul public `snapquest-web`, cu Code + PKCE S256, redirect în aceeași filă și logout OIDC. Callback-ul static verifică cererea și întoarcerea în aceeași origine, apoi lasă bibliotecii validarea rezultatului. `SessionController` gestionează încărcarea, profilul și erorile; după autentificare cere access tokenul și apelează `ProfileApi.initialize` urmat de `getCurrent`. `UserProfile` Dart reprezintă cele cinci câmpuri aprobate; pagina afișează username, email și roluri din GET.

`AppConfig` citește emitentul și API-ul din `--dart-define`, cu URL-uri publice accesibile browserului. Nginx servește buildul real și callback-ul în containerul frontend existent, fără proxy sau serviciu nou. Contest aplică CORS înainte de autentificare: numai originile exacte `FRONTEND_PUBLIC_URL` și `FRONTEND_DEV_URL`; GET/PUT pentru profil, GET/POST pentru colecția de concursuri, numai GET pentru detalii. Preflight nu necesită JWT. [Ghidul frontendului](../frontend/README.md) și [ghidul concursurilor](contests-m2.md) detaliază configurația și demonstrația.

## Backenduri

Fiecare `pom.xml` definește un proiect Maven independent cu Java 21 și Spring Boot 4.2.0. Web MVC oferă serverul HTTP; Actuator oferă endpointurile de health; Spring Data JPA include Hibernate; driverul PostgreSQL permite conexiunea la baza proprie. Contest include acum OAuth2 Resource Server. Nu există clienți Redis sau MinIO implementați în backenduri.

Contest adaugă Bean Validation, springdoc 3.2.1 și OpenAPI Generator 7.28.0. Contractul unic din `src/main/openapi/contest-api.yaml` este validat în `generate-sources`; interfețele `UsersApi`, `ContestsApi` și DTO-urile ajung în `target/generated-sources/openapi/src/main/java`. Contractul definește PUT/GET `/api/v1/users/me`, POST/GET `/api/v1/contests` și GET `/api/v1/contests/{contestId}`. Swagger UI citește copia YAML împachetată în resursele statice, cu substituția URL-urilor OIDC pentru mediul curent. [Ghidul Contest](../contest-service/README.md) explică opțiunile și importul în IntelliJ.

Clasa `*ServiceApplication` pornește Spring Boot. Actuator implementează endpointurile de health; nu este necesar un controller scris special pentru acestea.

`application.properties` în Contest și `application.yml` în Evaluation configurează conexiunea prin `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USER` și, pentru rulare directă, `DB_PASSWORD`. În Swarm, Secret-ul este montat cu numele `spring.datasource.password`; `spring.config.import=optional:configtree:/run/secrets/` transformă numele fișierului în proprietate Spring. Nu este necesară includerea parolei în variabilele stack-ului sau în imagine.

Contest aplică `db/schema.sql` idempotent la pornire și folosește `ddl-auto=validate`. `UserProfile` și `Contest`, împreună cu repository-urile Spring Data, demonstrează scriere/citire reală prin ORM, inclusiv concurența profilurilor și persistența după repornire. `contests.organizer_id` referă obligatoriu profilul local în aceeași bază. Evaluation păstrează `ddl-auto: none`; nu este modificat în această etapă.

Pool-ul Hikari este limitat la cinci conexiuni per proces, inclusiv per replică Evaluation. `open-in-view: false` evită păstrarea contextului JPA pe durata serializării HTTP. Doar `health` este expus din Actuator. Readiness include baza de date; liveness nu depinde de ea.

Contest consumă configurația Keycloak pentru validarea JWT și descărcarea cheilor JWK prin DNS Docker. Adresele celuilalt microserviciu, MinIO și Redis rămân pregătite pentru integrarea ulterioară; simpla lor prezență nu reprezintă funcționalitate implementată.

Dockerfile-urile compilează JAR-ul într-o etapă Maven și îl rulează într-o etapă Java 21 JRE. `curl` este folosit doar pentru health-check. Utilizatorul procesului Java are UID/GID 10001, fără privilegii root. Contest folosește Maven direct și nu mai are Wrapper. Evaluation păstrează wrapperul existent, generat cu Maven Wrapper 3.3.4 pentru Maven 3.9.16.

## PostgreSQL și izolarea bazelor

O singură instanță PostgreSQL găzduiește trei baze logice: `snapquest_contest`, `snapquest_evaluation`, `snapquest_keycloak`. Bazele administrative/template create de PostgreSQL sunt interne motorului, nu componente suplimentare.

Scriptul de inițializare creează câte un rol LOGIN fără drepturi administrative, îi atribuie propria bază și revocă accesul `PUBLIC` atât la baze, cât și la schema `public`. Revocă și dreptul implicit CONNECT la bazele de mentenanță. Administratorul PostgreSQL rămâne separat și nu este folosit de aplicații.

Variabilele `psql` sunt citate ca identificatori (`:"db_user"`) și literali (`:'db_password'`), fără concatenarea parolelor în SQL. Scriptul rulează automat doar la prima inițializare a volumului. Rotația parolelor și migrațiile de business nu sunt implementate în această etapă.

Separarea bazelor înseamnă că nu vor exista chei străine între tabelele celor două servicii. Relațiile din diagrama conceptuală M1 rămân responsabilități logice; comunicarea și verificările între servicii vor fi stabilite la implementare.

## Rețele overlay

| Rețea | Membri | Scop |
| --- | --- | --- |
| `api` | Contest, Evaluation | REST între microservicii, când va fi implementat |
| `identity` | Contest, Evaluation, Keycloak | Cheile JWK pentru Contest; integrarea Evaluation ulterioară |
| `contest_data` | Contest, PostgreSQL | Acces la baza Contest |
| `evaluation_data` | Evaluation, PostgreSQL | Acces la baza Evaluation |
| `identity_data` | Keycloak, PostgreSQL | Persistența Keycloak |
| `cache` | Evaluation, Redis | Cache/rate-limiting viitoare |
| `storage` | Contest, MinIO | Stocarea fotografiilor, ulterior |
| `web` | Frontend | Servirea aplicației în browser |

Rețelele de date, cache și stocare au `internal: true`. PostgreSQL și Redis nu publică porturi pe host. Separarea rețelelor limitează conectivitatea; drepturile PostgreSQL asigură izolarea bazelor în instanța comună. Un PostgreSQL comun poate asculta pe cele trei rețele de date, dar verifică rolul și baza solicitată la fiecare conexiune.

Numele serviciilor (`postgres`, `keycloak`, `redis`, `minio`, `contest-service`, `evaluation-service`) sunt numele DNS Docker. Adresele sunt transmise aplicațiilor prin variabile de mediu. Porturile interne nu trebuie confundate cu cele publicate pe macOS.

Frontendul rulează în browserul utilizatorului. Acesta necesită URL-uri publice, nu DNS Docker. Emitentul OIDC validat de Contest este URL-ul public Keycloak, iar cheile JWT se descarcă prin URL-ul intern configurat separat. Validarea emitentului rămâne activă.

## Keycloak, Redis și MinIO

Realm-ul `snapquest` conține rolurile din M1: `participant`, `organizer`, `evaluator`, `administrator`. Conturile demonstrative se creează explicit cu `create-demo-user.py`, fără credențiale versionate sau atribuiri automate de roluri. Pentru concursuri, aprobarea cere organizer la creare și permite citirea publică a metadatelor. Nu există alte operații sau permisiuni de concurs implementate.

Clienții `snapquest-web` și `snapquest-swagger` sunt publici, cu Authorization Code și PKCE S256. Nu conțin client secret. Implicit Flow și Direct Access Grants sunt dezactivate. Ambii primesc audiența `contest-service` în tokenul de acces. Clientul web are callback-uri exacte `/auth/callback.html` pentru porturile 8088 și 5173, inclusiv ca redirect după logout; Swagger păstrează callback-ul său. Startul `start-dev --import-realm` este destinat laboratorului local. Health-check-ul folosește portul intern de management 9000 și Bash, deoarece imaginea Keycloak nu include curl.

Scriptul de pornire Keycloak citește doar parolele bazei sale și ale administratorului bootstrap. Baza Keycloak păstrează realm-ul și utilizatorii. Modificările fișierului de import nu suprascriu automat un realm deja existent; `keycloak_admin.py` reconciliază clienții în acel realm, păstrând politica de înregistrare publică. [Ghidul profilurilor](keycloak-profiles.md) explică pașii.

Redis pornește cu parolă din Secret și AOF pe un volum persistent. Niciun backend nu primește încă parola Redis, deoarece nu există client Redis implementat. Scriptul de pornire reutilizează entrypoint-ul oficial pentru executarea serverului fără root.

MinIO se construiește local din binarul oficial GitHub al release-ului `RELEASE.2025-09-07T16-13-09Z`, cu SHA-256 fixat pentru ARM64/AMD64. Imaginile istorice Quay și Docker Hub nu au putut fi descărcate la verificare. Dockerfile-ul nu compilează MinIO și nu necesită Go. Wrapperul `minio/start.sh` citește fișierele indicate de `MINIO_ROOT_USER_FILE` și `MINIO_ROOT_PASSWORD_FILE`, apoi pornește binarul oficial. Procesul rulează fără root și păstrează obiectele în volum. Nu sunt create bucket-uri sau politici. Contest nu primește credențialele root MinIO; un cont cu permisiuni adecvate va fi necesar la implementarea uploadului.

## Secrets, Configs și volume

`create-secrets.sh` generează numai fișiere locale. Înregistrarea lor în Swarm este un pas explicit din README. Fiecare componentă primește doar Secrets necesare: PostgreSQL cele patru parole DB, fiecare backend propria parolă DB, Keycloak parola DB și cea de bootstrap, Redis propria parolă, MinIO propriile credențiale.

Docker Configs transportă scripturile și realm-ul, care nu conțin parole. Aceste fișiere sunt versionate. Secrets sunt externe stack-ului și rămân după `docker stack rm`.

PostgreSQL, Redis și MinIO au volume locale persistente și sunt plasate pe manager pentru acest setup cu un singur nod. Nu există replicare a datelor sau stocare distribuită; numai Evaluation este replicat. Configurația cu două replici nu implementează de la sine controlul concurenței descris în M1.
