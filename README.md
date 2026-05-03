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

**AC / architecture baseline:** greenfield scaffolds should use the official PWA
generator (React + TypeScript), run **only inside a container**:

```bash
docker run --rm -it -v "$(pwd):/workspace" -w /workspace node:22-bookworm \
  npm create @vite-pwa/pwa@latest web -- --template react-ts
```

The `--` separates npm’s args from the generator’s; without it, `--template` may not reach the CLI. If the upstream tool changes, follow the current [Vite PWA getting started](https://vite-pwa-org.netlify.app/guide/) docs (or run `npm create @vite-pwa/pwa@latest` interactively and pick **React** + **TypeScript**).

**This repository:** the committed `web/` tree was produced with an **equivalent**
path — `create-vite` (React TS) plus `vite-plugin-pwa` — so the checked-in
`package.json`, `vite.config.ts`, and PWA settings are the source of truth for
this project. Use either route for a brand-new folder; for this repo, prefer
cloning over re-running generators unless you intend to replace `web/`.

```bash
# Equivalent path (matches what is committed today)
docker run --rm -it -v "$(pwd):/workspace" -w /workspace node:22-bookworm \
  npx --yes create-vite@latest web --template react-ts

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

## Group name rules (product decision — do not deviate)

- Whitespace is trimmed before validation and before persisting.
- Trimmed length: **2–50 characters**.
- Allowed characters: any printable Unicode — letters, digits, spaces, punctuation. This covers Spanish ñ, accents, and emoji naturally.
- Violating these constraints returns `400 VALIDATION_ERROR` from the API; the web form mirrors the same rules client-side.

Manual API check (requires a registered access token):

```bash
# Create a group
curl -i -X POST http://localhost:8080/api/v1/groups \
  -H "Authorization: Bearer <access_token>" \
  -H "Content-Type: application/json" \
  -d '{"name":"Viaje a Roma","displayName":"Paulo"}'

# Fetch the group (201 response contains the id)
curl -i http://localhost:8080/api/v1/groups/<group-uuid> \
  -H "Authorization: Bearer <access_token>"
```

## Manual smoke verification

After `docker compose --profile dev up --build`:

1. **Database** — `docker compose ps` shows `db` as healthy (green).
2. **API health** — `curl http://localhost:8080/actuator/health` returns `{"status":"UP"}`.
3. **Web shell** — open http://localhost:3000 in a browser; the Vite PWA shell loads.

### Web: Create group (Story 2.1)

1. Open http://localhost:3000 in a browser and register a new user (or log in if already registered).
2. Navigate to `/groups/new` — verify the create group form shows:
   - Label "Nombre del grupo" above a text input
   - Label "Tu nombre en el grupo" above a text input
   - "Crear grupo" button (primary)
   - "Cancelar" button (secondary)
3. Fill in a group name (e.g. "Viaje a Roma") and a display name (e.g. "Paulo"), click "Crear grupo".
4. Verify you are redirected to `/groups/:id` with the group name displayed prominently.
5. Verify the group hub shows placeholder sections: "Invitar amigos", "Miembros", "Gastos" (each says "Próximamente").
6. Verify the DB has a `groups` row and a `group_members` row with `status = 'approved'` and `display_name` matching your input.
   ```bash
   docker exec pagamepobre-db-1 psql -U postgres -d pagamepobre -c "SELECT * FROM groups;"
   docker exec pagamepobre-db-1 psql -U postgres -d pagamepobre -c "SELECT * FROM group_members;"
   ```
7. Try submitting with an empty group name — verify a Spanish error is shown inline.
8. Try submitting with a 1-character name — verify "El nombre debe tener al menos 2 caracteres" is shown.
9. Navigate to `/groups/nonexistent-uuid` — verify you are redirected to `/` with a notification.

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
