# Verificări Keycloak și profiluri — 5 decembrie 2026

Raport istoric al verificării backendului, executate înaintea commitului. Implementarea a fost ulterior salvată și publicată în commitul [`3cde8d8`](https://github.com/beatriceelena5/SnapQuest-SCD/commit/3cde8d855b8451074dc4b4500dadb9d516837679). Pentru starea curentă cu Flutter vezi [flutter-sso-verification.md](flutter-sso-verification.md).

## Rezultat și mediu

Fluxul Keycloak → JWT → Contest → JPA → PostgreSQL a trecut verificările funcționale în Docker Swarm pe un singur nod local macOS Apple Silicon. Au fost folosite infrastructura, cele trei volume și opt Secrets deja existente, fără altă instanță PostgreSQL în stack. Evaluation rămâne nemodificat, cu două replici. Verificarea a pornit de la `761f7fb` pe `feature/backend-openapi-first`; rezultatul este acum în commitul publicat `3cde8d8`. `main` și `feature/project-setup` nu au fost modificate; nu s-a executat merge/rebase.

Versiuni verificate: JDK local Corretto 21.0.11, Maven 3.9.16, JRE container 21.0.13.1, Spring Boot 4.2.0, OpenAPI Generator 7.28.0, springdoc 3.2.1, Keycloak 26.8.2, PostgreSQL 17.12 și Docker Engine 29.5.2.

## Generare și teste Java

Comanda efectivă a folosit un cache Maven separat, pentru a păstra dependențele verificării în afara surselor:

```sh
mvn -f contest-service/pom.xml --batch-mode --no-transfer-progress \
  -Dmaven.repo.local=/private/tmp/snapquest-maven-repository clean verify
```

**BUILD SUCCESS; 15 teste, 0 failures, 0 errors, 0 skipped.**

| Grup | Rezultat | Ce verifică |
| --- | --- | --- |
| `UserProfileServiceTest` | 6 PASS | Creare, GET fără inserare, reutilizare/snapshot, rollback înainte de tranzacția nouă, erori de integritate distincte și concurență forțată cu două fire |
| `ProfileSecurityTest` | 9 PASS | JWT-uri RSA semnate real, filtrele Spring reale prin MockMvc, expirare/issuer/audience/sub/exp, 401/403/404, cele patru roluri și ignorarea identității/rolurilor trimise de client |
| Generare OpenAPI | PASS | `UsersApi`, `UserProfileResponse`, `UserRole`, `ProblemResponse` generate în `target/generated-sources`, apoi compilate cu sursele manuale |
| Împachetare Spring Boot | PASS | `contest-service/target/app.jar` creat |

Repository-ul/managerul de tranzacții sunt simulate în testele unitare; service-ul este simulat în testele web. Dovada persistenței PostgreSQL reale este testul E2E separat de mai jos. Generatorul raportează două avertismente informative pentru setările Jackson implicite, iar Mockito avertizează despre încărcarea dinamică a agentului pe Java 21; buildul și testele trec.

## Imagine și configurație Swarm

```sh
docker build --quiet --tag snapquest/contest-service:keycloak-profiles contest-service

set -a
source infrastructure/.env.example
set +a
export STACK_NAME=snapquest-setup-check
export SECRET_PREFIX=snapquest_setup_check
docker stack config --compose-file infrastructure/stack.yml > /dev/null
docker stack deploy --compose-file infrastructure/stack.yml --resolve-image never "$STACK_NAME"
```

Build, validare stack și deploy: **PASS**. După ultima actualizare a contractului, s-a construit din nou imaginea și s-a înlocuit numai Contest cu:

```sh
docker service update --no-resolve-image --force --detach=true \
  --image "$CONTEST_IMAGE" "${STACK_NAME}_contest-service"
```

Imagine finală: `sha256:6a9c66df7a5729e90f1f934c7d63a1ad9466fe7dc060ed9c36a9e15e9bc066ba`.

`schema.sql` s-a executat pe baza reală existentă, iar Hibernate a validat maparea. Parola Contest rămâne furnizată prin Docker Secret/configtree. Cheile JWT sunt descărcate prin `http://keycloak:8080/.../certs`; emitentul validat rămâne `http://localhost:8080/realms/snapquest`. Realm-ul persistent a fost reconciliat cu API-ul administrativ: clienți publici PKCE, audiența `contest-service`, scope-uri și redirect-uri. `registrationAllowed` a rămas `false`, ca înaintea verificării.

## Teste E2E cu servicii reale

```sh
STACK_NAME=snapquest-setup-check python3 -B tests/keycloak_profile_e2e.py
```

**12 scenarii PASS; exit code 0, inclusiv curățarea fixture-urilor.**

1. GET/PUT fără token sau cu token malformat → 401.
2. Login real Keycloak Authorization Code + PKCE, confirmarea subiectului prin UserInfo.
3. GET înainte de inițializare → 404; SQL confirmă absența profilului.
4. PUT creează prin JPA; PUT/GET repetate returnează același UUID și o singură înregistrare SQL.
5. Modificarea semnăturii tokenului Keycloak → 401.
6. Schimbarea emailului și rolurilor în Keycloak: metadatele inițiale rămân; tokenul nou produce rolurile noi, tokenul vechi își păstrează rolurile.
7. Două PUT HTTP reale simultane pentru un utilizator nou → ambele 200, același UUID, exact o înregistrare PostgreSQL.
8. JWT valid fără rol SnapQuest → GET/PUT 403, fără creare de profil.
9. Fiecare dintre cele patru roluri SnapQuest este acceptat.
10. Token semnat de Keycloak pentru un client temporar fără audiența Contest → 401.
11. Repornire efectivă Contest prin Swarm → profilul și UUID-ul rămân, schema este reinițializată idempotent.
12. Token Keycloak cu durată scurtă, după expirare plus toleranța de ceas Spring → 401.

Testul păstrează tokenurile numai în memorie și nu decodează manual JWT-uri. Fixture-urile sale sunt șterse explicit; nu se trunchiază tabele și nu se șterg volume. Rezumatul fără credențiale este în `tests/results/keycloak-profiles.json`, ignorat de Git.

În dezvoltarea testului au apărut două probleme ale instrumentelor de verificare: `CookieJar` Python nu reproducea excepția browserelor pentru cookie-uri Secure pe localhost HTTP, iar tokenul administrativ expira în timpul testului de expirare. Clientul HTTP de test tratează numai excepția loopback, iar helperul administrativ reautentifică o singură dată la 401. Verificarea JWT din aplicație și politica Keycloak nu au fost relaxate. O primă curățare întreruptă a fost reluată strict pentru cele trei conturi și doi clienți temporari proprii; rularea completă ulterioară a terminat cu succes.

## Swagger UI în browser real

Comenzile efective:

```sh
python3 -B infrastructure/scripts/create-demo-user.py --role participant
mvn -f contest-service/pom.xml --batch-mode --no-transfer-progress \
  -Dmaven.repo.local=/private/tmp/snapquest-maven-repository \
  dependency:build-classpath -Dmdep.outputFile=/private/tmp/snapquest-browser-classpath.txt
java --class-path "$(cat /private/tmp/snapquest-browser-classpath.txt)" \
  tests/SwaggerUiBrowserCheck.java \
  infrastructure/.secrets/demo-user-77b38409-1653-4a79-b2a9-8d539a895e12.json
```

**3 PASS în Chrome headless:** login real Swagger/Keycloak cu Code + PKCE, PUT „Try it out” → 200 și profil propriu, GET „Try it out” → 200 și profil propriu. Verificarea a fost repetată pe imaginea finală. Contul demonstrativ este păstrat intenționat, cu credențialele numai în fișierul privat ignorat de Git.

Rezultatele locale: `tests/results/swagger-browser.json` și `tests/results/swagger-profile.png`. Captura a fost inspectată: include doar răspunsul profilului și antetele, fără token sau parolă. Testul folosește Java 21 HTTP/WebSocket și Chrome deja instalat; nu introduce servicii sau biblioteci noi de browser. Au fost corectate două detalii ale automatizării: activarea ferestrei OAuth ca gest al utilizatorului și selectarea celulei de status din `tbody`, în locul antetului „Code”.

## Verificări ale infrastructurii păstrate

| Comandă | Rezultat efectiv |
| --- | --- |
| `bash tests/smoke-health.sh` | 6 PASS: health/liveness/readiness la Contest și Evaluation |
| `bash tests/smoke-contest-openapi.sh` | 5 PASS: YAML conform sursei după substituția URL-ului, config UI, HTML, două resurse JS |
| `STACK_NAME=snapquest-setup-check bash tests/database-isolation.sh` | 18 PASS: acces propriu, refuzul bazelor străine/mentenanță și lipsa drepturilor administrative |
| `docker stack config` | PASS, format acceptat de Docker Stack și interpolare explicită |
| `bash -n` / `sh -n` pentru scripturile relevante | PASS |
| `python3 -m json.tool infrastructure/keycloak/snapquest-realm.json` | PASS |
| `python3 -m py_compile` cu cache în `/private/tmp` | PASS, cele trei scripturi Python noi |
| `git diff --check` | PASS |
| Audit local fără afișarea valorilor | Nicio parolă locală reală în fișierele versionate sau neignorate; credențialele, sursele generate și capturile sunt ignorate |
| Verificarea linkurilor Markdown locale | PASS, fișierele referite există |
| Compararea imaginii containerului cu imaginea construită | PASS, același SHA-256 |

Stack-ul `snapquest-setup-check` este lăsat pornit pentru demonstrație: Contest 1/1, Evaluation 2/2, PostgreSQL/Keycloak/Redis/MinIO 1/1, frontend 0/0. Toate cele șapte containere active au health `healthy`. Containerele PostgreSQL preexistente, fără legătură cu SnapQuest, nu au fost modificate.

## Limite rămase

- IntelliJ nu a fost automatizat; POM-ul este verificat cu Maven/JDK 21. Accesul PostgreSQL direct din IDE rămâne neconfigurat, fără publicare automată a portului DB.
- Flutter și login/logout din frontend nu sunt implementate; demonstrația curentă folosește Swagger. Nu este declarată finalizarea întregului M2.
- Nu sunt implementate concursuri, voturi, jurizare, SnapPoints, caching, rate-limiting sau upload de fotografii.
- Schema SQL acoperă inițializarea aprobată, nu migrații viitoare ale tabelelor existente.
- Rularea AMD64, mai multe noduri și comportamentul la pierderea nodului nu au fost verificate.
- JWT-urile emise anterior schimbării rolurilor rămân valabile conform duratei lor; profilul afișează rolurile tokenului primit, conform cerinței.

[Ghid de laborator și demonstrație](keycloak-profiles.md). Rapoartele etapelor anterioare rămân istorice și nu înlocuiesc aceste rezultate.
