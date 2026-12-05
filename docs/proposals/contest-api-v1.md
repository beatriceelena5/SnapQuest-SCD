# Contractul minimal al concursurilor — aprobat și implementat

Documentul actualizează propunerea inițială conform aprobării explicite. Sursa executabilă este [contest-api.yaml](../../contest-service/src/main/openapi/contest-api.yaml), versiunea `0.2.0`. Contractul nu mai așteaptă aprobare.

M1 descrie organizatorul, metadatele concursului, perioadele și configurația votului. Aprobarea acestei etape fixează URI-urile, cele opt câmpuri obligatorii, limitele și accesul public. Nu deducem reguli suplimentare din diagrama conceptuală.

| Operație | Acces | Rezultat |
| --- | --- | --- |
| `POST /api/v1/contests` / `createContest` | JWT valid, `organizer`, profil local existent | `201`, `ContestResponse`, `Location` |
| `GET /api/v1/contests` / `listContests` | Public, `security: []` | `200`, listă, inclusiv `[]` |
| `GET /api/v1/contests/{contestId}` / `getContest` | Public, `security: []` | `200` sau `404`; UUID invalid `400` |

Un token furnizat este validat și la GET public; un token invalid produce `401`. Nu există actualizare, ștergere, anulare, filtre, paginare, draft sau publicare de rezultate.

## Câmpuri și validări

`ContestCreateRequest` are exact opt proprietăți, toate obligatorii și nenule. Proprietățile necunoscute sunt respinse.

| Proprietate | OpenAPI / Java | Validare |
| --- | --- | --- |
| `title` | string / String | Nu este gol și nu conține exclusiv spații; maximum 200 caractere |
| `description` | string / String | Nu este gol și nu conține exclusiv spații; maximum 5.000 caractere |
| `registrationStartsAt` | string date-time / OffsetDateTime | Dată cu offset explicit |
| `registrationEndsAt` | string date-time / OffsetDateTime | Strict după începutul înscrierilor |
| `judgingStartsAt` | string date-time / OffsetDateTime | Dată cu offset explicit |
| `judgingEndsAt` | string date-time / OffsetDateTime | Strict după începutul jurizării |
| `publicVoteLimit` | integer int32 / Integer | Minimum 1 |
| `allowParticipantVoting` | boolean / Boolean | Alegere explicită; fără default |

`ContestResponse` adaugă `id` și `organizerId`, UUID, numai pentru răspuns. `id` este generat de backend. `organizerId` este UUID-ul profilului local rezolvat prin `JWT.sub → user_profiles.keycloak_subject → user_profiles.id`; nu este subiectul Keycloak și nu este ales de client.

Singurele comparații temporale sunt:

```text
registrationStartsAt < registrationEndsAt
judgingStartsAt < judgingEndsAt
```

Sunt permise datele din trecut și suprapunerea perioadelor, inclusiv încheierea jurizării înainte de încheierea înscrierilor. PostgreSQL păstrează momentele ca `TIMESTAMPTZ`; Flutter convertește ora locală în UTC la trimitere și înapoi la afișare. Offset-ul original nu este păstrat ca atribut separat.

Concursurile sunt vizibile imediat după creare. Tema și regulamentul descriptiv pot fi precizate în `description`. Limita și permisiunea votului sunt doar configurație stocată; nu implementează votarea. Votul public va începe după înscrieri și se va încheia la publicarea efectivă a rezultatelor, fără a presupune publicarea automată la `judgingEndsAt`.

## Erori și profil

Erorile folosesc DTO-ul generat existent `ProblemResponse`, cu `type`, `title`, `status`, `detail`, și `application/problem+json`.

| HTTP | Semnificație |
| --- | --- |
| `400` | Date, JSON sau UUID invalide |
| `401` | POST fără JWT valid; JWT invalid furnizat la GET |
| `403` | POST cu JWT valid fără `organizer` |
| `404` | Concurs inexistent |
| `409` | Profil local absent; mesajul cere `PUT /api/v1/users/me` |
| `503` | Conexiune indisponibilă la baza de date |
| `500` | Eroare internă neașteptată, fără diagnostice private |

POST caută profilul existent și nu îl creează. Flutter păstrează inițializarea PUT și citirea GET imediat după autentificare. Rolul `administrator` singur nu acordă dreptul de creare.

Implementarea, schema și pașii de prezentare sunt în [ghidul concursurilor M2](../contests-m2.md); verificările efective sunt în [raportul etapei](../contests-verification.md).
