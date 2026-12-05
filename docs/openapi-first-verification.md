# Verificări OpenAPI-first – 5 decembrie 2026

Raport istoric al fundației tehnice, anterior implementării profilurilor. Starea actuală și testele funcționale sunt în [keycloak-profiles-verification.md](keycloak-profiles-verification.md). Afirmațiile despre contract gol, lipsa testelor Java și oprirea stack-ului descriu numai etapa respectivă.

## Branch și limitele schimbării

`feature/backend-openapi-first` a fost creat din `feature/project-setup`, commit `1286b4f`. Nu există commit nou; modificările sunt locale. `main`, remote-ul, directorul `infrastructure/` și sursele Evaluation Service nu au fost modificate.

Contest păstrează Java 21 și Spring Boot 4.2.0. Folosește Maven direct, OpenAPI Generator 7.28.0 și springdoc-openapi 3.2.1. Numai wrapperul Contest și YAML-ul său Spring au fost eliminate.

## Generare, compilare și împachetare

Din rădăcina repository-ului au fost executate:

```sh
mvn -f contest-service/pom.xml --batch-mode --no-transfer-progress \
  -Dmaven.repo.local=/private/tmp/snapquest-maven-repository clean generate-sources

mvn -f contest-service/pom.xml --batch-mode --no-transfer-progress \
  -Dmaven.repo.local=/private/tmp/snapquest-maven-repository verify

SNAPQUEST_MAVEN_REPO_LOCAL=/private/tmp/snapquest-maven-repository \
  bash tests/openapi-generator-compatibility.sh
```

Toate au trecut. După selectarea adnotărilor JSpecify, testul de compatibilitate a trecut din nou, fără avertismentul de API deprecated din prima încercare. Configurația finală a trecut și `clean verify --offline`, folosind cache-ul separat deja populat.

| Verificare | Rezultat |
| --- | --- |
| Contract executabil `paths: {}` | Validat; zero API-uri și DTO-uri de business generate |
| Fixture tehnică într-un proiect temporar cu POM-ul real | Interfață REST și DTO generate și compilate cu Java 21 |
| DTO tehnic cu text, colecție și `date-time` | Compilare PASS cu opțiunile Boot 4, Jackson 3, Jakarta și JSpecify |
| Compilarea aplicației și repackage Spring Boot | PASS; `target/app.jar` creat |
| Conversia configurației | Toate cele 15 proprietăți Spring existente păstrate identic, verificate față de branch-ul de bază |
| Resursele din JAR | Properties și YAML identice cu sursele; fixture-ul și tipurile sale nu apar în JAR |
| Clasele proprii din JAR | Numai clasa originală `ContestServiceApplication`; fără clase de business simulate |

Maven raportează `No tests to run` pentru testele unitare Java, care nu există încă. Testul de compatibilitate de mai sus este o verificare separată de generare/compilare, nu o implementare REST sau un test de business.

Generatorul emite avertismente informative pentru politicile Jackson `generateJsonIncludeAnnotations` și `generateJsonSetterNullsAnnotations`, lăsate la valorile implicite. Politicile privind câmpurile absente/null vor fi confirmate odată cu contractul de business. Mesajele nu au oprit generarea sau compilarea.

## Docker și pornirea reală

```sh
docker build --quiet --tag snapquest/contest-service:openapi-first contest-service

set -a
source infrastructure/.env.example
set +a
export STACK_NAME=snapquest-setup-check
export SECRET_PREFIX=snapquest_setup_check
export CONTEST_IMAGE=snapquest/contest-service:openapi-first
docker stack deploy --compose-file infrastructure/stack.yml --resolve-image never "$STACK_NAME"
```

Build și deploy: **PASS**, pe Apple Silicon / ARM64. Imaginea `snapquest/contest-service:setup` a prototipului a fost păstrată. Au fost reutilizate cele trei volume și opt Secrets de test existente, fără altă instanță PostgreSQL în stack sau schimbări de arhitectură.

Logurile confirmă pornirea Spring Boot 4.2.0 pe Java 21.0.13.1 în container, conectarea la `jdbc:postgresql://postgres:5432/snapquest_contest` și inițializarea JPA EntityManagerFactory. Maven local a folosit Corretto 21.0.11 și Maven 3.9.16.

La prima încercare Contest a pornit înainte de disponibilitatea PostgreSQL/DNS și a fost repornit de politica Swarm existentă. Ulterior a rămas sănătos. Aceasta nu este o eroare de springdoc sau generator. Nu s-a introdus o ordine artificială de pornire în stack.

Starea finală înainte de oprirea testului: Contest `1/1`, Evaluation `2/2`, PostgreSQL/Keycloak/Redis/MinIO `1/1`, frontend `0/0`; toate cele șapte containere active aveau health `healthy`.

## Health, Swagger UI și baza de date

| Comandă | Rezultat |
| --- | --- |
| `bash tests/smoke-health.sh` | **6 PASS**, health/liveness/readiness la ambele servicii |
| `bash tests/smoke-contest-openapi.sh` | **5 PASS**, descrise mai jos |
| `STACK_NAME=snapquest-setup-check bash tests/database-isolation.sh` | **18 PASS**, autentificare în baza proprie, lipsa privilegiilor administrative și refuzul accesului la celelalte baze |

Verificările Swagger au confirmat:

1. `/openapi/contest-api.yaml` răspunde și este identic, octet cu octet, cu intrarea generatorului.
2. `/v3/api-docs/swagger-config` indică acest YAML, nu un exemplu Petstore.
3. `/swagger-ui.html` redirecționează corect către pagina UI accesibilă.
4. `swagger-ui-bundle.js` este accesibil.
5. `swagger-initializer.js` este accesibil.

Swagger UI este pregătit pentru vizualizarea contractului. Contractul gol nu oferă încă operații pe care să poată fi folosit `Try it out`. Accesibilitatea HTTP a fost verificată; nu a fost automatizat un browser.

Conexiunea JPA și readiness au funcționat cu parola montată ca `spring.datasource.password`, după conversia în properties. Testul PostgreSQL a confirmat din nou izolarea celor trei utilizatori.

## Ce rămâne pentru etapa aprobată ulterior

- Contractul de business al concursurilor, entitățile, controllerul, service-ul, repository-ul și mapperul: **neimplementate**. [Propunerea](proposals/contest-api-v1.md) este numai Markdown și nu este citită de generator.
- Persistarea unei entități prin ORM, validările concursurilor, rolurile în API, profilul automat și SSO în aplicație: nu pot fi testate ca funcționalități existente.
- Gestionarea schemei și accesul PostgreSQL din IntelliJ: [variante separate](proposals/postgresql-schema-and-local-access.md), fără alegere activată.
- Interfața IntelliJ nu a fost automatizată; comenzile Maven folosesc același POM importabil în IDE.
- Rularea AMD64 și pe mai multe noduri nu a fost testată în această etapă.

## Resurse și Git după verificare

Stack-ul temporar este oprit prin `docker stack rm snapquest-setup-check`. Swarm, imaginile, volumele, Secrets și fișierele locale ignorate sunt păstrate. Containerele PostgreSQL preexistente pe sistem rămân neatinse.

Sursele generate rămân sub `target/`, ignorat de Git. Nu au fost făcute commit, push sau merge și nu au fost modificate configurații Git globale.
