# Verificări concursuri — 5 decembrie 2026

Verificări executate pe macOS ARM64, branch `feature/backend-openapi-first`, peste commitul publicat `83ea8391ac5a1100f83128dd7bb0538e96b8646f`. Implementarea concursurilor nu este comisă sau publicată. Nu au fost create branch-uri și nu s-au executat merge/rebase. `main`, `feature/project-setup`, Evaluation Service și `infrastructure/stack.yml` sunt nemodificate.

## Mediu

- Java 21, Maven 3.9.16, Spring Boot 4.2.0, OpenAPI Generator 7.28.0, springdoc 3.2.1; versiunile existente sunt păstrate.
- Flutter 3.50.2 / Dart 3.14.2 din `/private/tmp/snapquest-flutter-sdk`, separat de Git. Cache pub `/private/tmp/snapquest-pub-cache`, cache Maven `/private/tmp/snapquest-maven-repository`.
- Stack-ul existent `snapquest-setup-check`, un nod Docker Desktop Swarm. Același PostgreSQL persistent și același realm Keycloak; nu au fost șterse volume.
- Imagini construite din sursele actuale: `snapquest/contest-service:contests`, `snapquest/frontend:contests`. Actualizate numai aceste servicii. Frontend 1/1, Contest 1/1, Evaluation 2/2; opt containere ale stack-ului sănătoase.
- Frontend `http://localhost:8088`, Contest `http://localhost:8081`, Keycloak `http://localhost:8080`. Browserul folosește adresele publice; JWK și PostgreSQL păstrează DNS-ul Docker în backend.

## Rezultate efective

| Verificare executată | Rezultat |
| --- | --- |
| Maven `clean verify` Contest | PASS — generare OpenAPI, compilare, 42 teste, împachetare JAR |
| `openapi-generator-compatibility.sh`, cu POM-ul real | PASS — DTO și interfață generate/compilate în proiect temporar |
| `flutter analyze --no-pub` | PASS — fără probleme |
| `flutter test --no-pub` | PASS — 34 teste |
| Build Flutter release prin script, cu resurse web locale | PASS — `frontend/build/web` real |
| Docker build Contest și frontend | PASS |
| `contests_e2e.py` | PASS — 10 scenarii HTTP/Keycloak/PostgreSQL, inclusiv 30 cereri invalide |
| `contests_browser_e2e.py` | PASS — 8 scenarii Chrome/Flutter, plus verificare PostgreSQL; zero erori CORS |
| Regresie `keycloak_profile_e2e.py` | PASS — 12 scenarii reale, inclusiv concurență, semnătură/audiență/expirare și restart |
| Regresie `flutter_web_e2e.py` | PASS — 12 scenarii Chrome SSO/profil/erori, plus verificare SQL; zero erori CORS |
| Swagger UI în Chrome, `SwaggerUiBrowserCheck.java` | PASS — login real Authorization Code + PKCE, PUT și GET profil prin Try it out |
| `smoke-contest-openapi.sh` | PASS — 5 verificări: YAML identic după substituția emitentului, configurare UI, HTML, două resurse JS |
| `smoke-health.sh` | PASS — 6 endpointuri health/liveness/readiness pentru Contest și Evaluation |
| `database-isolation.sh` | PASS — 18 verificări pentru cele trei roluri PostgreSQL |
| `docker stack config` cu variabile exportate explicit | PASS — format Swarm și interpolare |
| Sintaxă shell, Python și JSON realm Keycloak | PASS |
| `git diff --check`, audit credențiale și fișiere generate | PASS |

Cele 42 de teste Java sunt: `ProfileSecurityTest` 13, `UserProfileServiceTest` 6, `ContestSecurityTest` 16, `ContestServiceTest` 7. Testele noi folosesc Bean Validation și mapperul real; în testele unitare repository-urile sunt simulate. Testele de securitate folosesc JWT semnat cu o cheie efemeră generată la rulare și validatorii oficiali. Cele 34 de teste Flutter includ cele 15 existente și 19 pentru concursuri; HTTP și autentificarea sunt simulate în aceste teste locale.

În testele reale nu este folosit Password Grant pentru utilizatori. Autentificarea trece prin Authorization Code + PKCE; tokenurile rămân în memorie sau în stocarea browserului gestionată de biblioteca existentă. Nu sunt scrise în rapoarte sau capturi.

## Ce demonstrează testele concursurilor

HTTP real verifică:

- GET anonim pentru colecție; datele provin din baza reală, inclusiv `[]` când nu există concursuri.
- POST anonim sau JWT invalid → 401; participant și administrator fără organizer → 403.
- Organizer cu profil absent → 409, mesajul include PUT `/api/v1/users/me`; zero profiluri sau concursuri inserate implicit.
- După PUT profil, POST → 201, Location și exact zece câmpuri de răspuns; organizerId este UUID-ul local asociat subiectului autentificat.
- PostgreSQL conține concursul, FK către profil și tipuri `timestamp with time zone`; datele cu offset reprezintă aceleași momente după citire.
- Lista și detaliile publice expun concursul imediat. Datele istorice și perioadele suprapuse sunt acceptate, inclusiv sfârșitul jurizării înainte de sfârșitul înscrierilor.
- JWT invalid trimis pe GET public → 401; UUID invalid → 400; identificator inexistent → 404.
- 30 de cereri cu proprietăți lipsă/null, text gol/prea lung, limită invalidă, date fără offset, intervale egale/inversate, id/organizerId furnizate sau JSON incorect → 400, fără inserări suplimentare.
- Reautentificarea păstrează un singur profil și proprietatea concursului. Înlocuirea efectivă a task-ului Contest în Swarm păstrează concursul și profilul.

Browserul Chrome headless execută interfața Flutter servită de Nginx. Apasă butoanele, tastează în câmpurile reale, alege explicit Boolean și verifică POST 201, refresh, lista și GET detalii. Fusul browserului este `Europe/Bucharest`: `2020-01-01 10:00` local este trimis ca `2020-01-01T08:00:00.000Z` și afișat din nou ca `10:00`. Verifică aceeași funcționalitate după restart și logout/login, lipsa acțiunii de creare pentru participant și originile CORS exacte. SQL confirmă un concurs și un profil pentru organizer, zero concursuri pentru participant.

Rapoartele fără tokenuri și captura detaliilor sunt în `tests/results/contests-http.json`, `contests-browser.json`, `contests-detail.png`; sunt ignorate de Git. Identitățile, concursurile și profilurile proprii testelor sunt eliminate la final, în ordinea FK necesară. Datele preexistente sunt păstrate.

## Comenzi reproductibile

Din rădăcina repository-ului, cu Docker Desktop pornit și imaginile actuale în stack:

```sh
mvn -f contest-service/pom.xml --batch-mode --no-transfer-progress clean verify
bash tests/openapi-generator-compatibility.sh
cd frontend
flutter analyze
flutter test
cd ..
STACK_NAME=snapquest-setup-check python3 -B tests/contests_e2e.py
STACK_NAME=snapquest-setup-check python3 -B tests/contests_browser_e2e.py
STACK_NAME=snapquest-setup-check python3 -B tests/keycloak_profile_e2e.py
STACK_NAME=snapquest-setup-check python3 -B tests/flutter_web_e2e.py
bash tests/smoke-health.sh
bash tests/smoke-contest-openapi.sh
STACK_NAME=snapquest-setup-check bash tests/database-isolation.sh
```

În sesiunea verificată, Maven a primit `-Dmaven.repo.local=/private/tmp/snapquest-maven-repository`; scripturile Maven au primit `SNAPQUEST_MAVEN_REPO_LOCAL` cu aceeași cale. Flutter a fost rulat prin calea SDK-ului de mai sus, cu `PUB_CACHE=/private/tmp/snapquest-pub-cache`, `CI=true` și `FLUTTER_SUPPRESS_ANALYTICS=true`. Analyze/test au folosit `--no-pub` după instalarea dependențelor existente. Nu există dependențe noi în această etapă.

Pentru validarea Swarm au fost încărcate explicit variabilele din `infrastructure/.env.example`, apoi exportate numele stack-ului persistent și prefixul Secrets existent; `docker stack config --compose-file infrastructure/stack.yml > /dev/null` a trecut. Pașii compleți de build și actualizare sunt în [ghidul M2](contests-m2.md).

Comenzile Swagger cu classpath-ul Maven și un fișier privat de identitate sunt în [tests/README.md](../tests/README.md#swagger-ui--browser-real-automatizat). Pentru regresia executată aici s-a creat un organizer temporar, eliminat împreună cu profilul său după verificare. Testul Swagger executat automat acoperă loginul și profilurile; crearea concursului din UI este verificată automat prin Flutter, iar aceleași endpointuri sunt documentate în Swagger.

Rulează testele E2E secvențial: unele repornesc Contest. Nu le porni în timpul unei demonstrații. Ele reutilizează serviciile existente și nu creează un alt PostgreSQL.

## Limite ale verificării

- Verificare reală în Chrome headless și Docker Swarm pe un nod local; nu s-au executat teste în Safari/Firefox sau pe un cluster cu mai multe noduri.
- 503 pentru conexiune DB indisponibilă și 500 pentru eroare internă sunt verificate prin teste Java cu excepții simulate; nu a fost oprit PostgreSQL-ul comun pentru a provoca o întrerupere reală.
- Navigarea Flutter nu definește încă deep-link-uri persistente ale concursurilor. După reload se revine la profil și se deschide lista din nou.
- SDK-ul din `/private/tmp` trebuie instalat într-o locație permanentă pentru lucru ulterior. Buildul frontend deja servit în Nginx nu depinde de păstrarea SDK-ului.
- Schema este idempotentă pentru crearea tabelelor; nu este introdus un instrument nou de migrare. Nu s-au publicat porturi PostgreSQL pentru IntelliJ fără o alegere separată.
- Nu sunt implementate sau declarate PASS funcționalități de fotografii, înscrieri, votare, jurizare, rezultate, SnapPoints sau Redis.

Ghidul funcțional, lista fișierelor și pașii exacți ai demonstrației sunt în [contests-m2.md](contests-m2.md). Nu s-au executat commit, push sau merge.
