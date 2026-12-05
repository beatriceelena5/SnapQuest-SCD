# Pregătirea Milestone 2 – 11 decembrie 2026

Această etapă realizează structura și pornirea tehnică a proiectului. Nu reprezintă finalizarea milestone-ului.

Pe `feature/backend-openapi-first`, Contest are și generator Maven, contract YAML inițial gol și Swagger UI. Acestea pregătesc implementarea primului flux; nu reprezintă gestionarea funcțională a concursurilor. [Propunerea contractului](proposals/contest-api-v1.md) așteaptă aprobare.

| Cerință | Baza pregătită | Ce mai trebuie implementat |
| --- | --- | --- |
| SSO prin Keycloak | Server, bază dedicată, realm și client public cu PKCE | Login/logout Flutter, validarea tokenurilor în backenduri și demonstrarea SSO |
| Roluri și profil automat | Rolurile globale din M1 declarate în realm | Maparea rolurilor, autorizare și profil creat/actualizat din datele autentificării |
| PostgreSQL prin ORM | Spring Data JPA/Hibernate, driver, configurație și baze izolate | Entități și repositories, salvare/citire reală și verificări de persistență |
| Integrare prin Docker Swarm | Stack, rețele overlay, Secrets, volume, Evaluation cu două replici | Validarea fluxului aplicației între componente, inclusiv frontend |
| Parte funcțională | Health și pornirea infrastructurii | Un flux autentificat care folosește date persistente; doar health nu este suficient pentru M2 |

## Limita acestei implementări

Nu sunt implementate voturi, jurizare, clasamente, atribuirea SnapPoints, caching distribuit, rate-limiting, upload de fotografii sau reguli noi de business. Regulile de domeniu rămân cele din PDF-ul Milestone 1; documentul local este ignorat individual de Git.

SDK-ul Flutter lipsește din PATH în mediul de pregătire. Sunt oferite instrucțiunile de instalare; nu se fabrică manual proiectul generat. Frontendul este definit cu zero replici până la generare, compilare și construirea imaginii sale.

## Pașii următori propuși

1. Instalarea și verificarea SDK-ului Flutter, apoi generarea proiectului web cu `flutter create`.
2. Stabilirea și implementarea fluxului OIDC Flutter → Keycloak → backend, cu validarea emitentului și a rolurilor.
3. Implementarea profilului local în Contest pe baza identificatorului Keycloak, persistat prin JPA, cu verificări pentru acces repetat și concurent.
4. Alegerea unui flux restrâns din funcționalitățile M1 pentru demonstrația M2, fără extinderea regulilor.
5. Testarea fluxului în stack și pregătirea datelor demonstrative fără credențiale versionate.

Acești pași necesită o sarcină de implementare ulterioară; nu sunt executați în branch-ul de structură inițială.
