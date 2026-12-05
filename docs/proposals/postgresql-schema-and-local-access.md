# Opțiuni pentru schema PostgreSQL și rularea din IntelliJ

**Actualizare pentru profiluri: inițializarea SQL Spring Boot a fost aprobată și implementată în Contest.** `db/schema.sql`, `spring.sql.init.mode=always` și `ddl-auto=validate` creează/verifică tabela `user_profiles` fără pierderea datelor. Detalii în [ghidul profilurilor](../keycloak-profiles.md). Se păstrează o singură instanță PostgreSQL, trei baze logice și roluri separate. Evaluation rămâne cu `ddl-auto=none`.

**Accesul PostgreSQL direct din IntelliJ rămâne neales.** Stack-ul nu publică portul PostgreSQL. Tabelul de mai jos păstrează variantele analizate; nu reprezintă activarea celorlalte strategii.

## Gestionarea schemei

| Variantă | Cum ar funcționa cu tehnologiile existente | Avantaje | Limitări |
| --- | --- | --- | --- |
| SQL versionat, aplicat explicit | Scripturi SQL aprobate, executate cu `psql` în baza serviciului; Hibernate rămâne cu `none` sau verifică ulterior cu `validate` | Schimbări SQL vizibile și controlate, fără dependențe suplimentare | Evidența aplicării și ordinea scripturilor trebuie gestionate explicit |
| Inițializare SQL Spring Boot | `schema.sql` și setări SQL-init într-un profil ales după aprobare | Poate pregăti automat o bază de laborator | Scripturile trebuie gândite pentru reluare; nu constituie automat istoric de migrații |
| DDL Hibernate într-un profil local | `ddl-auto=update` exclusiv în mediul de dezvoltare, dacă este aprobat | Pornire simplă când modelul este în explorare | Evoluția schemei este mai puțin controlată; nu oferă scripturi SQL versionate sau rollback |

`ddl-auto=validate` doar verifică schema; nu creează tabele. Scripturile curente `docker-entrypoint-initdb.d` ale PostgreSQL rulează numai pentru un volum inițial gol și nu actualizează automat o bază existentă.

Pentru profiluri este activată varianta SQL-init, fără un profil Spring separat. Alte tabele sau modificări de schemă vor urma contractele și regulile aprobate. Nu sunt introduse biblioteci de migrare.

## Conexiunea locală din IntelliJ

Maven poate genera și compila din IntelliJ fără PostgreSQL. Pentru a porni procesul Spring Boot direct pe macOS sau pentru o consolă JDBC în IDE este necesară o adresă PostgreSQL accesibilă hostului. `postgres` este DNS intern Docker și nu este rezolvat de procesul Java pornit pe macOS.

| Variantă | Ce se păstrează / ce ar necesita aprobare | Consecință |
| --- | --- | --- |
| Rulare în Swarm, editare/build în IntelliJ | Stack-ul existent; aplicația rulează în container cu DNS și Secrets | Nu este necesară publicarea PostgreSQL; verificările tehnice din această etapă folosesc acest mecanism deja existent |
| Rulare Java direct în IntelliJ, cu port DB de dezvoltare | Un fișier separat de override pentru publicarea aceleiași instanțe PostgreSQL și o configurație locală de rulare | Trebuie confirmate portul și accesul; schema Swarm de bază poate rămâne separată de override |

La inspectarea mediului, portul host 5432 era deja ocupat de un container PostgreSQL preexistent, fără legătură cu SnapQuest. Nu a fost utilizat sau modificat. Pentru varianta cu port de dezvoltare trebuie ales un port liber și stabilită protecția accesului; publicarea prin routing mesh Swarm nu trebuie confundată cu legarea exclusivă pe localhost a unui `docker run`.

În varianta IntelliJ direct trebuie configurate `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USER` și parola locală dintr-un fișier configtree sau din configurația privată de rulare. În Git nu se păstrează parole sau configurații IDE cu credențiale. Nu se pornește încă o instanță PostgreSQL.

Testarea în stack nu alege modul viitor de conectare directă din IntelliJ. Alegerea accesului local poate fi făcută după examinarea acestor variante; strategia SQL pentru `user_profiles` este deja aprobată.

Referințe: [inițializarea bazelor în Spring Boot](https://docs.spring.io/spring-boot/how-to/data-initialization.html), [routing mesh și publicarea porturilor Swarm](https://docs.docker.com/engine/swarm/ingress/).
