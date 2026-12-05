# Verificări SnapQuest

Comenzile se execută din rădăcina repository-ului. Exportă mai întâi configurația locală:

```sh
set -a
source infrastructure/.env
set +a
```

## Compilare și configurație

```sh
mvn -f contest-service/pom.xml --batch-mode --no-transfer-progress clean verify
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
bash -n tests/openapi-generator-compatibility.sh
bash -n tests/smoke-contest-openapi.sh
python3 -m json.tool infrastructure/keycloak/snapquest-realm.json > /dev/null
git diff --check
```

`mvn verify` pentru Contest generează API-ul, compilează, execută 42 de teste Java pentru profiluri, concursuri, securitate și CORS și împachetează aplicația. Evaluation păstrează verificările inițiale și nu este modificat de această etapă. `docker stack config` validează formatul Swarm și interpolarea; nu dovedește singur pornirea serviciilor.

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

Profilurile, securitatea, concursurile și frontendul au testele de mai jos. Nu există teste pentru funcționalități neimplementate, precum voturi/SnapPoints. `flutter analyze`, `flutter test`, buildul release și verificarea Nginx sunt executate în această etapă.

Rezultatele verificărilor executate efectiv sunt în [docs/verification.md](../docs/verification.md).

## OpenAPI-first Contest Service

```sh
mvn -f contest-service/pom.xml --batch-mode --no-transfer-progress clean generate-sources
bash tests/openapi-generator-compatibility.sh
bash tests/smoke-contest-openapi.sh
```

Primul build validează contractul PUT/GET și generează interfața și DTO-urile în `target/generated-sources`. `openapi-generator-compatibility.sh` copiază POM-ul real într-un proiect temporar și folosește fixture-ul tehnic `fixtures/openapi-generator-compatibility.yaml`. Verifică generarea și compilarea unei interfețe și a unui DTO cu proprietăți simple, colecție și dată. Proiectul temporar este eliminat după test. Fixture-ul nu este servit de aplicație și nu intră în imagine/JAR. Opțional, `SNAPQUEST_MAVEN_REPO_LOCAL` selectează un cache Maven separat pentru acest test.

După deploy, `smoke-contest-openapi.sh` compară YAML-ul servit cu intrarea generatorului după substituția emitentului public; verifică și configurația Swagger UI, HTML și JavaScript. Folosește `CONTEST_BASE_URL` sau `CONTEST_HTTP_PORT`, respectiv `KEYCLOAK_ISSUER_URI` ori `KEYCLOAK_PUBLIC_URL`. Nu automatizează un browser. Verificările de health existente rămân necesare.

Rezultatele noii etape sunt în [docs/openapi-first-verification.md](../docs/openapi-first-verification.md). Raportul din 3 decembrie rămâne istoricul infrastructurii inițiale.

## Profiluri și securitate — teste Java

```sh
mvn -f contest-service/pom.xml --batch-mode --no-transfer-progress clean verify
```

`UserProfileServiceTest` are șase teste: creare, reutilizare cu metadate inițiale, GET fără inserare, rollback înainte de recitirea în tranzacție nouă, propagarea altor erori și o cursă forțată cu două fire de execuție. Repository-ul și managerul de tranzacții sunt simulate; acestea sunt teste unitare, nu o dovadă de persistență reală.

`ProfileSecurityTest` are 13 execuții, inclusiv testele parametrizate pentru roluri și originile CORS. Folosește MockMvc, configurația reală de securitate și tokenuri RSA semnate prin Nimbus/Spring, cu chei temporare generate în memorie. Verifică token absent/malformat, semnătură greșită, expirare, issuer/audience greșite, claim-uri obligatorii lipsă, lipsa rolului, GET 404 și faptul că datele trimise de client nu pot schimba identitatea sau rolurile din JWT. CORS permite preflight pentru originile exacte 8088/5173, respinge origine/metodă/antete neaprobate și păstrează antetele pentru răspunsuri 200 și 401. Service-ul este simulat în aceste teste web.

## Integrare reală Keycloak / PostgreSQL / Docker Swarm

Stack-ul trebuie pornit, iar variabilele și fișierele Secrets trebuie să corespundă acelui mediu. Testul folosește `STACK_NAME` exportat; implicit este `snapquest-setup-check`, mediul verificat local. Dacă folosești stack-ul implicit din `.env.example`, exportă `STACK_NAME=snapquest`.

```sh
python3 -B tests/keycloak_profile_e2e.py
```

Scriptul are 12 scenarii: autentificare reală Code + PKCE, token absent/malformat/modificat/expirat, audiență greșită, lipsa rolului și toate cele patru roluri, GET înainte de PUT, creare/reutilizare, metadate păstrate și roluri curente, două PUT simultane cu numărare SQL și păstrarea UUID-ului după repornire. Folosește o singură instanță PostgreSQL existentă și citește rezultatul direct cu `psql` din container, prin rolul Contest. Nu decodează manual JWT-urile.

Testul reconciliază clienții Keycloak și **repornește Contest**, deci nu îl rula în timpul unei demonstrații. Creează și șterge numai propriile conturi, clienți și profiluri temporare. Expirarea este testată cu un client temporar cu token scurt și așteptarea toleranței de ceas Spring; nu schimbă durata tokenurilor clienților aplicației. Politica publică de înregistrare este verificată ca neschimbată. Rezumatul fără credențiale ajunge în `tests/results/keycloak-profiles.json`, ignorat de Git.

## Swagger UI — browser real automatizat

Este folosit Chrome existent pe macOS, prin protocolul său de debugging și API-urile HTTP/WebSocket incluse în Java 21. Nu există o dependență nouă sau un serviciu suplimentar al aplicației. Jackson este din classpath-ul Contest deja existent.

```sh
python3 -B infrastructure/scripts/create-demo-user.py --role participant
mvn -f contest-service/pom.xml --batch-mode --no-transfer-progress dependency:build-classpath -Dmdep.outputFile=/private/tmp/snapquest-browser-classpath.txt
java --class-path "$(cat /private/tmp/snapquest-browser-classpath.txt)" tests/SwaggerUiBrowserCheck.java infrastructure/.secrets/demo-user-ID_AFISAT.json
```

Înlocuiește ultima cale cu fișierul privat afișat de script. Programul deschide un profil Chrome temporar headless, autorizează Swagger prin pagina reală Keycloak, execută PUT și GET cu „Try it out” și verifică HTTP 200 și subiectul propriu. Șterge profilul temporar al browserului; nu modifică profilul Chrome personal. Pentru altă locație a Chrome, exportă `CHROME_BINARY`. `CONTEST_PUBLIC_URL` configurează adresa paginii Swagger.

Rezultatele sunt `tests/results/swagger-browser.json` și `swagger-profile.png`. Captura include exclusiv tabelul răspunsului; fragmentul curl din Swagger poate conține tokenul și este exclus. Parola demonstrativă și tokenurile nu sunt scrise în raport sau în captură.

Pentru autentificarea manuală și explicația implementării, vezi [ghidul M2](../docs/keycloak-profiles.md). Rezultatele executate sunt în [raportul profilurilor](../docs/keycloak-profiles-verification.md).

## Flutter Web — analiză și teste locale

```sh
cd frontend
flutter analyze
flutter test
cd ..
```

Cele 34 de teste Flutter includ cele 15 teste existente pentru sesiune/profil și teste pentru modelul concursurilor, conversii locale/UTC, HTTP, lista publică, detalii, formular, Boolean fără default și refresh după POST. Autentificarea și HTTP sunt simulate aici; dovada loginului și persistenței reale este în testele Chrome/PostgreSQL separate.

## Flutter Web — browser, Keycloak, API și PostgreSQL reale

După build și activarea frontendului în Nginx/Swarm:

```sh
STACK_NAME=snapquest-setup-check python3 -B tests/flutter_web_e2e.py
```

Scriptul configurează clientul existent, creează două identități temporare, compilează transportul Java/Chrome existent și verificarea Flutter, apoi rulează browserul. Necesită JDK 21, Maven, Python, Chrome și stack-ul pornit; nu instalează un framework nou de browser. `SNAPQUEST_MAVEN_REPO_LOCAL` poate selecta cache-ul Maven, iar `CHROME_BINARY` locația Chrome.

Verifică 12 scenarii: pagina anonimă, PKCE S256, parolă greșită respinsă real de Keycloak, login și PUT/GET automate, afișarea profilului, reload, logout real, reautentificare cu același UUID, eroare de rețea și retry, callback OAuth cu eroare și JWT fără rol. Eroarea de rețea și callback-ul `access_denied` sunt simulate prin Chrome; loginul, parola greșită, tokenurile și răspunsul 403 sunt reale. Verifică separat lipsa erorilor CORS și antetul exact pentru originea frontendului.

La final, `psql` confirmă o singură înregistrare pentru participant și zero pentru utilizatorul fără rol. Sunt șterse numai aceste identități și profilurile lor; datele existente rămân. Raportul fără tokenuri și captura profilului sunt în `tests/results/flutter-browser.json` și `flutter-profile.png`, ignorate de Git. Chrome folosește un profil temporar, separat de profilul personal, închis și șters după verificare.

Raportul istoric SSO este în [flutter-sso-verification.md](../docs/flutter-sso-verification.md). Commiturile backend `3cde8d8` și Flutter `83ea839` sunt deja publicate. Rezultatele curente sunt în [raportul concursurilor](../docs/contests-verification.md).

## Concursuri — API, PostgreSQL și formular Chrome reale

După buildul imaginilor `:contests` și actualizarea celor două servicii din stack-ul existent:

```sh
STACK_NAME=snapquest-setup-check python3 -B tests/contests_e2e.py
STACK_NAME=snapquest-setup-check python3 -B tests/contests_browser_e2e.py
```

Rulează-le secvențial, împreună cu regresiile de profil și Flutter de mai sus. Ambele repornesc Contest și verifică persistența; nu le rula în timpul unei demonstrații sau simultan cu alte teste E2E. `SNAPQUEST_MAVEN_REPO_LOCAL` poate selecta cache-ul Maven pentru testul Chrome.

Testul HTTP are 10 scenarii: citire publică, 401/403, 409 fără inserarea profilului, POST 201/Location, relația cu profilul autentic, TIMESTAMPTZ real, vizibilitate imediată, UUID/404/JWT invalid pe GET public, 30 de cereri invalide fără scrieri, reautentificare și restart. Verifică PostgreSQL cu rolul restricționat Contest.

Testul Chrome are opt scenarii UI și o verificare SQL finală: listă anonimă, login organizer, validarea formularului, POST real, refresh, detalii, conversia orei București în UTC, restart/logout/login, acces participant și CORS strict. Tastarea folosește gesturi reale de pointer și `Input.insertText` din Chrome, pentru a activa clientul de editare Flutter. Selecția Boolean este explicită. Nu este adăugat un framework nou de browser.

Scripturile creează identități temporare și elimină numai concursurile acestora, apoi profilurile și conturile proprii. Nu șterg date existente sau volume. Rapoartele `tests/results/contests-http.json`, `contests-browser.json` și captura `contests-detail.png` sunt ignorate de Git și nu conțin tokenuri sau parole. Testele folosesc un profil Chrome temporar, fără modificarea celui personal.
