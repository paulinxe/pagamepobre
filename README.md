# pagamepobre

Spanish-language PWA for splitting group expenses.

**Host prerequisite: Docker only.** No JDK or Node on the host machine — every build
and dev tool runs inside containers.

---

## Quick start (development)

```bash
# 1. Copy secrets file (edit POSTGRES_PASSWORD before continuing)
cp .env.example .env

# 2. Start the full dev stack (db + api hot-reload + web Vite dev server)
docker compose --profile dev up --build
```

| Service | Host URL |
|---------|----------|
| API (Spring Boot) | http://localhost:8080 |
| API health | http://localhost:8080/actuator/health |
| Web (Vite dev) | http://localhost:3000 |
| PostgreSQL | localhost:5432 |

API config: `api/src/main/resources/application.yml` (defaults) and `application-dev.yml` (when `SPRING_PROFILES_ACTIVE=dev`). Database URL and credentials are read from `SPRING_DATASOURCE_*` — set via `.env` / Compose (see `.env.example`).

### First-time dependency prefetch (optional, speeds up `compose up`)

The dev containers download dependencies on the first run. You can pre-fetch them
into the named Docker volumes before starting:

```bash
# Pre-fetch Maven dependencies (api)
docker compose run --rm --no-deps api mvn dependency:go-offline

# Install npm packages (web)
docker compose run --rm --no-deps web npm install
```

These write into the `maven_cache` and `node_modules` named volumes respectively
and are skipped on subsequent runs.

---

## One-off scaffold commands (run inside containers — not on the host)

These commands are only needed when generating the initial Spring Boot or Vite
project. They run inside temporary containers so no JDK/Node is required on the host.

### Generate Spring Boot baseline (api/)

```bash
docker run --rm -v "$(pwd)/api:/out" curlimages/curl:latest \
  curl -sL "https://start.spring.io/starter.zip" \
    -d type=maven-project \
    -d language=java \
    -d bootVersion=4.0.4 \
    -d javaVersion=25 \
    -d packaging=jar \
    -d groupId=com.pagamepobre \
    -d artifactId=api \
    -d name=pagamepobre-api \
    -d dependencies=web,security,jdbc,postgresql,validation,actuator \
    -o /out/pagamepobre-api.zip

# Then unzip inside a JDK container and move contents into api/
docker run --rm -v "$(pwd)/api:/out" eclipse-temurin:25-jdk \
  bash -c "cd /out && jar -xf pagamepobre-api.zip && rm pagamepobre-api.zip"
```

### Generate Vite PWA baseline (web/)

```bash
docker run --rm -it -v "$(pwd):/workspace" -w /workspace node:22-bookworm \
  npx --yes create-vite@latest web --template react-ts

# Then add vite-plugin-pwa inside the container
docker run --rm -v "$(pwd)/web:/workspace" -w /workspace node:22-bookworm \
  npm install --save-dev vite-plugin-pwa
```

---

## Production image builds

The Dockerfiles use the `runtime` target for slim production images (no JDK/Node
in the final image):

```bash
# Build the API runtime image
docker build --target runtime -t pagamepobre-api:latest ./api

# Build the web runtime image (nginx-unprivileged serving vite build output)
docker build --target runtime -t pagamepobre-web:latest ./web
```

The web runtime image serves static assets on port **8080** via
[`nginxinc/nginx-unprivileged`](https://hub.docker.com/r/nginxinc/nginx-unprivileged)
(UID 101, no root required).

---

## Manual smoke verification

After `docker compose --profile dev up --build`:

1. **Database** — `docker compose ps` shows `db` as healthy (green).
2. **API health** — `curl http://localhost:8080/actuator/health` returns `{"status":"UP"}`.
3. **Web shell** — open http://localhost:3000 in a browser; the Vite PWA shell loads.

---

## Container image choices

| Role | Image | Notes |
|------|-------|-------|
| PostgreSQL | `postgres:17` | Pin to major; review on each Postgres minor LTS cycle |
| API build/dev | `maven:3-eclipse-temurin-25` | Temurin JDK 25 + Maven 3 |
| API runtime | `eclipse-temurin:25-jre` | JRE only, UID 10001 (non-root) |
| Web build/dev | `node:22-bookworm` | Node 22 LTS (Active LTS) |
| Web runtime | `nginxinc/nginx-unprivileged:stable-alpine` | UID 101, port 8080 (non-root) |

### Upgrade policy

- **postgres:17** — update to `postgres:18` (or next LTS) when upstream support ends
  for 17 and after running migration tests locally.
- **eclipse-temurin / node** — follow Adoptium and Node.js LTS release calendars;
  update base image tags in both Dockerfiles in the same PR.

### Non-root execution

Both `api` and `web` processes run as a dedicated non-root user in **dev and
runtime** stages:

- **api** — UID/GID `10001` (`app` group); Maven cache at `/home/app/.m2` (named
  volume), build output at `/var/maven-target` (named volume; not under the
  `./api` bind mount so Maven can always create `classes/`).
- **web** — UID `1000` (`node` user, built into the Node image) in dev; UID `101`
  (nginx-unprivileged default) in production serving.
- **db** — official `postgres` image already runs as the unprivileged `postgres` user.

---

## Repository layout

```
.
├── docker-compose.yml        # dev stack (--profile dev) + db always-on
├── .env.example              # variable reference — copy to .env, never commit .env
├── README.md
├── .gitignore
├── api/                      # Spring Boot Maven project
│   ├── Dockerfile            # multi-stage: builder → dev → runtime
│   └── src/main/resources/db/migration/   # Flyway migrations
└── web/                      # Vite PWA React-TS project
    └── Dockerfile            # multi-stage: builder → dev → runtime
```
