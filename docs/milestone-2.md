# Pregătirea Milestone 2 – 11 decembrie 2026

Pe `feature/backend-openapi-first` există acum un flux funcțional verificat: autentificare Keycloak prin Swagger UI, JWT validat de Contest, autorizare prin roluri și profil inițializat/citit din PostgreSQL prin JPA. [Ghidul demonstrației](keycloak-profiles.md) și [raportul testelor](keycloak-profiles-verification.md) conțin pașii și dovezile.

Aceasta nu reprezintă finalizarea întregului milestone: frontendul Flutter și integrarea sa SSO nu sunt încă implementate. [Propunerea contractului concursurilor](proposals/contest-api-v1.md) așteaptă aprobare.

| Cerință | Implementat și verificat | Rămas pentru etapele următoare |
| --- | --- | --- |
| SSO prin Keycloak | Login real Authorization Code + PKCE în Swagger; JWT verificat de Contest, inclusiv emitent, semnătură, timp și audiență | Login/logout și experiența SSO în Flutter; securitatea Evaluation la etapa sa |
| Roluri și profil automat | Cele patru roluri realm; PUT inițializează idempotent, GET citește; rolurile sunt numai din tokenul curent | Flutter va apela PUT automat după login; permisiunile operațiilor de concurs se vor confirma separat |
| PostgreSQL prin ORM | Entitate, repository, tranzacții, schemă SQL idempotentă, unicitate subiect; concurență și persistență testate | Alte entități numai după aprobarea contractelor |
| Integrare prin Docker Swarm | Keycloak → Contest → PostgreSQL funcțional, DNS intern JWK, Secrets, overlay, volume; Evaluation rămâne cu două replici | Integrarea frontendului și a funcționalităților viitoare |
| Parte funcțională | Profilul propriu, cu crearea și reutilizarea datelor reale; teste automate Java, E2E și în browser | Fluxul de concursuri, după aprobarea contractului |

## Limita acestei implementări

Nu sunt implementate voturi, jurizare, clasamente, atribuirea SnapPoints, caching distribuit, rate-limiting, upload de fotografii sau reguli noi de business. Regulile de domeniu rămân cele din PDF-ul Milestone 1; documentul local este ignorat individual de Git.

SDK-ul Flutter lipsește din PATH în mediul de pregătire. Sunt oferite instrucțiunile de instalare; nu se fabrică manual proiectul generat. Frontendul este definit cu zero replici până la generare, compilare și construirea imaginii sale.

## Pașii următori, după aprobare

1. Instalarea și verificarea SDK-ului Flutter, apoi generarea proiectului web cu `flutter create`.
2. Integrarea OIDC Flutter → Keycloak → Contest și apelarea PUT după autentificare.
3. Confirmarea și implementarea contractului pentru gestionarea concursurilor conform M1.
4. Extinderea testelor de integrare pentru frontend și pregătirea prezentării pe scenariul final ales.

Aceste funcționalități nu sunt implementate acum. Dezvoltarea lor va continua pe același branch, în commituri logice numai după aprobare.
