# SnapQuest infrastructure

Docker Swarm configuration with separate overlay networks, persistent volumes and Nginx inside the frontend container.
One PostgreSQL instance hosts three databases; Evaluation Service runs with two replicas.

## Run
Use Docker Desktop, an active Swarm (`docker swarm init` once if inactive) and Flutter SDK on PATH. Run from the repository root.
Copy `infrastructure/.env.example` to `infrastructure/.env` if missing and adjust its public settings first.
All images and the external Docker Secrets named in `stack.yml` must exist before deploy; the commands below build the custom images.
```sh
set -a; source infrastructure/.env; set +a
docker build --tag "$CONTEST_IMAGE" contest-service
docker build --tag "$EVALUATION_IMAGE" evaluation-service
docker build --tag "$MINIO_IMAGE" infrastructure/minio
bash infrastructure/scripts/build-frontend.sh
docker build --tag "$FRONTEND_IMAGE" frontend
docker stack config --compose-file infrastructure/stack.yml > /dev/null
docker stack deploy --compose-file infrastructure/stack.yml --resolve-image never "$STACK_NAME"
```
`docker stack deploy` does not build images or load `.env`; preserve existing volumes and Secrets.
