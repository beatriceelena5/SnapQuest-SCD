# Pregătirea Milestone 2 – 11 decembrie 2026

Pe `feature/backend-openapi-first` există un flux funcțional verificat în browser: Flutter Web → Keycloak Code + PKCE → JWT validat de Contest → profil PostgreSQL prin JPA. Aplicația inițializează automat profilul cu PUT, îl citește cu GET și afișează username, email și roluri. Logout închide sesiunea Keycloak, iar reautentificarea reutilizează profilul. [Ghidul demonstrației](../frontend/README.md) și [raportul testelor curente](flutter-sso-verification.md) conțin pașii și dovezile.

Fundația backend este deja creată și publicată în commitul `3cde8d8`. Integrarea Flutter este etapa curentă, fără commit nou până la aprobare. [Propunerea contractului concursurilor](proposals/contest-api-v1.md) rămâne neimplementată și așteaptă aprobare; nu sunt adăugate reguli de business noi.

| Cerință | Implementat și verificat | Rămas pentru etapele următoare |
| --- | --- | --- |
| SSO prin Keycloak | Login/logout real în Flutter și Swagger; JWT verificat de Contest, inclusiv emitent, semnătură, timp și audiență | Securitatea Evaluation la etapa sa |
| Roluri și profil automat | Cele patru roluri realm; Flutter apelează automat PUT apoi GET; rolurile sunt numai din tokenul validat de backend | Permisiunile operațiilor de concurs se vor confirma separat |
| PostgreSQL prin ORM | Entitate, repository, tranzacții, schemă SQL idempotentă, unicitate subiect; concurență și persistență testate | Alte entități numai după aprobarea contractelor |
| Integrare prin Docker Swarm | Flutter/Nginx 1/1 → Keycloak → Contest → PostgreSQL; DNS intern JWK, Secrets, overlay, volume păstrate; Evaluation 2/2 | Funcționalitățile viitoare |
| Parte funcțională | Profil propriu real în Flutter, reautentificare fără duplicate, erori și retry; teste Java, Flutter, E2E și Chrome | Fluxul de concursuri, după aprobarea contractului |

## Limita acestei implementări

Nu sunt implementate voturi, jurizare, clasamente, atribuirea SnapPoints, caching distribuit, rate-limiting, upload de fotografii sau reguli noi de business. Regulile de domeniu rămân cele din PDF-ul Milestone 1; documentul local este ignorat individual de Git.

Aplicația a fost generată de SDK-ul oficial Flutter 3.50.2 și compilată release. În mediul de verificare SDK-ul este în `/private/tmp/snapquest-flutter-sdk`, separat de repository. Pentru lucru ulterior este documentată instalarea permanentă pe macOS. Frontendul real este servit în Nginx la `http://localhost:8088`, cu o singură replică.

## Pașii următori, după aprobare

1. Confirmarea și implementarea contractului pentru gestionarea concursurilor conform M1.
2. Continuarea Evaluation Service și a funcționalităților asociate numai în sarcinile aprobate separat.
3. Pregătirea prezentării finale pe scenariul ales, folosind date demonstrative private și testele reproductibile.

Aceste funcționalități nu sunt implementate acum. Dezvoltarea lor va continua pe același branch, în commituri logice numai după aprobare.
