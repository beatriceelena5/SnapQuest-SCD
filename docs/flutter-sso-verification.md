# Verificări Flutter Web + Keycloak SSO — 5 decembrie 2026

## Rezultat

Fluxul Flutter → Keycloak → access token → Contest → PostgreSQL funcționează în browser, cu aplicația release servită prin Nginx în Docker Swarm. Loginul folosește clientul public existent `snapquest-web`, Authorization Code și PKCE S256. Flutter apelează automat PUT, apoi GET `/api/v1/users/me`, afișează profilul, închide sesiunea prin Logout și reutilizează profilul la reautentificare.

Raport istoric al integrării Flutter, creată și publicată ulterior în commitul **`83ea839`**, peste fundația **`3cde8d855b8451074dc4b4500dadb9d516837679`**. Ambele sunt deja pe GitHub. `main`, `feature/project-setup` și Evaluation Service au fost păstrate; nu au fost create branch-uri și nu s-a executat merge/rebase. Rezultatele etapei noi de concursuri sunt în [contests-verification.md](contests-verification.md); cifrele de mai jos descriu verificarea istorică SSO.

## SDK și generare reală

Flutter lipsea din PATH și din locațiile uzuale. Mac-ul este ARM64, cu Command Line Tools și Chrome instalate. Catalogul și arhiva Google consultate au răspuns 404; a fost folosită sursa oficială:

```sh
git clone --depth 1 --branch stable https://github.com/flutter/flutter.git /private/tmp/snapquest-flutter-sdk
/private/tmp/snapquest-flutter-sdk/bin/flutter --version
```

Versiune efectivă: **Flutter 3.50.2, Dart 3.14.2**, revizia/tag-ul `7ba05ddf9b7af365a5d690bd7c42718d74a17a75` / `3.50.2`. SDK-ul și cache-ul Pub sunt în directoare temporare separate de repository. Nu s-a modificat automat PATH-ul din `~/.zprofile` sau configurația Git globală. [README-ul frontendului](../frontend/README.md) oferă instalarea permanentă și configurarea terminalului/IDE.

Comanda efectivă de generare:

```sh
flutter create --empty --platforms=web --org ro.snapquest --project-name snapquest --no-pub frontend
```

Au fost generate de SDK sursele/platforma inițială, `.metadata`, `.gitignore`, `analysis_options.yaml`, manifestul și imaginile standard web. Dockerfile-ul și configurația Nginx existente au fost păstrate. Ulterior s-au implementat codul Dart, callback-ul OIDC și testele. Nu au fost fabricate manual fișiere ale SDK-ului.

Dependențe efective: `oidc=5.0.2`, `oidc_web_core=1.2.2`, `http=1.6.0`; lockfile-ul este versionabil. `material_ui=1.1.0` este dependența UI standard din template-ul acestui SDK, păstrată pentru importurile Material curente. Nu sunt introduse microservicii, framework-uri de state management sau un client secret.

## Analiză, teste Flutter și build

Comenzile au folosit SDK-ul de mai sus, cu `CI=true`, `FLUTTER_SUPPRESS_ANALYTICS=true` și `PUB_CACHE=/private/tmp/snapquest-pub-cache`:

```sh
cd frontend
flutter analyze --no-pub
flutter test --no-pub
cd ..

set -a
source infrastructure/.env.example
set +a
export FLUTTER_BIN=/private/tmp/snapquest-flutter-sdk/bin/flutter
bash infrastructure/scripts/build-frontend.sh
docker build --quiet --tag "$FRONTEND_IMAGE" frontend
```

| Verificare | Rezultat efectiv |
| --- | --- |
| `flutter analyze --no-pub` | **PASS — No issues found** |
| `flutter test --no-pub` | **PASS — 15 teste** |
| `flutter build web --release --no-web-resources-cdn` | **PASS — build/web creat** |
| Imagine Nginx cu buildul real Flutter | **PASS — snapquest/frontend:flutter-sso** |

Cele 15 teste sunt zece execuții pentru controller/API și cinci widget tests: start anonim, PUT înainte de GET, reutilizare, Login/Logout, erori de autentificare sanitizate, token lipsă, HTTP 401/403/503, JSON invalid, încărcare, profil, retry și date nullable. Autentificarea și HTTP sunt simulate în aceste teste. Dovada integrării reale este verificarea Chrome de mai jos.

Buildul include local resursele web ale motorului Flutter. Este buildul JavaScript standard; mesajul de succes al verificării preliminare Wasm nu este raportat ca test de browser al unui build Wasm separat.

`flutter doctor -v` a fost executat. Chrome, dispozitivul web și resursele de rețea sunt detectate. Doctor raportează trei categorii cu avertismente/probleme: SDK-ul temporar nu este în PATH-ul global, Android SDK lipsește, iar Xcode/CocoaPods pentru țintele native sunt incomplete/lipsă. Aceste ținte native nu au fost instalate sau testate și nu împiedică ținta web verificată.

## Keycloak și CORS

Clientul existent `snapquest-web` a fost reconciliat și în realm-ul persistent prin `keycloak_admin.py`:

- public, standard flow activ, PKCE S256;
- fără client secret, Implicit Flow sau Direct Access Grants;
- redirect-uri exacte `http://localhost:8088/auth/callback.html` și `http://localhost:5173/auth/callback.html`;
- aceleași adrese permise explicit pentru redirect-ul după logout;
- web origins exacte 8088/5173, mapper de audiență `contest-service` păstrat;
- rolurile existente și `registrationAllowed=false` păstrate.

Backendul păstrează validarea JWT existentă pentru semnătură, emitent, expirare și audiență. Emitentul rămâne public, iar JWK este accesat prin `keycloak:8080` în rețeaua Docker. Numai pentru API-ul de profil este adăugat CORS înaintea filtrării JWT: origini exacte, GET/PUT, Authorization/Content-Type/Accept, fără wildcard și fără cookies de autentificare API. OPTIONS preflight nu este o operație de profil și nu necesită token.

Preflight real pe portul public Contest: **PASS pentru ambele origini**, cu `Access-Control-Allow-Origin` exact și fără `Access-Control-Allow-Credentials`. Origine neaprobată: **403**, fără antet de permitere. Browserul a verificat suplimentar răspunsurile autentificate și lipsa erorilor CORS.

## Deploy fără pierderea datelor

Au fost construite imaginile `snapquest/contest-service:flutter-sso` și `snapquest/frontend:flutter-sso`. Stack-ul existent este `snapquest-setup-check`, cu prefixul Secrets `snapquest_setup_check`. S-au actualizat numai Contest și frontend:

```sh
python3 -B infrastructure/scripts/keycloak_admin.py
docker stack config --compose-file infrastructure/stack.yml > /dev/null
docker service update --no-resolve-image --force --detach=true \
  --image "$CONTEST_IMAGE" \
  --env-add "FRONTEND_PUBLIC_URL=$FRONTEND_PUBLIC_URL" \
  --env-add "FRONTEND_DEV_URL=$FRONTEND_DEV_URL" \
  "${STACK_NAME}_contest-service"
docker service update --no-resolve-image --force --detach=true \
  --image "$FRONTEND_IMAGE" --replicas 1 "${STACK_NAME}_frontend"
```

Nu s-au șters/recreat volume sau baze de date. Evaluation a rămas cu două replici. Configurația `stack.yml` rămâne în formatul acceptat de Docker Stack, cu aceleași servicii/rețele/volume și Secrets. `.env.example` indică imaginile noii etape și `FRONTEND_REPLICAS=1`.

Actualizarea țintită evită rescrierea Docker Config-ului imutabil al importului Keycloak din stack-ul deja pornit. Realm-ul existent este actualizat reproductibil prin helperul administrativ; la o instalare nouă fișierul de import conține aceleași redirect-uri. Modificarea importului nu este prezentată ca actualizare automată a unui realm deja existent.

## Browser real, apoi verificare SQL

Comanda efectivă:

```sh
STACK_NAME=snapquest-setup-check \
SNAPQUEST_MAVEN_REPO_LOCAL=/private/tmp/snapquest-maven-repository \
python3 -B tests/flutter_web_e2e.py
```

**PASS — 12 scenarii în Chrome, verificarea SQL și curățarea fixture-urilor; exit code 0.**

1. Pagina Flutter reală este încărcată din Nginx; nu apelează API-ul protejat anonim.
2. Login redirecționează în aceeași filă spre clientul `snapquest-web`, cu `response_type=code` și PKCE S256.
3. Keycloak respinge o parolă greșită, fără creare/acces de profil.
4. Login corect → întoarcere în Flutter → PUT 200, apoi GET 200, Bearer access token, afișarea username/email/rolului propriu.
5. Reload restaurează sesiunea și returnează același UUID de profil.
6. Logout OIDC revine la pagina Login.
7. Login după Logout solicită din nou credențiale în Keycloak și reutilizează același UUID.
8. Blocarea cererii API prin Chrome simulează o eroare de rețea; UI afișează mesajul generic sigur.
9. Deblocare și retry → profilul este recuperat, cu același UUID.
10. Callback OAuth `access_denied` simulat cu state-ul cererii reale → mesaj sanitizat; retry permite o încercare nouă.
11. Login Keycloak real al unui utilizator fără rol SnapQuest → PUT 403, fără GET; UI afișează eroarea și Logout funcționează.
12. Nicio eroare CORS a API-ului; răspunsurile valide au originea frontend exactă.

Verificarea finală cu `psql` din PostgreSQL existent confirmă **o singură înregistrare** pentru participant după toate reautentificările și **zero** pentru utilizatorul fără rol. Nu este o simulare de repository. Sunt șterse numai aceste identități temporare și profilurile lor.

Browserul este controlat prin Java 21 HTTP/WebSocket și Chrome deja instalat, reutilizând transportul verificării Swagger; nu a fost introdus Selenium, un serviciu de browser sau alt framework. Profilul Chrome temporar este închis și șters, separat de profilul personal.

Artefacte locale ignorate de Git: `tests/results/flutter-browser.json`, `flutter-profile.png`. Captura include doar UI-ul profilului, fără tokenuri, parole sau DevTools. În dezvoltarea verificării s-au corectat accesibilitatea valorilor selectabile și o cursă la ștergerea profilului Chrome; rulările intermediare cu eșec nu sunt raportate ca succes complet.

## Regresie backend și infrastructură

| Comandă/verificare | Rezultat |
| --- | --- |
| Maven `clean verify` Contest, cu cache în `/private/tmp/snapquest-maven-repository` | **19 teste Java PASS**, generare OpenAPI și JAR PASS |
| `ProfileSecurityTest` | **13 execuții PASS**, inclusiv origini CORS permise/nepermise, preflight și 200/401 |
| `UserProfileServiceTest` | **6 PASS**, inclusiv rollback și concurență |
| `STACK_NAME=snapquest-setup-check python3 -B tests/keycloak_profile_e2e.py` | **12 scenarii reale PASS**, inclusiv token invalid/expirat, toate rolurile, două cereri concurente și persistență după repornire |
| `bash tests/smoke-health.sh` | **6 PASS**, Contest și Evaluation |
| `bash tests/smoke-contest-openapi.sh` | **5 PASS**, contract și resurse Swagger accesibile HTTP |
| Frontend `/healthz`, `/`, bootstrap JS, aplicația JS și callback JS | **PASS**, HTTP real prin Nginx |
| Callback HTML | **PASS**, HTTP 200, `Cache-Control: no-store`, `Referrer-Policy: no-referrer` |
| `nginx -t` în containerul frontend Swarm | **PASS** |
| Validare JSON realm, sintaxă build script/Python și `git diff --check` | **PASS** |

Regresia backend a repornit efectiv Contest; datele și identificatorii au persistat. Swagger este verificat HTTP în această etapă; testul său separat de autentificare în browser este documentat în raportul backendului publicat.

## Demonstrație și limite

Adresele sunt `http://localhost:8088` (Flutter/Nginx), `http://localhost:8080` (Keycloak) și `http://localhost:8081/swagger-ui.html` (Contest Swagger). Pașii compleți sunt în [README frontend](../frontend/README.md#demonstrație-milestone-2).

Stack-ul este lăsat pornit pentru demonstrație: frontend 1/1, Contest 1/1, Evaluation 2/2 și serviciile persistente existente. Pentru prima creare vizibilă în laborator folosește un utilizator nou creat prin script; contul demonstrativ folosit anterior poate avea deja profil.

Verificarea finală Docker confirmă toate cele opt containere active cu health `healthy`. Auditul fișierelor versionabile nu a găsit parole locale reale, JWT-uri sau fișiere sensibile/generate. Linkurile Markdown locale și `git diff --check` au trecut. Directorul Chrome temporar rămas din curățarea intermediară eșuată a fost șters separat, după confirmarea că nu mai era folosit de browser.

Limite explicite: testarea în browser acoperă Chrome pe macOS ARM64 și release-ul din Swarm, pe un singur nod. Nu au fost rulate alte browsere, ținte native Flutter, AMD64 sau multinod. Originea de dezvoltare 5173 este verificată prin CORS real și testele Java; nu este raportat un login separat în modul `flutter run`. Conectarea PostgreSQL direct din IntelliJ rămâne neconfigurată. SDK-ul temporar necesită instalare permanentă pentru lucru ulterior după curățarea `/private/tmp`.

Nu sunt implementate concursuri, voturi, jurizare, SnapPoints sau caching. Nu sunt declarate teste PASS pentru aceste funcționalități. Nu s-au efectuat commit, push sau merge în această etapă.
