# SnapQuest infrastructure

This directory defines the existing seven-service Docker Swarm architecture. The current review changes local demo-account tooling and role descriptions; it does not deploy or update the running stack.

## Services and persistence

| Service | Configuration |
| --- | --- |
| PostgreSQL | One instance; separate `snapquest_contest`, `snapquest_evaluation` and `snapquest_keycloak` databases with separate restricted login roles |
| Keycloak | Existing `snapquest` realm, four application roles, public web/Swagger clients and Authorization Code + PKCE S256 |
| Contest Service | One replica; its own database Secret; public issuer URL and internal Docker JWK URL |
| Evaluation Service | Two replicas; its own database Secret |
| Redis | Password from a Docker Secret, AOF and a persistent volume |
| MinIO | Credentials from Docker Secrets and a persistent volume |
| Flutter Web | One replica with the example configuration; Nginx runs inside the existing frontend container |

`stack.yml` retains overlay networks, DNS service names, health checks, ports, Docker Configs, external Secrets and the three persistent volumes. PostgreSQL and Redis do not publish host ports. The database initializer runs only when PostgreSQL starts with an empty volume; it must not be used to rename users or databases in an existing deployment.

Service credentials remain separate from application demo passwords. `create-secrets.sh` generates random service passwords and preserves existing files. Do not generate replacement credentials, remove volumes or redeploy the original worktree's running stack as part of this review.

## Local demo accounts

The explicit `--demo` mode uses exactly one existing application role as the username:

| Role | Username |
| --- | --- |
| organizer | `organizer` |
| participant | `participant` |
| evaluator | `evaluator` |
| administrator | `administrator` |

There is no default demo password. You choose it through a hidden terminal prompt or an owner-only private file. Passwords and tokens are not accepted as command-line values; use the full option names shown below. The script does not change Keycloak password policies, client configuration, registration settings or JWT validation. `administrator` is an application account in `snapquest`; it is not the existing Keycloak bootstrap administrator in the `master` realm.

### Connect to the existing local Keycloak

Run commands from this worktree's repository root:

```sh
cd "$HOME/Projects/SnapQuest-SCD-microservices"
export KEYCLOAK_PUBLIC_URL=http://localhost:8080
export KEYCLOAK_ADMIN_USER=snapquest_admin
export KEYCLOAK_ADMIN_PASSWORD_FILE="$HOME/Projects/SnapQuest-SCD/infrastructure/.secrets/keycloak_admin_password"
```

The password-file variable references the original private file; it does not copy it. Keep the existing administrator username and password. If your original deployment uses different non-secret connection settings, use those existing settings. No `.env` or `.secrets` directory needs to be copied into this worktree.

The account script calls only the user-creation and role-mapping operations it needs. It does not call `reconcile`, restart services or reconfigure the realm. Administrative authentication continues to use the existing `admin-cli` mechanism; application users still log in through Authorization Code + PKCE.

### Create an organizer with a hidden password prompt

In an interactive terminal:

```sh
python3 -B infrastructure/scripts/create-demo-user.py --demo --role organizer
```

Enter your chosen local demo password twice. The prompt does not echo it. A non-interactive session or an insecure terminal fallback is rejected; use a private file in that case. The command prints only the username, roles and path of the generated credential file.

The credential record is saved as `infrastructure/.secrets/demo-user-<Keycloak-ID>.json`, with mode `0600` inside a mode `0700` directory. This ignored file contains the selected password so you can retrieve it privately later. Existing credential files are never overwritten.

Open `http://localhost:8088`, select **Login**, and sign in to Keycloak with username `organizer` and the password you selected. The existing Flutter application initializes its profile and reads the role from the authenticated backend response. The organizer can then create and browse contests. Swagger remains at `http://localhost:8081/swagger-ui.html`.

### Use an existing private password file

To prepare a new private input file without putting its contents in shell history:

```sh
umask 077
mkdir -p infrastructure/.secrets
chmod 700 infrastructure/.secrets
touch infrastructure/.secrets/demo-password
chmod 600 infrastructure/.secrets/demo-password
```

Open `infrastructure/.secrets/demo-password` in your editor, enter only your chosen password as one UTF-8 line, and save it. The file must be owned by your current user, inaccessible to group/other users and not a symbolic link. `0400` is also accepted when the file is read-only.

```sh
python3 -B infrastructure/scripts/create-demo-user.py --demo --role organizer --password-file infrastructure/.secrets/demo-password
```

That file may also supply the password for the other local presentation accounts:

```sh
python3 -B infrastructure/scripts/create-demo-user.py --demo --role participant --password-file infrastructure/.secrets/demo-password
python3 -B infrastructure/scripts/create-demo-user.py --demo --role evaluator --password-file infrastructure/.secrets/demo-password
python3 -B infrastructure/scripts/create-demo-user.py --demo --role administrator --password-file infrastructure/.secrets/demo-password
```

Run each username's creation only once. If it already exists, the command exits with status `1` and leaves its password, roles and profile unchanged. It does not reuse, update or reset an existing account, including when another request creates it between lookup and insertion. Use the existing credentials, or use a different custom username in random mode. No automatic delete/reset option is provided.

Keycloak remains the authority for password policy. A rejected password produces an HTTP error without echoing the password or server response body. If role assignment or local credential storage fails after user creation, the script explicitly reports the partial result; review that new account in Keycloak before retrying. It never resets an existing account to recover.

### Existing random-credential mode

These commands retain their existing behavior and do not prompt:

```sh
python3 -B infrastructure/scripts/create-demo-user.py
python3 -B infrastructure/scripts/create-demo-user.py --role organizer
python3 -B infrastructure/scripts/create-demo-user.py --username presentation-organizer --role organizer
```

Without `--username`, a random `snapquest-demo-...` username is generated. The default role is `participant`; repeated `--role` options are still available in random mode. Passwords are generated using `secrets.token_urlsafe(24)` and saved privately, not printed. Existing Python callers of `KeycloakAdmin.create_user(username, roles, email=None)` remain compatible; supplying `password=` is optional and keyword-only.

## Files

| Path | Purpose |
| --- | --- |
| `.env.example` | Public, shell-compatible example configuration; no passwords |
| `stack.yml` | Swarm services, networks, volumes, Configs and Secret references |
| `postgres/init-databases.sh` | Separate databases/roles and database permissions on first initialization |
| `keycloak/snapquest-realm.json` | Import configuration, role descriptions, public clients, redirects, PKCE and audience mappers |
| `keycloak/start.sh`, `keycloak/healthcheck.sh` | Secret-based startup and the existing management health probe |
| `redis/start.sh` | Secret-based authentication and AOF |
| `minio/Dockerfile`, `minio/.dockerignore`, `minio/start.sh` | Pinned official binary and checksums, non-root runtime and Secret-based credentials |
| `scripts/create-secrets.sh` | Random local service-credential files; existing values are preserved |
| `scripts/keycloak_admin.py` | Administration helpers and the existing explicit client-reconciliation entry point |
| `scripts/create-demo-user.py` | Explicit local demo mode and preserved random-credential mode |
| `scripts/build-frontend.sh` | Flutter release build with public browser URLs |
| `scripts/test_demo_users.py` | Offline account-creation, input-security, duplicate/race and compatibility tests |

The role descriptions in the import file are English. Editing an import file does not overwrite a realm already stored in the persistent Keycloak database. No live role descriptions or realm settings are changed by this review.

## Verification without deployment

The account tests use mocks and temporary private files outside the repository. They do not contact Keycloak, provision users or modify Docker:

```sh
python3 -B infrastructure/scripts/test_demo_users.py
python3 -B infrastructure/scripts/create-demo-user.py --help
python3 -m json.tool infrastructure/keycloak/snapquest-realm.json > /dev/null
bash -n infrastructure/postgres/init-databases.sh infrastructure/keycloak/start.sh infrastructure/keycloak/healthcheck.sh infrastructure/scripts/create-secrets.sh infrastructure/scripts/build-frontend.sh
sh -n infrastructure/redis/start.sh infrastructure/minio/start.sh
```

Validate the stack with temporary non-secret environment values in a subshell. This does not load a private `.env`, build images, create Secrets or deploy services:

```sh
(
  set -a
  . infrastructure/.env.example
  set +a
  export STACK_NAME=snapquest-validation
  export SECRET_PREFIX=snapquest_validation
  docker stack config --compose-file infrastructure/stack.yml > /dev/null
)
git diff --check
```

Deployment still requires prebuilt images and registered Docker Secrets. `docker stack deploy` does not build images or automatically load `.env`. Do not deploy from this worktree until that step is separately approved.
