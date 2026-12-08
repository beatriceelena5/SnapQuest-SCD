# SnapQuest frontend

Flutter Web application for public contest browsing, organizer contest creation and user profiles.
Login uses Keycloak Authorization Code + PKCE with the public `snapquest-web` client; no client secret is needed.

## Run and test
From `frontend/`, with Flutter SDK on PATH:
```sh
flutter pub get
flutter run -d chrome --web-port 5173
flutter analyze
flutter test
flutter build web --release --no-web-resources-cdn
```

## Configuration
Defaults: Keycloak issuer `http://localhost:8080/realms/snapquest` and Contest API `http://localhost:8081`.
Override them with `--dart-define=KEYCLOAK_ISSUER=...` and `--dart-define=CONTEST_API_URL=...` on run/build commands.
Login and API calls require the running Swarm stack; use browser-accessible URLs rather than Docker DNS names.
Nginx serves `build/web/` in Docker; follow the [infrastructure instructions](../infrastructure/README.md) to build the image and deploy.
