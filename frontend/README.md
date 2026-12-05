# Frontend SnapQuest – Flutter Web

Acest director conține deocamdată configurația containerului Nginx. `lib/`, `web/`, `pubspec.yaml`, lockfile-ul și celelalte fișiere generate trebuie create cu SDK-ul Flutter real, după instalarea acestuia. Nginx rulează în containerul frontendului, nu ca microserviciu separat.

## 1. Instalare pe macOS

Verifică arhitectura și Command Line Tools:

```sh
uname -m
xcode-select -p
git --version
```

`arm64` înseamnă Apple Silicon; pentru `x86_64` alege arhiva Intel. Dacă lipsesc Command Line Tools, rulează `xcode-select --install` și finalizează instalarea din dialogul macOS.

Din [ghidul oficial de instalare manuală](https://docs.flutter.dev/install/manual), descarcă arhiva **stable** pentru macOS și arhitectura potrivită. Creează `$HOME/development` și extrage SDK-ul astfel încât executabilul să fie `$HOME/development/flutter/bin/flutter`. Nu instala SDK-ul în repository.

Adaugă o singură dată în `~/.zprofile`, folosind editorul tău:

```sh
export PATH="$HOME/development/flutter/bin:$PATH"
```

Deschide un terminal nou și verifică:

```sh
command -v flutter
flutter --version
dart --version
flutter config --enable-web
flutter doctor -v
flutter devices
```

Pentru Flutter Web sunt suficiente SDK-ul și un browser suportat; avertismentele doctor pentru Android/iOS nu împiedică acest obiectiv. [Configurarea dezvoltării web](https://docs.flutter.dev/platform-integration/web/setup) explică verificarea browserului. Înregistrează versiunea SDK folosită la generare în această documentație; ea nu este aleasă fictiv în acest setup.

## 2. Generarea proiectului cu SDK-ul instalat

Din rădăcina repository-ului:

```sh
flutter create --platforms=web --org ro.snapquest --project-name snapquest frontend
```

Comanda folosește directorul existent și generează proiectul Flutter. După generare, verifică `git diff` și păstrează instrucțiunile SnapQuest din acest README dacă generatorul propune un README propriu. Dockerfile-ul, `.dockerignore` și `nginx/` sunt configurații ale proiectului.

```sh
cd frontend
flutter pub get
flutter analyze
flutter test
flutter run -d chrome --web-port 5173
```

Dacă Chrome nu apare în `flutter devices`, poți folosi `flutter run -d web-server --web-port 5173` și deschide adresa afișată într-un browser. Clientul Keycloak este pregătit pentru `FRONTEND_DEV_URL=http://localhost:5173`, dar aplicația generată nu implementează autentificarea încă.

Versionează sursele, fișierele web generate, `pubspec.yaml` și `pubspec.lock`. `.dart_tool/` și `build/` rămân ignorate.

## 3. Build și container

```sh
flutter build web --release
cd ..
docker build --tag "$FRONTEND_IMAGE" frontend
```

Încarcă mai întâi variabilele din `infrastructure/.env`, conform README-ului principal. Dockerfile-ul copiază `frontend/build/web/`, care trebuie să existe; nu generează o aplicație substitut. `.dockerignore` permite explicit acest director pentru build-ul Docker, chiar dacă este ignorat de Git.

Activează frontendul cu `FRONTEND_REPLICAS=1`, apoi redeploy al stack-ului. Verifică `http://localhost:8088` și `/healthz`. Health-check-ul imaginii citește `/index.html`, astfel încât existența paginii compilate este verificată.

## 4. Integrare ulterioară

Nginx servește fișierele și asigură fallback la `index.html` pentru navigarea Flutter. Nu există încă proxy API, cod de autentificare sau configurație de business în Dart.

Browserul nu poate rezolva `contest-service`, `evaluation-service` sau `keycloak` din DNS-ul Docker. La integrare, URL-urile publice ale API-urilor și emitentului OIDC vor fi transmise configurației Flutter; niciun secret nu trebuie inclus în aplicația web compilată.
