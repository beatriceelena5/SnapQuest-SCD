# Contest Service – OpenAPI-first, Keycloak, profiluri și concursuri

Java 21, Spring Boot 4.2.0, OpenAPI Generator 7.28.0 și springdoc-openapi 3.2.1. Maven este folosit direct; serviciul nu mai include Maven Wrapper. Evaluation Service nu este reorganizat în această etapă.

## Ce este implementat

- Un singur contract sursă, `src/main/openapi/contest-api.yaml`: PUT/GET `/api/v1/users/me`, POST/GET `/api/v1/contests`, GET `/api/v1/contests/{contestId}`, cu câmpurile aprobate.
- Validare și generare Maven în `generate-sources`, cu ieșire în `target/generated-sources/openapi/src/main/java`.
- Swagger UI citește YAML-ul contractului, cu URL-urile OIDC adaptate mediului; login Authorization Code + PKCE, fără client secret.
- Conversia configurației Spring în `application.properties`, cu păstrarea PostgreSQL/JPA, Docker Secrets și Actuator.
- Resource Server JWT verifică semnătura, emitentul, timpul și audiența; rolurile sunt cele din tokenul curent.
- Entitate și repository JPA reale, schemă SQL idempotentă, serviciu tranzacțional cu protecție la inserări concurente.
- Teste Java pentru service și securitate; teste E2E cu Keycloak, PostgreSQL, Swarm și browser real.
- POST `/api/v1/contests` pentru organizer și GET public pentru listă/detalii; entitate Contest, relație obligatorie cu profilul organizatorului, validare și tranzacții JPA.

[Ghidul concursurilor M2](../docs/contests-m2.md) explică fluxul, schema și fiecare clasă nouă; [raportul etapei](../docs/contests-verification.md) conține verificările efective. [Ghidul profilurilor](../docs/keycloak-profiles.md) păstrează explicația autentificării și concurenței.

## POM și generator

`pom.xml` păstrează Web MVC, Actuator, JPA/Hibernate, driverul PostgreSQL, Bean Validation și `springdoc-openapi-starter-webmvc-ui`. `spring-boot-starter-security-oauth2-resource-server` furnizează mecanismele oficiale JWT. Testele folosesc `spring-boot-starter-webmvc-test` și `spring-security-test`. Versiunile Spring/Jackson/Hibernate sunt gestionate de Spring Boot; generatorul și springdoc au versiuni explicite.

| Opțiune | Efect |
| --- | --- |
| `generatorName=spring`, `library=spring-boot` | Cod server Java pentru Spring MVC |
| `interfaceOnly=true` | Generează interfețele REST, implementate de controllerele manuale |
| `skipDefaultInterface=true` | Metodele operațiilor trebuie implementate de controller |
| `useSpringBoot4=true`, `useSpringBoot3=false` | Selectează compatibilitatea Spring Boot 4 și importurile Jakarta |
| `useJackson3=true` | Selectează importurile Jackson 3 necesare versiunii Boot folosite |
| `useJspecify=true` | Folosește adnotările de nulabilitate deja disponibile în dependențele Spring Boot 4 |
| `useBeanValidation=true` | Generează validările declarate în contract |
| `useTags=true` | Organizează interfețele după tag-urile operațiilor |
| `openApiNullable=false` | Fără wrapper `JsonNullable`; username/email sunt nullable; cele opt proprietăți ale cererii de concurs sunt obligatorii și nenule |
| `addCompileSourceRoot=true` | Include automat sursele generate în compilarea Maven |
| `skipValidateSpec=false` | Un contract invalid oprește generarea |
| `generateSupportingFiles=false` | POM-ul, aplicația și configurațiile rămân cele scrise manual |

Pachetele generate sunt `ro.snapquest.contest.generated.api` și `ro.snapquest.contest.generated.dto`. Generatorul nu creează entități JPA, repositories, servicii sau mappere. Codul generat se regenerează din YAML; nu se editează manual și nu se adaugă în Git.

Buildul generează `UsersApi`, `UserProfileResponse`, `UserRole`, `ProblemResponse`, `ContestsApi`, `ContestCreateRequest` și `ContestResponse`. Controllerele implementează interfețele fără să redeclare rutele. Entitățile `UserProfile` și `Contest` sunt scrise manual și nu sunt DTO-uri. Fixture-ul de compatibilitate rămâne disponibil.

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
5. Folosește `compile`/`verify` din Maven pentru a include automat generarea. Directorul generat este înregistrat ca sursă prin plugin.

Compilarea nu necesită PostgreSQL. Pornirea aplicației necesită baza sa reală; publicarea portului PostgreSQL pentru IntelliJ nu a fost aleasă automat. Variantele sunt în [documentul de opțiuni](../docs/proposals/postgresql-schema-and-local-access.md).

## Configurația Spring și Docker Secrets

`application.properties` păstrează variabilele `DB_*`, pool-ul de cinci conexiuni, `open-in-view=false`, portul configurabil, oprirea graceful și cele trei verificări Actuator. Schema aprobată folosește `spring.sql.init.mode=always`, `classpath:db/schema.sql` și `spring.jpa.hibernate.ddl-auto=validate`. YAML-ul Spring a fost eliminat numai din Contest. Contractele API rămân YAML.

În Swarm, parola se montează la `/run/secrets/spring.datasource.password`. Importul `optional:configtree:${SNAPQUEST_SECRETS_DIR:/run/secrets/}` transformă numele fișierului în proprietate Spring. Nu se includ parole în POM, contract sau imagine.

Scriptul creează `user_profiles` și `contests` numai dacă lipsesc. Volumele și datele existente sunt păstrate. Configurația JWT separă `KEYCLOAK_ISSUER_URI` public de `KEYCLOAK_JWK_SET_URI` intern și verifică `KEYCLOAK_API_AUDIENCE=contest-service`.

## Swagger UI și resursele Maven

Maven copiază `src/main/openapi/contest-api.yaml` în `target/classes/static/openapi/contest-api.yaml`, fără filtrare. Copiază separat și `src/main/resources/`, astfel încât configurația Spring este păstrată. Aceste resurse intră în JAR.

```properties
springdoc.swagger-ui.path=/swagger-ui.html
springdoc.swagger-ui.url=/openapi/contest-api.yaml
springdoc.swagger-ui.disable-swagger-default-url=true
springdoc.swagger-ui.oauth.client-id=snapquest-swagger
springdoc.swagger-ui.oauth.use-pkce-with-authorization-code-grant=true
springdoc.swagger-ui.oauth.scopes=openid,profile,email
```

Cu porturile existente, pagina este la `http://localhost:8081/swagger-ui.html`, iar YAML-ul la `http://localhost:8081/openapi/contest-api.yaml`. `OpenApiResourceConfiguration` substituie prefixul OIDC rezervat `keycloak.invalid` cu emitentul configurat. `/v3/api-docs/swagger-config` furnizează configurația UI; `/v3/api-docs` nu înlocuiește contractul sursă. Operațiile din tag-ul Users sunt protejate; documentația și health-check-urile rămân publice.

Testul `bash tests/smoke-contest-openapi.sh` verifică YAML-ul servit după substituția URL-ului, configurația UI, pagina HTML și resursele JavaScript. `tests/SwaggerUiBrowserCheck.java` verifică separat loginul real și execuția PUT/GET în Chrome; pașii sunt în [tests/README.md](../tests/README.md).

## Structura manuală implementată

| Pachet | Rol |
| --- | --- |
| `controller` | Implementează interfața generată și adaptează HTTP la serviciu |
| `service` | Implementează fluxurile și tranzacțiile |
| `repository` | Declară accesul Spring Data JPA |
| `entity` | Definește maparea datelor persistente |
| `mapper` | Convertește manual DTO-uri și entități |
| `config` | Conține configurațiile Spring programatice necesare |

Toate cele șase pachete conțin implementări funcționale; nu sunt create clase sau directoare goale. Lista claselor și rolul fiecăreia sunt în [ghidul profilurilor](../docs/keycloak-profiles.md#fișierele-implementării).

Contractul aprobat și implementat al concursurilor este descris în [contest-api-v1.md](../docs/proposals/contest-api-v1.md); sursa generatorului rămâne YAML-ul din serviciu. POST fără profil local răspunde 409 și nu creează profil. GET listă/detalii este public, dar un Bearer invalid furnizat produce 401. CORS păstrează originile exacte și adaugă GET/POST pentru concursuri; GET/PUT profil este păstrat.

## Referințe

- [Generator Spring 7.28.0](https://github.com/OpenAPITools/openapi-generator/blob/v7.28.0/docs/generators/spring.md).
- [Plugin Maven 7.28.0](https://github.com/OpenAPITools/openapi-generator/blob/v7.28.0/modules/openapi-generator-maven-plugin/README.md).
- [Compatibilitate și Swagger UI springdoc](https://springdoc.org/).
- [Rezultatele testelor acestei etape](../docs/openapi-first-verification.md).
