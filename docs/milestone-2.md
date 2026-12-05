# Milestone 2 — 11 decembrie 2026

Pe `feature/backend-openapi-first` există fluxurile funcționale **Flutter → Keycloak Code + PKCE → Contest → PostgreSQL** pentru profiluri și concursuri. Fundația Keycloak/profiluri este publicată în `3cde8d8`, iar Flutter SSO în `83ea839`. Etapa concursurilor se implementează peste acestea și rămâne necomisă până la aprobare.

| Cerință | Implementat | Limită |
| --- | --- | --- |
| Keycloak SSO | Login și logout în Flutter/Swagger; JWT verificat de Resource Server, inclusiv emitent, semnătură, timp, audiență | Securitatea Evaluation rămâne pentru etapa sa |
| Roluri și profil automat | Patru roluri existente; PUT idempotent apoi GET; profil unic după sub, inclusiv concurență; metadate inițiale păstrate, roluri din JWT curent | POST concurs nu inițializează profil; lipsa lui produce 409 |
| PostgreSQL prin ORM | UserProfile și Contest, Spring Data JPA, tranzacții, schemă idempotentă, FK organizer, TIMESTAMPTZ, validate | Fără migrații pentru modificări viitoare ale tabelelor |
| Swarm | Frontend/Nginx 1/1, Contest 1/1, Evaluation 2/2; aceeași instanță PostgreSQL cu trei baze; Secrets, overlay, volume păstrate | Laborator local, un singur nod |
| Funcționalitate de business | Organizer creează concurs prin formular; POST 201/Location; listă și detalii publice; erori; persistență după restart și reautentificare | Numai cele trei operații și cele opt câmpuri aprobate |

Urmează [ghidul demonstrației concursurilor](contests-m2.md), [contractul aprobat](proposals/contest-api-v1.md) și [raportul verificărilor](contests-verification.md). Rapoartele Keycloak și Flutter SSO păstrează rezultatele istorice; raportul concursurilor documentează regresiile executate acum.

Nu sunt implementate fotografii, înscrieri, votare, jurizare, rezultate, clasamente, SnapPoints, caching distribuit, rate-limiting, editare sau ștergere de concurs. Nu se presupune publicarea rezultatelor la sfârșitul perioadei de jurizare. Nu estimăm atingerea procentului de 40% fără grila de evaluare a laboratorului.

SDK-ul oficial Flutter 3.50.2 / Dart 3.14.2 a generat proiectul existent; acum este extins, fără regenerare. SDK-ul temporar verificat este separat de Git în `/private/tmp/snapquest-flutter-sdk`. [README frontend](../frontend/README.md) explică instalarea permanentă pe macOS.

Următoarele funcționalități necesită sarcini și reguli aprobate separat. Nu au fost începute în această etapă.
