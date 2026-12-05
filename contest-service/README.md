# Contest Service – infrastructura OpenAPI-first

Java 21, Spring Boot 4.2.0, OpenAPI Generator 7.28.0 și springdoc-openapi 3.2.1. Maven este folosit direct; serviciul nu mai include Maven Wrapper. Evaluation Service nu este reorganizat în această etapă.

## Ce este implementat

- Un singur contract sursă, `src/main/openapi/contest-api.yaml`, cu `paths: {}`. Nu există încă endpointuri sau scheme de business.
- Validare și generare Maven în `generate-sources`, cu ieșire în `target/generated-sources/openapi/src/main/java`.
- Swagger UI configurat să citească exact YAML-ul sursă, împachetat de Maven ca resursă statică.
- Conversia configurației Spring în `application.properties`, cu păstrarea PostgreSQL/JPA, Docker Secrets și Actuator.
- Test de compatibilitate care generează și compilează un API și un DTO tehnice în afara aplicației.

## POM și generator

`pom.xml` păstrează Web MVC, Actuator, JPA/Hibernate și driverul PostgreSQL. Adaugă starterul Bean Validation și `springdoc-openapi-starter-webmvc-ui`. Versiunile Spring/Jackson/Hibernate sunt gestionate de Spring Boot; generatorul și springdoc au versiuni explicite.

| Opțiune | Efect |
| --- | --- |
| `generatorName=spring`, `library=spring-boot` | Cod server Java pentru Spring MVC |
| `interfaceOnly=true` | Generează interfețele REST, implementate ulterior de controllerele manuale |
| `skipDefaultInterface=true` | Metodele operațiilor trebuie implementate de controller |
| `useSpringBoot4=true`, `useSpringBoot3=false` | Selectează compatibilitatea Spring Boot 4 și importurile Jakarta |
| `useJackson3=true` | Selectează importurile Jackson 3 necesare versiunii Boot folosite |
| `useJspecify=true` | Folosește adnotările de nulabilitate deja disponibile în dependențele Spring Boot 4 |
| `useBeanValidation=true` | Generează validările declarate în viitorul contract |
| `useTags=true` | Organizează interfețele după tag-urile operațiilor |
| `openApiNullable=false` | Bază fără wrapper `JsonNullable`; semantica absent/null se confirmă cu primul contract |
| `addCompileSourceRoot=true` | Include automat sursele generate în compilarea Maven |
| `skipValidateSpec=false` | Un contract invalid oprește generarea |
| `generateSupportingFiles=false` | POM-ul, aplicația și configurațiile rămân cele scrise manual |

Pachetele generate vor fi `ro.snapquest.contest.generated.api` și `ro.snapquest.contest.generated.dto`. Generatorul nu creează entități JPA, repositories, servicii sau mappere. Codul generat se regenerează din YAML; nu se editează manual și nu se adaugă în Git.

Contractul actual este intenționat gol. Un build reușit produce acum zero interfețe/DTO-uri de business. Testul separat din `tests/` verifică efectiv generarea unor tipuri fără a defini funcționalități pentru concursuri.

## Maven și IntelliJ IDEA

Din rădăcina repository-ului:

```sh
mvn -f contest-service/pom.xml --batch-mode --no-transfer-progress clean generate-sources
mvn -f contest-service/pom.xml --batch-mode --no-transfer-progress verify
bash tests/openapi-generator-compatibility.sh
```

În IntelliJ:

1. Deschide repository-ul existent și adaugă `contest-service/pom.xml` în fereastra Maven.
2. Selectează JDK 21 pentru Project SDK și pentru Maven Runner/Importer.
3. Configurează Maven instalat sau Maven bundled compatibil; versiunea verificată aici este 3.9.16.
4. Rulează faza Maven `generate-sources`, apoi `Reload All Maven Projects`.
5. Folosește `compile`/`verify` din Maven pentru a include automat generarea. Când apar tipurile generate, directorul lor este înregistrat ca sursă prin plugin.

Compilarea nu necesită PostgreSQL. Pornirea aplicației necesită baza sa reală; publicarea portului PostgreSQL pentru IntelliJ nu a fost aleasă automat. Variantele sunt în [documentul de opțiuni](../docs/proposals/postgresql-schema-and-local-access.md).

## Configurația Spring și Docker Secrets

`application.properties` păstrează toate setările vechi: variabilele `DB_*`, pool-ul de cinci conexiuni, `open-in-view=false`, `ddl-auto=none`, portul configurabil, oprirea graceful și cele trei verificări Actuator. YAML-ul Spring a fost eliminat numai din Contest. Contractele API rămân YAML.

În Swarm, parola se montează la `/run/secrets/spring.datasource.password`. Importul `optional:configtree:${SNAPQUEST_SECRETS_DIR:/run/secrets/}` transformă numele fișierului în proprietate Spring. Nu se includ parole în POM, contract sau imagine.

Configurația nu creează tabele: schema și entitățile vor fi pregătite după aprobarea contractului și alegerea modului de gestionare SQL.

## Swagger UI și resursele Maven

Maven copiază `src/main/openapi/contest-api.yaml` în `target/classes/static/openapi/contest-api.yaml`, fără filtrare. Copiază separat și `src/main/resources/`, astfel încât configurația Spring este păstrată. Aceste resurse intră în JAR.

```properties
springdoc.swagger-ui.path=/swagger-ui.html
springdoc.swagger-ui.url=/openapi/contest-api.yaml
springdoc.swagger-ui.disable-swagger-default-url=true
```

Cu porturile existente, pagina este la `http://localhost:8081/swagger-ui.html`, iar YAML-ul la `http://localhost:8081/openapi/contest-api.yaml`. Mesajul că nu există operații în contract este așteptat în această etapă. `/v3/api-docs/swagger-config` furnizează configurația UI; `/v3/api-docs` nu înlocuiește contractul sursă.

Testul `bash tests/smoke-contest-openapi.sh` verifică YAML-ul servit, configurația UI, pagina HTML și resursele JavaScript. Nu pornește un browser automat.

## Structura manuală după aprobarea fluxului

| Pachet | Rolul codului viitor |
| --- | --- |
| `controller` | Implementează interfața generată și adaptează HTTP la serviciu |
| `service` | Implementează fluxurile și tranzacțiile |
| `repository` | Declară accesul Spring Data JPA |
| `entity` | Definește maparea datelor persistente |
| `mapper` | Convertește manual DTO-uri și entități |
| `config` | Conține configurațiile Spring programatice necesare |

Aceste pachete sunt structura agreată pentru implementare. Nu există clase sau directoare goale create pentru a o simula; apar când conțin cod necesar. Configurarea Swagger actuală este realizată prin POM și properties, fără o clasă Java suplimentară.

Propunerea primului contract este [contest-api-v1.md](../docs/proposals/contest-api-v1.md). Este numai pentru analiză și aprobare; nu este intrarea generatorului.

## Referințe

- [Generator Spring 7.28.0](https://github.com/OpenAPITools/openapi-generator/blob/v7.28.0/docs/generators/spring.md).
- [Plugin Maven 7.28.0](https://github.com/OpenAPITools/openapi-generator/blob/v7.28.0/modules/openapi-generator-maven-plugin/README.md).
- [Compatibilitate și Swagger UI springdoc](https://springdoc.org/).
- [Rezultatele testelor acestei etape](../docs/openapi-first-verification.md).
