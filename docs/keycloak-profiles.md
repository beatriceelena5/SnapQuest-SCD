# Keycloak și profiluri automate — ghid pentru Milestone 2

Implementarea este în `feature/backend-openapi-first`. `main`, `feature/project-setup` și Evaluation Service nu sunt modificate. Fluxul funcțional folosește Keycloak, Contest Service și baza PostgreSQL `snapquest_contest` din instanța Swarm existentă.

Această implementare backend este deja creată și publicată în commitul [`3cde8d8`](https://github.com/beatriceelena5/SnapQuest-SCD/commit/3cde8d855b8451074dc4b4500dadb9d516837679). Integrarea Flutter ulterioară este explicată în [ghidul frontendului](../frontend/README.md), cu rezultate în [raportul Flutter SSO](flutter-sso-verification.md). Instrucțiunile și testele Swagger de mai jos rămân valabile pentru backend.

## Contractul aprobat

| Operație | Efect | Răspuns de succes |
| --- | --- | --- |
| `PUT /api/v1/users/me` | Creează profilul dacă lipsește; altfel îl reutilizează | `200 OK`, același identificator la repetare |
| `GET /api/v1/users/me` | Citește profilul existent, fără inserare sau actualizare | `200 OK`; `404 Not Found` înainte de inițializare |

Operațiile nu primesc corp, identificator sau roluri de la client. Ambele necesită token de acces valid și cel puțin unul dintre rolurile `participant`, `organizer`, `evaluator`, `administrator`.

| Câmp JSON | Tip | Proveniență și persistență |
| --- | --- | --- |
| `id` | UUID | Generat de JPA la prima salvare, cheie primară locală |
| `keycloakSubject` | string | Claim-ul `sub` validat; stocat ca text, unic și obligatoriu |
| `username` | string sau null | `preferred_username` din primul PUT; păstrat ulterior |
| `email` | string sau null | `email` din primul PUT; păstrat ulterior |
| `roles` | listă de enumuri | Numai rolurile SnapQuest din `realm_access.roles` ale JWT-ului cererii curente; nu sunt stocate în tabel |

Exemplu ilustrativ, fără credențiale:

```json
{
  "id": "f9dcf242-f898-4a57-8508-a3a1db15ac50",
  "keycloakSubject": "bdff714e-7093-46a9-8c11-bb93c1b9942",
  "username": "utilizator-demo",
  "email": "utilizator@example.invalid",
  "roles": ["participant"]
}
```

`sub` este opac: aplicația nu cere să aibă format UUID. Datele de profil nu sunt sincronizate la următoarele autentificări. Schimbarea rolurilor în Keycloak se reflectă după obținerea unui token nou; tokenurile deja emise păstrează propriile claim-uri până la expirare.

| Cod HTTP | Semnificație |
| --- | --- |
| `200` | Profil returnat; PUT a creat sau reutilizat profilul |
| `401` | Token absent, incorect semnat, expirat, emitent/audiență greșite sau claim-uri obligatorii lipsă |
| `403` | Token valid, fără rol SnapQuest acceptat |
| `404` | Numai GET: profilul încă nu există; apelează PUT |
| `503` | Conexiunea/tranzacția bazei de date nu poate fi deschisă |
| `500` | Eroare internă neașteptată, fără detalii sensibile în răspuns |

Erorile sunt `application/problem+json`, cu DTO-ul generat `ProblemResponse`: `type`, `title`, `status`, `detail`. Răspunsurile de profil și erorile au `Cache-Control: no-store`; profilul are și `Vary: Authorization`.

## Fluxul explicat

```mermaid
flowchart LR
    Browser[Swagger UI] -->|Authorization Code + PKCE| Keycloak
    Keycloak -->|access token JWT| Browser
    Browser -->|Bearer JWT| Security[Spring Security Resource Server]
    Keycloak -->|chei publice JWK prin DNS intern| Security
    Security -->|identitate și roluri validate| Controller[UserProfileController]
    Controller --> Service[UserProfileService]
    Service --> Repository[UserProfileRepository]
    Repository -->|JPA / Hibernate| PostgreSQL[(snapquest_contest.user_profiles)]
    Controller --> Mapper[UserProfileMapper → DTO generat]
```

1. Keycloak autentifică utilizatorul. Swagger schimbă codul de autorizare împreună cu `code_verifier` pe un token, fără client secret.
2. Spring Security verifică semnătura RS256 cu JWK, `iss`, `exp`, `nbf` când există, audiența `contest-service` și prezența `sub`/`exp`. Codul aplicației nu decodează și nu verifică manual JWT-uri. Este păstrată toleranța implicită Spring pentru diferența dintre ceasuri.
3. `KeycloakRoleConverter` extrage exclusiv rolurile realm acceptate. Rolurile tehnice precum `offline_access` sunt ignorate. Autorizarea are loc înaintea controllerului.
4. Controllerul implementează `UsersApi`, generată din YAML. Identitatea vine numai din `JwtAuthenticationToken`, nu din parametri sau JSON furnizat de client.
5. La PUT, serviciul caută `keycloak_subject`, apoi salvează prin Spring Data JPA dacă lipsește. La GET face doar citirea într-o tranzacție read-only.
6. Mapperul combină datele persistate cu rolurile JWT-ului curent și returnează DTO-ul generat. Entitatea JPA rămâne separată de DTO.

### Două cereri simultane

Constrângerea PostgreSQL `uk_user_profiles_keycloak_subject` garantează o singură înregistrare chiar dacă ambele tranzacții citesc inițial că profilul lipsește. Serviciul folosește `saveAndFlush` pentru a detecta inserarea concurentă. `TransactionTemplate.execute` face rollback înainte ca excepția să fie tratată. Numai încălcarea acestei constrângeri, cu SQLSTATE `23505`, declanșează recitirea într-o tranzacție nouă `REQUIRES_NEW`. Alte erori de integritate nu sunt ascunse. Cererea care pierde cursa returnează profilul creat de câștigător, tot cu `200`.

## Fișierele implementării

Toate clasele sunt sub `contest-service/src/main/java/ro/snapquest/contest/`:

| Fișier / clasă | Rol |
| --- | --- |
| `controller/UserProfileController.java` | Implementează cele două operații ale interfeței generate |
| `controller/ApiExceptionHandler.java` | Traduce erorile aplicației în DTO-ul de problemă generat |
| `service/UserProfileService.java` | Inițializare idempotentă, citire și tranzacții pentru concurență |
| `service/ProfileNotFoundException.java` | Semnalează GET înainte de inițializare |
| `repository/UserProfileRepository.java` | `JpaRepository`, căutare după subiect |
| `entity/UserProfile.java` | Maparea JPA a celor patru coloane persistate |
| `mapper/UserProfileMapper.java` | Entitate + autorități validate → `UserProfileResponse` |
| `config/SecurityConfiguration.java` | Decoder JWT, validatori, autorizare și sesiuni stateless |
| `config/KeycloakRoleConverter.java` | Conversia și filtrarea rolurilor realm |
| `config/ProblemResponses.java` | Corpuri de eroare generate, inclusiv din filtrele de securitate |
| `config/OpenApiResourceConfiguration.java` | Publicarea YAML cu URL-urile OIDC ale mediului curent |

Contractul este `src/main/openapi/contest-api.yaml`. Maven generează `UsersApi`, `UserProfileResponse`, `UserRole`, `ProblemResponse` în `target/generated-sources/openapi/src/main/java`. Aceste fișiere sunt ignorate de Git și nu se editează manual. `pom.xml` integrează generatorul, resource server-ul și dependențele de test; `application.properties` configurează baza de date, Secrets, JWT, Swagger și Actuator.

## Schema PostgreSQL

`src/main/resources/db/schema.sql` conține un singur `CREATE TABLE IF NOT EXISTS user_profiles`, cu UUID primar și constrângere unică pe `keycloak_subject`. La fiecare pornire:

```properties
spring.sql.init.mode=always
spring.sql.init.schema-locations=classpath:db/schema.sql
spring.jpa.hibernate.ddl-auto=validate
```

Spring execută scriptul înaintea inițializării JPA, iar Hibernate verifică maparea. Pornirile repetate păstrează datele existente. Scriptul nu este un sistem de migrații: o modificare viitoare a unei tabele existente va necesita un script aprobat separat. Nu folosi `create`, `create-drop` sau ștergerea volumelor pentru repornire.

În Swarm, conexiunea rămâne `postgres:5432/snapquest_contest`, cu rolul propriu și parola montată ca `/run/secrets/spring.datasource.password`. Pentru IntelliJ poți genera, compila și testa Java fără baza reală. Rularea directă pe macOS necesită o rută aprobată către aceeași instanță PostgreSQL; portul bazei nu a fost publicat automat. [Opțiunile de acces local](proposals/postgresql-schema-and-local-access.md) rămân separate de strategia SQL deja aprobată.

## Emitent public și chei interne

| Setare | Valoare implicită în Swarm |
| --- | --- |
| `KEYCLOAK_ISSUER_URI` | `http://localhost:8080/realms/snapquest` |
| `KEYCLOAK_JWK_SET_URI` | `http://keycloak:8080/realms/snapquest/protocol/openid-connect/certs` |
| `KEYCLOAK_API_AUDIENCE` | `contest-service` |
| Callback Swagger | `http://localhost:8081/swagger-ui/oauth2-redirect.html` |

`localhost` este corect în emitentul public văzut de browser și în claim-ul `iss`; nu este adresa folosită de container pentru descărcarea cheilor. Rețeaua `identity` permite folosirea DNS-ului `keycloak`. Nu se înlocuiește emitentul validat cu adresa internă.

Clientul public `snapquest-swagger` folosește Authorization Code, PKCE S256, callback exact și origin-ul Contest. `snapquest-web` primește același mapper de audiență pentru integrarea Flutter ulterioară. Nu sunt activate Direct Access Grants sau Implicit Flow pentru aceste cliente. Mapperul include `contest-service` în tokenul de acces, nu în ID token. Scope-urile `openid profile email` sunt solicitate de Swagger pentru identitate și metadate; autorizarea API-ului depinde de JWT și rolurile aprobate, fără condiții suplimentare de scope.

YAML-ul sursă folosește URL-ul rezervat `https://keycloak.invalid/realms/snapquest`. La publicarea `/openapi/contest-api.yaml`, un transformer înlocuiește numai acest prefix cu emitentul configurat. Operațiile și schemele rămân cele din contract; Swagger citește în continuare YAML-ul, fără redefinire programatică a API-ului.

## Pornire și configurarea realm-ului persistent

La o instalare nouă, urmează [README-ul principal](../README.md) pentru imagini, fișierele Secrets și Swarm. Încarcă explicit configurația locală în terminal; Docker Stack nu încarcă automat `.env`:

```sh
set -a
source infrastructure/.env
set +a
docker build --tag "$CONTEST_IMAGE" contest-service
docker stack config --compose-file infrastructure/stack.yml > /dev/null
docker stack deploy --compose-file infrastructure/stack.yml --resolve-image never "$STACK_NAME"
bash tests/smoke-health.sh
```

Pentru mediul deja folosit la verificarea din 5 decembrie, numele sunt `STACK_NAME=snapquest-setup-check` și `SECRET_PREFIX=snapquest_setup_check`. Exportă aceste valori după încărcarea configurației când reutilizezi mediul respectiv; nu porni simultan un alt stack pe aceleași porturi. Imaginea Contest verificată este `snapquest/contest-service:keycloak-profiles`.

După ce Keycloak este disponibil:

```sh
python3 -B infrastructure/scripts/keycloak_admin.py
python3 -B infrastructure/scripts/create-demo-user.py --role participant
```

Primul script reconciliază clienții, scope-urile și mapperul de audiență și în realm-ul deja stocat în PostgreSQL. Importul `--import-realm` este omis de Keycloak dacă realm-ul există deja; modificarea JSON-ului din repository nu actualizează acel realm. Scriptul nu scrie reprezentarea realm-ului și verifică păstrarea `registrationAllowed` înainte/după.

Al doilea script creează un utilizator nou, cu nume și parolă aleatoare, și atribuie numai rolurile cerute. Pentru mai multe roluri repetă `--role`; pentru un nume ales folosește `--username NUME_NOU`. Refuză să suprascrie un utilizator existent. Credențialele sunt într-un fișier `infrastructure/.secrets/demo-user-<id>.json`, cu permisiuni `0600`, ignorat de Git. Scriptul afișează numai numele utilizatorului și calea fișierului. Deschide acel fișier local pentru login; nu îl adăuga în Git sau în capturile de ecran.

Instrumentul administrativ folosește separat `admin-cli` pentru configurare, cu administratorul bootstrap și parola din fișierul local `keycloak_admin_password`. Acesta nu este mecanismul de login al utilizatorului aplicației. Dacă parola administrativă a fost schimbată în realm, indică fișierul privat actual prin `KEYCLOAK_ADMIN_PASSWORD_FILE`.

## Demonstrație prin Swagger UI

1. Deschide `http://localhost:8081/swagger-ui.html` și apasă **Authorize**.
2. Verifică `client_id=snapquest-swagger`, scope-urile `openid profile email` și lasă client secret necompletat. PKCE este activat automat.
3. Apasă **Authorize** în dialog. În fereastra Keycloak introdu datele din fișierul demonstrativ privat. Revino în Swagger și închide dialogul după confirmarea autorizării.
4. Pentru un utilizator nou, execută GET cu **Try it out → Execute**: primești `404`, fără creare de profil.
5. Execută PUT fără corp: primești `200` și cele cinci câmpuri. Repetă PUT și apoi GET: `id` rămâne identic.
6. Apasă **Logout** în dialogul Swagger și execută din nou: `401`. Acțiunea șterge autorizarea din Swagger; închiderea sesiunii SSO Keycloak este o operație separată, neimplementată în frontend în această etapă.
7. Prezintă rezultatele testelor automate pentru concurență, tokenuri invalide, lipsa rolurilor și păstrarea profilului după repornirea procesului.

Nu este necesar să copiezi tokenuri în câmpuri sau în fișiere pentru această demonstrație. Public registration rămâne conform politicii realm-ului; utilizatorii demonstrativi sunt creați explicit de script.

## Teste reproductibile

```sh
mvn -f contest-service/pom.xml --batch-mode --no-transfer-progress clean verify
bash tests/smoke-health.sh
bash tests/smoke-contest-openapi.sh
python3 -B tests/keycloak_profile_e2e.py
```

Testele Java verifică service-ul și filtrul real de securitate cu JWT-uri semnate prin biblioteca oficială. Testul E2E folosește login real Code + PKCE, clienți/utilizatori temporari, HTTP real, PostgreSQL real și o repornire reală a Contest în stack-ul indicat de `STACK_NAME`. Șterge numai propriile fixture-uri; conturile demonstrative și celelalte date rămân. Testarea expirării include toleranța Spring pentru ceas și durează aproximativ un minut suplimentar. Nu rula testul E2E în timpul unei demonstrații, deoarece repornește Contest.

Pentru verificarea efectivă în Chrome, vezi [tests/README.md](../tests/README.md). [Raportul verificărilor](keycloak-profiles-verification.md) diferențiază testele executate de lucrurile rămase pentru etapele următoare.

Referințe: [Spring Security JWT](https://docs.spring.io/spring-security/reference/servlet/oauth2/resource-server/jwt.html), [proprietăți Swagger UI / PKCE](https://springdoc.org/properties.html), [importul realm-urilor Keycloak](https://www.keycloak.org/server/importExport), [inițializarea SQL Spring Boot](https://docs.spring.io/spring-boot/how-to/data-initialization.html).
