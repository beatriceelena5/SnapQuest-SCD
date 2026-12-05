# SnapQuest Flutter Web

Aplicație Flutter reală: Login → Keycloak → profil propriu → Logout. Structura a fost generată cu `flutter create --empty --platforms=web --org ro.snapquest --project-name snapquest --no-pub frontend`, folosind **Flutter 3.50.2 / Dart 3.14.2**. Nginx și Dockerfile-ul existente sunt păstrate; Nginx rămâne în containerul frontendului.

Fundația backend Keycloak/profiluri este publicată în commitul [`3cde8d8`](https://github.com/beatriceelena5/SnapQuest-SCD/commit/3cde8d855b8451074dc4b4500dadb9d516837679), iar integrarea Flutter SSO în [`83ea839`](https://github.com/beatriceelena5/SnapQuest-SCD/commit/83ea839). Etapa curentă adaugă lista publică, detaliile și formularul organizer pentru concursuri pe același branch, fără commit nou până la aprobare. [Ghidul concursurilor M2](../docs/contests-m2.md) conține contractul, clasele și demonstrația completă.

## SDK pe macOS

Pe Mac-ul verificat, Flutter lipsea din PATH și din locațiile uzuale. Sunt necesare Git, Command Line Tools și Chrome; nu sunt necesare Android SDK, Xcode complet sau CocoaPods pentru ținta web.

```sh
uname -m
xcode-select -p
git --version
```

Pentru Apple Silicon (`arm64`), instalează SDK-ul oficial macOS ARM64 din [ghidul Flutter](https://docs.flutter.dev/install/manual). Arhiva/catalogul Google au răspuns 404 în această sesiune; alternativa verificată a fost sursa oficială, pe tag-ul stable testat:

```sh
mkdir -p "$HOME/development"
git clone --depth 1 --branch 3.50.2 https://github.com/flutter/flutter.git "$HOME/development/flutter"
export PATH="$HOME/development/flutter/bin:$PATH"
flutter --version
dart --version
flutter doctor -v
flutter devices
```

SDK-ul își descarcă automat componentele Dart/web necesare. Pentru terminalele viitoare poți adăuga exportul PATH în `~/.zprofile`; nu este modificat automat de implementare. În IntelliJ setează acest director ca Flutter SDK și folosește pluginurile Flutter/Dart dacă vrei rulare directă din IDE.

În sesiunea de implementare SDK-ul este separat de repository, în `/private/tmp/snapquest-flutter-sdk`, cu revizia `7ba05ddf9b7af365a5d690bd7c42718d74a17a75`. Pentru utilizare după curățarea directoarelor temporare instalează-l în directorul permanent de mai sus. Nu mai rula `flutter create` peste sursele deja implementate.

## Structura Dart

```text
frontend/
├── lib/
│   ├── main.dart                  # pornire și inițializarea sesiunii
│   ├── app.dart                   # temă, navigarea între stările UI
│   ├── config/app_config.dart     # URL-uri publice și callback
│   ├── auth/
│   │   ├── authentication_service.dart
│   │   ├── oidc_authentication_service.dart
│   │   └── session_controller.dart
│   ├── models/user_profile.dart   # cele cinci câmpuri ale contractului
│   ├── models/contest.dart        # cerere de opt câmpuri, răspuns, date locale/UTC
│   ├── services/profile_api.dart  # Bearer access token, PUT și GET
│   ├── services/contest_api.dart  # GET public și POST cu access token
│   └── pages/
│       ├── login_page.dart
│       ├── profile_page.dart
│       ├── contest_list_page.dart
│       ├── contest_create_page.dart
│       └── contest_detail_page.dart
├── web/
│   ├── index.html, manifest.json, favicon.png, icons/
│   └── auth/callback.html, callback.js
├── test/
│   ├── session_controller_test.dart
│   ├── app_test.dart
│   ├── contest_test.dart
│   ├── contest_pages_test.dart
│   └── helpers/fake_authentication.dart
├── pubspec.yaml, pubspec.lock, analysis_options.yaml, .metadata
├── Dockerfile, .dockerignore
└── nginx/default.conf
```

Fișierele platformei, `.metadata`, `.gitignore` și structura inițială provin de la SDK. `lib/`, callback-ul și testele au fost apoi implementate pentru fluxul aprobat. `.dart_tool/`, `build/`, configurațiile IDE și rapoartele locale sunt ignorate de Git; `pubspec.lock` este versionat.

SDK-ul Flutter 3.50 generează dependența standard `material_ui` pentru componente Material; am păstrat-o în locul importului Flutter Material depreciat. Dependențele adăugate sunt `oidc` **5.0.2**, `oidc_web_core` **1.2.2** rezolvat în lockfile și `http` **1.6.0**. Nu este adăugat un serviciu de autentificare propriu.

## Cum funcționează OIDC

`OidcAuthenticationService` folosește biblioteca [oidc](https://pub.dev/packages/oidc), cu suport web, discovery OIDC, Authorization Code + PKCE și RP-Initiated Logout. Clientul este `snapquest-web`, public (`OidcClientAuthentication.none`); nu există client secret.

Login deschide Keycloak în aceeași filă. Biblioteca pregătește `state`, `nonce` și PKCE S256. Keycloak revine la `/auth/callback.html`; scriptul scurt transmite rezultatul către mecanismul de stocare al bibliotecii și revine la aplicație. El verifică existența cererii și originea întoarcerii, fără parsare JWT. Biblioteca validează rezultatul și tokenurile. Nu sunt dezactivate validările sale.

La reluarea aplicației, `SessionController` cere **access tokenul**, execută PUT `/api/v1/users/me`, apoi GET pe aceeași adresă. UI afișează username, email și rolurile răspunsului GET. Nu ia rolurile drept autoritate din parametri, URL sau ID token. Backendul continuă să valideze JWT și să decidă accesul.

`OidcWebStore` gestionează stocarea, cu criptarea tokenurilor cerută prin WebCrypto/IndexedDB; browserul localhost folosit la laborator suportă aceste API-uri. Aceasta este stocare în browser, nu un cookie HttpOnly. Nu sunt scrise tokenuri/parole în cod, loguri sau capturi. Callback-ul este exclus din access log-ul Nginx și are `no-store` / `no-referrer`.

Logout folosește endpointul OIDC de închidere a sesiunii Keycloak, apoi revine prin același callback și șterge sesiunea locală prin bibliotecă. Este diferit de simpla ascundere a paginii de profil. O reautentificare reapelează PUT, iar unicitatea subiectului este garantată în PostgreSQL de backend.

Documentație: [configurare web](https://bdaya-dev.github.io/oidc/oidc-getting-started/), [utilizarea managerului](https://bdaya-dev.github.io/oidc/oidc-usage/), [OidcWebStore](https://pub.dev/documentation/oidc_web_core/latest/oidc_web_core/OidcWebStore-class.html).

## Dezvoltare

```sh
cd frontend
flutter pub get
flutter analyze
flutter test
flutter run -d chrome --web-port 5173
```

Pentru un browser deschis manual, folosește `flutter run -d web-server --web-port 5173` și adresa **http://localhost:5173**. Clientul Keycloak și CORS folosesc origini exacte; `127.0.0.1` este altă origine și nu este adăugat implicit.

Valorile implicite din `AppConfig` sunt:

- emitent: `http://localhost:8080/realms/snapquest`;
- API: `http://localhost:8081`;
- callback: originea paginii curente + `/auth/callback.html`.

Pentru alte URL-uri publice folosește `--dart-define=KEYCLOAK_ISSUER=...` și `--dart-define=CONTEST_API_URL=...`. Nu introduce DNS Docker în aceste valori. Setările sunt publice, incluse la compilare; schimbarea mediului necesită rebuild. Actualizează coerent URL-urile din `.env`, clientul Keycloak și originile CORS.

## Build și Swarm

Din rădăcina repository-ului, după încărcarea explicită a variabilelor `.env`:

```sh
bash infrastructure/scripts/build-frontend.sh
docker build --tag "$FRONTEND_IMAGE" frontend
```

Scriptul folosește Flutter din PATH sau din `FLUTTER_BIN`. Transmite emitentul și API-ul public din variabile și construiește release cu resursele web ale motorului incluse local (`--no-web-resources-cdn`). Dockerfile-ul copiază buildul real în Nginx; nu generează o pagină substitut.

Pentru un stack nou se folosește `docker stack deploy`, după buildul imaginilor, conform README-ului principal. Pentru stack-ul persistent deja creat, configurația realm-ului se aplică prin API-ul administrativ; Docker Configs existente sunt imutabile. Actualizează numai serviciile necesare, fără oprirea bazelor sau a Evaluation:

```sh
python3 -B infrastructure/scripts/keycloak_admin.py
docker service update --no-resolve-image --force --detach=true --image "$CONTEST_IMAGE" --env-add "FRONTEND_PUBLIC_URL=$FRONTEND_PUBLIC_URL" --env-add "FRONTEND_DEV_URL=$FRONTEND_DEV_URL" "${STACK_NAME}_contest-service"
docker service update --no-resolve-image --force --detach=true --image "$FRONTEND_IMAGE" --replicas 1 "${STACK_NAME}_frontend"
```

Construiește și imaginea Contest înainte de actualizare, deoarece integrarea adaugă CORS strict. Pentru mediul verificat, exportă `STACK_NAME=snapquest-setup-check` și `SECRET_PREFIX=snapquest_setup_check`. Frontendul este **1/1**, Evaluation rămâne **2/2**, volumele sunt păstrate.

## Demonstrație Milestone 2

1. Verifică `docker stack services "$STACK_NAME"` și `bash tests/smoke-health.sh`.
2. Rulează `python3 -B infrastructure/scripts/keycloak_admin.py`, apoi `python3 -B infrastructure/scripts/create-demo-user.py --role participant` pentru un cont nou. Datele de login sunt numai în fișierul privat afișat.
3. Deschide **http://localhost:8088**, apasă **Login**, autentifică-te în Keycloak.
4. Arată profilul: username, email, roluri. Aplicația a executat automat PUT și GET; nu sunt pagini fictive sau date statice de profil.
5. Reîncarcă pagina, apoi apasă **Logout**. La Login din nou, Keycloak solicită autentificarea; profilul existent este reutilizat.
6. Pentru dovada fără duplicate și verificarea erorilor, prezintă testul automat de mai jos. Nu include parolele sau panourile de request cu tokenuri în capturi.

Adrese: Flutter/Nginx `http://localhost:8088`, health frontend `/healthz`, Keycloak `http://localhost:8080`, Contest Swagger `http://localhost:8081/swagger-ui.html`.

## Verificări

```sh
cd frontend
flutter analyze
flutter test
cd ..
mvn -f contest-service/pom.xml --batch-mode --no-transfer-progress clean verify
STACK_NAME=snapquest-setup-check python3 -B tests/flutter_web_e2e.py
```

Testele Flutter folosesc autentificare/API simulate și verifică stările UI, ordinea PUT/GET și concursurile. Testele separate folosesc Chrome, Keycloak, API și PostgreSQL reale; înregistrează numai rezultate fără tokenuri. Folosesc transportul Java/Chrome existent, fără bibliotecă sau serviciu suplimentar de browser. [Raportul Flutter SSO](../docs/flutter-sso-verification.md) este istoric; [raportul concursurilor](../docs/contests-verification.md) conține verificările curente.

## Concursuri

Butonul **Concursuri** este disponibil și înainte de Login. Lista și detaliile citesc backendul fără token. După login cu organizer, **Creează concurs** deschide formularul cu cele opt câmpuri aprobate; valoarea Boolean trebuie aleasă explicit. POST folosește access tokenul, apoi lista este reîncărcată. Pagina de profil și Logout rămân pe ecranul principal.

Datele se introduc ca `AAAA-LL-ZZ HH:mm` în ora locală a browserului, se trimit în UTC și se afișează local. Sunt permise datele trecute și perioadele suprapuse; se compară numai începutul și sfârșitul fiecărui interval. [Ghidul M2](../docs/contests-m2.md) explică schema și demonstrația pas cu pas.

Pentru testele reale ale concursurilor, rulează secvențial din rădăcina repository-ului:

```sh
STACK_NAME=snapquest-setup-check python3 -B tests/contests_e2e.py
STACK_NAME=snapquest-setup-check python3 -B tests/contests_browser_e2e.py
```

Aceste teste repornesc Contest și elimină doar datele proprii. Nu le rula în timpul unei demonstrații. Nu există dependențe Flutter noi în această etapă.
