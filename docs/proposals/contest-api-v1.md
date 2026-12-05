# Propunere pentru primul contract OpenAPI al concursurilor

**Stare: NEAPROBAT, NEIMPLEMENTAT.** Acest document nu este intrarea generatorului. Contractul executabil din `contest-service/src/main/openapi/contest-api.yaml` rămâne fără operații și scheme de business.

## Baza din Milestone 1

Documentul M1, §2.1 și §6, descrie crearea, configurarea, afișarea și administrarea concursurilor. Entitatea conceptuală Contest include identificator, descriere, organizator, perioade, limita voturilor publice, permisiunea participanților și stările publicării/finalizării. §2.3 stabilește că votul public începe după înscrieri și se încheie la publicarea rezultatelor juriului, inclusiv după soluționarea egalităților.

M1 nu stabilește URI-uri, tipul identificatorilor, lungimi de text, toate validările sau toate condițiile de acces. Alegerile concrete de mai jos sunt propuneri pentru confirmare, nu reguli deja aprobate.

## Operații propuse

| Metodă și cale propusă | Operație / DTO | Răspuns reușit | Acces propus, de confirmat |
| --- | --- | --- | --- |
| `POST /api/v1/contests` | `createContest`, corp `ContestCreateRequest` | `201`, `ContestResponse` și `Location` | `organizer`, autentificat; organizatorul este stabilit de server |
| `GET /api/v1/contests` | `listContests` | `200`, listă de `ContestResponse` | Orice utilizator autentificat; accesul anonim trebuie confirmat |
| `GET /api/v1/contests/{contestId}` | `getContest` | `200`, `ContestResponse` | Aceeași politică de citire; `404` pentru identificator inexistent |
| `PUT /api/v1/contests/{contestId}` | `updateContest`, corp `ContestUpdateRequest` complet | `200`, `ContestResponse` | `organizer` și proprietarul concursului; condițiile temporale trebuie confirmate |

Tag propus: `Contest`, astfel încât interfața generată să fie `ContestApi`. Alegerea prefixului `/api/v1` și includerea actualizării în prima versiune necesită aprobare. Crearea și citirea pot constitui un prim flux complet mai restrâns dacă regulile de actualizare nu sunt stabilite încă.

Ștergerea, anularea, modificările parțiale, paginarea și filtrele necesită decizii separate. Nu sunt definite în această propunere reguli pentru acestea.

## Câmpuri și tipuri propuse

`ContestCreateRequest` și `ContestUpdateRequest` ar conține cele șapte câmpuri editabile de mai jos. `ContestResponse` ar adăuga `id` și `organizerId`. Niciunul dintre aceste DTO-uri nu este creat în aplicație acum.

| Câmp propus | OpenAPI / Java propus | Cerere / răspuns | Validare propusă, de confirmat |
| --- | --- | --- | --- |
| `id` | `string`, `format: uuid` / `UUID` | Numai răspuns, `readOnly` | Generat de server; M1 nu fixează tipul |
| `description` | `string` / `String` | Obligatoriu în cereri și răspuns | Cel puțin un caracter care nu este spațiu; lungimea maximă rămâne de decis |
| `organizerId` | `string`, `format: uuid` / `UUID` | Numai răspuns, `readOnly` | ID de profil local; tipul se confirmă împreună cu profilul |
| `registrationStartsAt` | `string`, `format: date-time` / `OffsetDateTime` | Obligatoriu | Dată validă cu offset explicit |
| `registrationEndsAt` | `string`, `format: date-time` / `OffsetDateTime` | Obligatoriu | Ulterior începutului înscrierilor |
| `judgingStartsAt` | `string`, `format: date-time` / `OffsetDateTime` | Obligatoriu | La sau după încheierea înscrierilor |
| `judgingEndsAt` | `string`, `format: date-time` / `OffsetDateTime` | Obligatoriu | Ulterior începutului jurizării |
| `publicVoteLimit` | `integer`, `format: int32` / `Integer` | Obligatoriu | Propun minimum 1; M1 nu spune dacă valoarea 0 are semnificație |
| `allowParticipantVoting` | `boolean` / `Boolean` | Obligatoriu | Valoare explicită, fără default propus |

Pentru date propun păstrarea momentelor în UTC în PostgreSQL și afișarea în fusul utilizatorului. Numele exacte ale câmpurilor, tipurile și obligativitatea sunt de aprobat.

Organizatorul nu ar putea fi ales printr-un `organizerId` trimis de client. Propun rezolvarea profilului din identitatea Keycloak autentificată. Acest lucru depinde de fluxul de profil automat, încă neimplementat, și trebuie aprobat împreună cu autorizarea.

## Validări și reguli temporale

Propun pentru service următoarele verificări între câmpuri:

```text
registrationStartsAt < registrationEndsAt
registrationEndsAt <= judgingStartsAt
judgingStartsAt < judgingEndsAt
```

Aceste verificări nu sunt generate automat de Bean Validation pentru proprietăți independente. După aprobare, formatele/constrângerile simple vor fi în YAML, iar regulile între câmpuri în implementarea manuală.

M1 susține ordinea etapelor; limitele intervalelor și acceptarea egalității la granița înscrieri/jurizare sunt propuneri concrete care trebuie confirmate. Nu propun o regulă că începutul trebuie obligatoriu să fie în viitor, deoarece aceasta nu este precizată în M1.

Perioada votului public nu ar fi introdusă independent de organizator în aceste cereri: începe după înscrieri și se încheie când rezultatele juriului sunt efectiv publicate. Deadline-ul jurizării nu garantează publicarea imediată, deoarece pot exista egalități. Stările publicării și ale recompenselor, prezente conceptual în M1, vor fi clarificate într-un contract ulterior coordonat cu Evaluation; nu sunt simulate în prima operație de creare.

## Roluri și autorizare

Propun verificarea rolului global `organizer` pentru creare și, suplimentar, a proprietarului pentru actualizare. Condiția de proprietate este propusă explicit, nu implementată. Pentru citire trebuie aleasă politica privind vizitatorii neautentificați și concursurile disponibile.

Rolul `administrator` are în M1 administrarea utilizatorilor și rolurilor generale. Un drept automat de a modifica orice concurs nu este stabilit; trebuie confirmat separat dacă îl dorești. Rolurile `participant` și `evaluator` nu primesc în această propunere drepturi de creare/modificare doar prin existența rolului.

Definiția OpenAPI a autentificării va documenta tokenul necesar. Aplicarea securității se va implementa în backend; declarația din YAML nu validează singură tokenurile sau rolurile.

## Erori și persistență

Propun `400` pentru date invalide, `401` pentru lipsa autentificării, `403` pentru acces insuficient și `404` pentru concurs inexistent. Pentru corpul erorii propun structura nativă Spring `ProblemDetail`; formatul final și eventualele conflicte de stare sunt de confirmat.

Entitatea JPA, repository-ul și mapperul vor fi scrise manual după contract. DTO-urile HTTP nu vor fi folosite ca entități. Alegerea strategiei SQL este separată, în [documentul de opțiuni](postgresql-schema-and-local-access.md).

## Confirmări necesare înainte de YAML

1. Setul de operații: primele trei sau și actualizarea completă; accesul anonim la citire.
2. Schema: UUID pentru identificatori, câmpurile/datele obligatorii, lungimea descrierii, limita minimă de vot și semantica absent/null.
3. Politicile: proprietatea concursului, perioadele în care se poate modifica, drepturile administratorului și rezolvarea profilului din Keycloak.

După confirmare se redactează YAML-ul, se regenerează interfețele/DTO-urile și abia apoi se implementează controllerul, service-ul, repository-ul, entitatea și mapperul.

Referință tehnică pentru formatul de eroare propus: [Spring Framework ProblemDetail](https://docs.spring.io/spring-framework/reference/web/webmvc/mvc-ann-rest-exceptions.html).
