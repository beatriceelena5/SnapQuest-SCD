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
│   └── src/main/
│       ├── openapi/contest-api.yaml
│       ├── java/ro/snapquest/contest/ContestServiceApplication.java
│       └── resources/application.properties
├── evaluation-service/
│   ├── pom.xml, mvnw, mvnw.cmd, .mvn/wrapper/maven-wrapper.properties
│   ├── Dockerfile, .dockerignore
│   └── src/main/
│       ├── java/ro/snapquest/evaluation/EvaluationServiceApplication.java
│       └── resources/application.yml
├── frontend/
│   ├── README.md, Dockerfile, .dockerignore
│   └── nginx/default.conf
├── infrastructure/
│   ├── .env.example
│   ├── stack.yml
│   ├── scripts/create-secrets.sh
│   ├── postgres/init-databases.sh
│   ├── keycloak/start.sh, healthcheck.sh, snapquest-realm.json
│   ├── minio/Dockerfile, .dockerignore, start.sh
│   └── redis/start.sh
├── docs/
│   ├── project-structure.md
│   ├── milestone-2.md
│   ├── verification.md
│   ├── openapi-first-verification.md
│   └── proposals/
│       ├── contest-api-v1.md
│       └── postgresql-schema-and-local-access.md
└── tests/
    ├── README.md
    ├── smoke-health.sh
    ├── database-isolation.sh
    ├── smoke-contest-openapi.sh
    ├── openapi-generator-compatibility.sh
    └── fixtures/openapi-generator-compatibility.yaml
```

`frontend/lib/`, `frontend/web/`, manifestul Flutter și testele sale vor apărea după `flutter create`, fără generare manuală. Structura agreată pentru codul manual Contest este `controller`, `service`, `repository`, `entity`, `mapper`, `config`; pachetele apar când conțin implementări necesare. Nu există clase sau pachete goale create pentru a simula această structură. Testele Java viitoare vor aparține fiecărui microserviciu în `src/test/java`; verificările între componente sunt în `tests/`.

## Backenduri

Fiecare `pom.xml` definește un proiect Maven independent cu Java 21 și Spring Boot 4.2.0. Web MVC oferă serverul HTTP; Actuator oferă endpointurile de health; Spring Data JPA include Hibernate; driverul PostgreSQL permite conexiunea la baza proprie. Nu există dependențe Redis, MinIO sau OAuth2 în backenduri încă.

Contest adaugă Bean Validation, springdoc 3.2.1 și OpenAPI Generator 7.28.0. Contractul unic din `src/main/openapi/contest-api.yaml` este validat în `generate-sources`; viitoarele interfețe/DTO-uri ajung în `target/generated-sources/openapi/src/main/java`, ignorat de Git. Contractul executabil are deocamdată `paths: {}`. Swagger UI citește copia YAML împachetată în resursele statice. [Ghidul Contest](../contest-service/README.md) explică opțiunile și importul în IntelliJ.

Clasa `*ServiceApplication` pornește Spring Boot. Actuator implementează endpointurile de health; nu este necesar un controller scris special pentru acestea.

`application.properties` în Contest și `application.yml` în Evaluation configurează conexiunea prin `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USER` și, pentru rulare directă, `DB_PASSWORD`. În Swarm, Secret-ul este montat cu numele `spring.datasource.password`; `spring.config.import=optional:configtree:/run/secrets/` transformă numele fișierului în proprietate Spring. Nu este necesară includerea parolei în variabilele stack-ului sau în imagine.

`ddl-auto: none` împiedică Hibernate să creeze/modifice schema. Nu sunt definite entități sau repositories de business. Conectarea prin Hibernate nu demonstrează încă persistarea unei entități prin ORM; aceasta este o cerință M2 rămasă.

Pool-ul Hikari este limitat la cinci conexiuni per proces, inclusiv per replică Evaluation. `open-in-view: false` evită păstrarea contextului JPA pe durata serializării HTTP. Doar `health` este expus din Actuator. Readiness include baza de date; liveness nu depinde de ea.

Adresele pentru Keycloak, celălalt microserviciu, MinIO sau Redis din stack sunt pregătite pentru integrare, dar nu sunt consumate de clienți Java încă. Nu se pretinde conectivitate funcțională cu aceste componente pe baza simplului fapt că există o variabilă de mediu.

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
| `identity` | Contest, Evaluation, Keycloak | Integrarea OIDC viitoare |
| `contest_data` | Contest, PostgreSQL | Acces la baza Contest |
| `evaluation_data` | Evaluation, PostgreSQL | Acces la baza Evaluation |
| `identity_data` | Keycloak, PostgreSQL | Persistența Keycloak |
| `cache` | Evaluation, Redis | Cache/rate-limiting viitoare |
| `storage` | Contest, MinIO | Stocarea fotografiilor, ulterior |
| `web` | Frontend | Servirea aplicației în browser |

Rețelele de date, cache și stocare au `internal: true`. PostgreSQL și Redis nu publică porturi pe host. Separarea rețelelor limitează conectivitatea; drepturile PostgreSQL asigură izolarea bazelor în instanța comună. Un PostgreSQL comun poate asculta pe cele trei rețele de date, dar verifică rolul și baza solicitată la fiecare conexiune.

Numele serviciilor (`postgres`, `keycloak`, `redis`, `minio`, `contest-service`, `evaluation-service`) sunt numele DNS Docker. Adresele sunt transmise aplicațiilor prin variabile de mediu. Porturile interne nu trebuie confundate cu cele publicate pe macOS.

Frontendul rulează în browserul utilizatorului. Acesta necesită URL-uri publice, nu DNS Docker. Emitentul OIDC va rămâne URL-ul public Keycloak; un endpoint intern pentru cheile JWT poate fi configurat separat la integrarea resource server-elor, fără eliminarea validării emitentului.

## Keycloak, Redis și MinIO

Realm-ul `snapquest` conține rolurile din M1: `participant`, `organizer`, `evaluator`, `administrator`. Acestea sunt denumiri tehnice ale rolurilor documentate. Nu sunt create conturi de test, atribuiri automate de roluri sau reguli de permisiuni pentru concursuri.

Clientul `snapquest-web` este public, cu Authorization Code și PKCE S256. Nu conține client secret. Implicit Flow și Direct Access Grants sunt dezactivate. Redirect-urile sunt configurate din URL-urile frontendului prin substituția de mediu oferită de importul Keycloak. Startul `start-dev --import-realm` este destinat laboratorului local. Health-check-ul folosește portul intern de management 9000 și Bash, deoarece imaginea Keycloak nu include curl.

Scriptul Keycloak citește doar parolele bazei sale și ale administratorului bootstrap. Baza Keycloak păstrează realm-ul și utilizatorii. Modificările fișierului de import nu suprascriu automat un realm deja existent.

Redis pornește cu parolă din Secret și AOF pe un volum persistent. Niciun backend nu primește încă parola Redis, deoarece nu există client Redis implementat. Scriptul de pornire reutilizează entrypoint-ul oficial pentru executarea serverului fără root.

MinIO se construiește local din binarul oficial GitHub al release-ului `RELEASE.2025-09-07T16-13-09Z`, cu SHA-256 fixat pentru ARM64/AMD64. Imaginile istorice Quay și Docker Hub nu au putut fi descărcate la verificare. Dockerfile-ul nu compilează MinIO și nu necesită Go. Wrapperul `minio/start.sh` citește fișierele indicate de `MINIO_ROOT_USER_FILE` și `MINIO_ROOT_PASSWORD_FILE`, apoi pornește binarul oficial. Procesul rulează fără root și păstrează obiectele în volum. Nu sunt create bucket-uri sau politici. Contest nu primește credențialele root MinIO; un cont cu permisiuni adecvate va fi necesar la implementarea uploadului.

## Secrets, Configs și volume

`create-secrets.sh` generează numai fișiere locale. Înregistrarea lor în Swarm este un pas explicit din README. Fiecare componentă primește doar Secrets necesare: PostgreSQL cele patru parole DB, fiecare backend propria parolă DB, Keycloak parola DB și cea de bootstrap, Redis propria parolă, MinIO propriile credențiale.

Docker Configs transportă scripturile și realm-ul, care nu conțin parole. Aceste fișiere sunt versionate. Secrets sunt externe stack-ului și rămân după `docker stack rm`.

PostgreSQL, Redis și MinIO au volume locale persistente și sunt plasate pe manager pentru acest setup cu un singur nod. Nu există replicare a datelor sau stocare distribuită; numai Evaluation este replicat. Configurația cu două replici nu implementează de la sine controlul concurenței descris în M1.
