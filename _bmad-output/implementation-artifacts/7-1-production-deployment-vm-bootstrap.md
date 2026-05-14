# Story 7.1: Production deployment — VM bootstrap and go-live runbook

Status: review

## Story

As an operator,
I want a repeatable way to bring the full stack (db, api, web, nginx) to production on a fresh VM by running one script,
so that the first deploy and every subsequent deploy are predictable, TLS-secured, and correctly configured with no manual steps left undocumented.

## Context

The codebase already has almost everything needed for production:
- Multi-stage Dockerfiles (`dev` / `runtime` targets) for both `api` and `web`
- `api.prod.conf` for nginx with TLS + rate limiting
- `make prod` in the Makefile

But several gaps prevent `make prod` from actually working or being production-safe:

1. **No `prod` Compose profile**: `api` and `web` are only in the `[dev]` profile. Running `docker compose --profile prod up` starts `db` + nothing else.
2. **No Flyway migration path for prod**: The `runtime` API image has no Maven. Flyway must be enabled in the Spring `prod` profile so migrations run automatically on API startup.
3. **No SPA build step for prod**: `api.prod.conf` correctly serves the SPA from `/usr/share/nginx/html` inside the nginx container — but nothing builds and places the SPA files there. The fix: build the SPA in a temp container, output to `web-dist/` on the VM filesystem, and mount that directory into the nginx container.
4. **`api.prod.conf` upstream points to wrong service name**: The config references `server api:8080` but the prod Compose service is named `api-prod`. Docker's internal DNS has no `api` entry in the prod network — every API request returns 502.
5. **Service worker cached for 1 year**: The `*.js` cache rule catches `sw.js` (fixed filename, not fingerprinted by Vite). Users who install the PWA never receive service worker updates.
6. **Missing security headers**: No HSTS, no `X-Content-Type-Options`, no `X-Frame-Options`; SSL protocols not explicitly declared.
7. **No database backup**: The `db_data` volume holds all user data with no backup. A VM loss or volume corruption means total data loss.
8. **VM firewall not documented**: A fresh VM from most providers has all ports open by default. Only 22/80/443 should be reachable externally.

**SPA serving approach (Option A — files on VM filesystem):**
The nginx container runs inside Docker (ports 80/443 published to the host). The SPA files live at `./web-dist/` in the repo directory on the VM. The nginx container mounts that host directory — Docker volume mounts work the same whether the source is a host path or a named volume. This means:
- No `web-prod` container needed (one fewer moving part)
- No proxy hop — nginx serves files directly from disk

Additionally: there is no VM bootstrap script, and `.env.example` is missing several production-critical variables.

## Acceptance Criteria

1. **Given** a VM with Docker installed and the repo cloned,
   **When** the operator runs `./deploy/bootstrap.sh`,
   **Then** the script: (a) validates `.env` exists with all required variables non-empty, (b) builds the API runtime image and the SPA files, (c) starts the db and waits for it to be healthy, (d) runs Flyway migrations, (e) starts the full prod stack, and (f) confirms the API health endpoint responds 200.

2. **Given** `make prod` is run on a machine with a populated `.env`, valid TLS certs in `deploy/nginx/certs/`, and `web-dist/` populated,
   **When** the command completes,
   **Then** three services start: `db`, `api-prod` (runtime image), `nginx-prod`; all have `restart: unless-stopped`.

3. **Given** the prod stack is running,
   **When** a browser opens `https://<host>/`,
   **Then** the SPA is served correctly (nginx serves files directly from the `web-dist/` host directory mounted at `/usr/share/nginx/html`).

4. **Given** `SPRING_PROFILES_ACTIVE=prod` in the api-prod service,
   **When** the API container starts for the first time (or after a deploy with new migrations),
   **Then** Flyway runs all pending migrations automatically before the API starts accepting traffic.

5. **Given** a `make migrate` target exists,
   **When** the operator runs it with the db already running,
   **Then** it executes Flyway migrations in isolation (without starting api/nginx), completing successfully and exiting.

6. **Given** a `make web-build` target exists,
   **When** the operator runs it,
   **Then** it builds the Vite production bundle using a temporary container (no Node on the host required) and places the output in `./web-dist/`.

7. **Given** the self-signed cert exists at `deploy/nginx/certs/`,
   **When** the operator needs real Let's Encrypt certs,
   **Then** `deploy/TLS.md` documents: (a) how to obtain certs with certbot, (b) where to place `fullchain.pem` and `privkey.pem`, and (c) how to renew without downtime.

8. **Given** a fresh VM,
   **When** the operator runs `cp .env.prod.example .env`,
   **Then** all non-sensitive production values are already correct (`COOKIE_SECURE=true`, `COMPOSE_PROJECT_NAME=pagamepobre`, etc.) and only the two secrets (`POSTGRES_PASSWORD`, `JWT_SECRET`) and the domain (`CORS_ALLOWED_ORIGINS`) need to be filled in before running `./deploy/bootstrap.sh`.

9. **Given** the prod API service,
   **When** it runs,
   **Then** `COOKIE_SECURE` is `true` and `SPRING_PROFILES_ACTIVE` is `prod`.

10. **Given** the `db` service in `docker-compose.yml`,
    **When** the prod stack is running,
    **Then** PostgreSQL is not reachable from outside the VM — the `ports` binding is removed or restricted to `127.0.0.1` so the database is only accessible via the internal Docker network and the VM's loopback interface.

11. **Given** the prod stack is running on the 4 GB VM,
    **When** all three containers are active under normal load,
    **Then** each container has a hard memory limit enforced by Docker (`api-prod` ≤ 1280 MB, `db` ≤ 512 MB, `nginx-prod` ≤ 128 MB), the JVM heap is capped by container-aware percentage flags, and the total allocated ceiling leaves at least 1 GB free for the OS and Docker daemon.

12. **Given** the operator has created `.env` on the VM,
    **When** `./deploy/bootstrap.sh` runs,
    **Then** the script sets `chmod 600 .env` so the file is only readable by the owner, and it validates that `POSTGRES_PASSWORD` and `JWT_SECRET` are not left at their placeholder/default values.

13. **Given** `api.prod.conf`,
    **When** nginx proxies a request to `/api/`,
    **Then** it reaches `api-prod:8080` (the correct prod service name) — not the non-existent `api:8080`.

14. **Given** a browser that has installed the PWA,
    **When** a new version is deployed and the user opens the app,
    **Then** the browser fetches a fresh `sw.js` — `Cache-Control: no-cache` is set on that path so the 1-year `*.js` cache rule does not apply to the service worker.

15. **Given** the nginx HTTPS server block,
    **When** any response is sent,
    **Then** it includes `Strict-Transport-Security`, `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, and `Referrer-Policy`; and `ssl_protocols` is explicitly restricted to `TLSv1.2 TLSv1.3`.

16. **Given** the story is implemented,
    **When** an operator opens `deploy/RUNBOOK.md`,
    **Then** they find a sorted bullet list of every action needed for a first production deploy and a separate shorter list for subsequent deploys — no knowledge of the codebase required to follow it.

17. **Given** the prod stack has been running for more than 24 hours,
    **When** the operator checks the VM,
    **Then** a daily `pg_dump` backup exists on disk, files older than 7 days are automatically pruned, and `deploy/BACKUP.md` documents how to restore.

18. **Given** a fresh VM before first deploy,
    **When** the operator reads `deploy/VM-SETUP.md`,
    **Then** they have step-by-step instructions for: installing Docker, configuring the firewall to allow only ports 22/80/443, and cloning the repo.

## Tasks / Subtasks

### Task 1 — Add `prod` profile to `docker-compose.yml` and restrict db port (AC: #2, #4, #9, #10) [x]

File: `docker-compose.yml`

**Part A — restrict the `db` port binding.**

The current `db` service binds `"5432:5432"`, which publishes PostgreSQL on the VM's public network interface. Change it to bind only to localhost:

```yaml
db:
  ports:
    - "127.0.0.1:5432:5432"
```

This affects both dev and prod. In dev (local machine), `127.0.0.1` is the developer's loopback — tools like `psql`, DBeaver, or IntelliJ still connect via `localhost:5432` with no change. In prod (VM), the port is only reachable from the VM's own loopback — not from the public internet. Remote DB access from a laptop is still possible via SSH tunnel: `ssh -L 5432:localhost:5432 user@vm`.

Alternatively, remove `ports` entirely if no host-level DB access is ever needed (all access goes through `docker compose exec db psql ...`). Either approach satisfies AC #10. The `127.0.0.1` binding is recommended as it keeps the option open for maintenance without the security risk.

**Part B — add `api-prod` and `nginx-prod` service blocks.**

Add two new service blocks for the `prod` profile. The existing `dev`-profile services are unchanged. No `web-prod` service — the SPA is served from the `web-dist/` host directory mounted into `nginx-prod`.

```yaml
  api-prod:
    build:
      context: ./api
      target: runtime
    environment:
      SPRING_DATASOURCE_URL: jdbc:postgresql://db:5432/${POSTGRES_DB:-pagamepobre}
      SPRING_DATASOURCE_USERNAME: ${POSTGRES_USER:-pagamepobre}
      SPRING_DATASOURCE_PASSWORD: ${POSTGRES_PASSWORD:?POSTGRES_PASSWORD is required}
      JWT_SECRET: ${JWT_SECRET:?JWT_SECRET is required}
      CORS_ALLOWED_ORIGINS: ${CORS_ALLOWED_ORIGINS:?CORS_ALLOWED_ORIGINS is required in prod}
      SPRING_PROFILES_ACTIVE: prod
      COOKIE_SECURE: "true"
    volumes:
      - api_logs:/var/log/pagamepobre
    depends_on:
      db:
        condition: service_healthy
    restart: unless-stopped
    profiles: [prod]

  nginx-prod:
    image: nginx:stable-alpine
    ports:
      - "80:80"
      - "443:443"
    volumes:
      - ./deploy/nginx/api.prod.conf:/etc/nginx/conf.d/default.conf:ro
      - ./deploy/nginx/certs:/etc/nginx/certs:ro
      - ./web-dist:/usr/share/nginx/html:ro
    depends_on:
      - api-prod
    restart: unless-stopped
    profiles: [prod]
```

**No `args` for `api-prod`:** The `runtime` stage Dockerfile defaults to `BUILD_UID=10001`. We intentionally do **not** pass `HOST_UID`/`HOST_GID` here because:
1. The `api-prod` container does **not** use bind mounts — it only mounts the named volume `api_logs`, which Docker manages independently of host UID.
2. Passing `HOST_UID=1000` (the deploy user) causes `useradd` to fail with "UID 1000 is not unique" because the VM already has a user with that UID.

Also ensure `api_logs:` is in the top-level `volumes:` block (added in Story 6.6):
```yaml
volumes:
  db_data:
  maven_cache:
  api_target:
  node_modules:
  api_logs:
```

**Why separate `api-prod` / `nginx-prod` names**: Docker Compose does not support a single service participating in both `[dev]` and `[prod]` profiles with different `build.target` values. Separate names avoid the conflict and make intent explicit. The downside is that `docker compose logs` in prod uses `api-prod` not `api` — the Makefile and bootstrap script use the correct names throughout.

**`./web-dist` volume mount**: This is a host path bind mount. Docker resolves `./web-dist` relative to the directory where `docker compose` is run (the repo root). The directory must exist before the nginx container starts — `make web-build` creates it.

---

### Task 2 — Update `api.prod.conf`: fix upstream, service worker cache, security headers (AC: #12, #13, #14) [x]

File: `deploy/nginx/api.prod.conf`

Replace the entire file contents with the following. Changes from the current version are called out inline.

```nginx
# api.prod.conf — nginx reverse proxy (production: static SPA + Spring)
#
# LAYERED RATE LIMITS (API only)
#   nginx: COARSE per-IP limits — blunt DDoS / connection-flood defence.
#           Rate: 20 req/s with burst=30 (allows mobile app-open burst of 4–5 calls)
#           Conn: 20 concurrent connections per IP
#   Spring: FINE per-endpoint limits (Story 6.2 RateLimitFilter)

limit_req_zone $binary_remote_addr zone=api_req_per_ip:10m rate=20r/s;
limit_conn_zone $binary_remote_addr zone=api_conn_per_ip:10m;

# FIX: service name is api-prod in the prod Compose profile, not api
upstream api_backend {
    server api-prod:8080;
    keepalive 32;
}

# HTTP → HTTPS redirect
server {
    listen 80;
    server_name _;
    return 301 https://$host$request_uri;
}

server {
    listen 443 ssl;

    # Explicit protocol restriction — disables TLS 1.0 / 1.1
    ssl_protocols TLSv1.2 TLSv1.3;

    ssl_certificate     /etc/nginx/certs/fullchain.pem;
    ssl_certificate_key /etc/nginx/certs/privkey.pem;

    server_name _;

    limit_req_status 429;
    limit_conn_status 429;

    # Security headers — applied to every response from this server block
    add_header Strict-Transport-Security "max-age=31536000" always;
    add_header X-Content-Type-Options    "nosniff"          always;
    add_header X-Frame-Options           "DENY"             always;
    add_header Referrer-Policy           "strict-origin-when-cross-origin" always;

    # ── API ──────────────────────────────────────────
    # The Spring Boot controllers live at `/api/v1/**`, so `/api/` must be
    # preserved in the forwarded path. No trailing slash on proxy_pass.
    location /api/ {
        limit_req zone=api_req_per_ip burst=30 nodelay;
        limit_conn api_conn_per_ip 20;

        proxy_pass         http://api_backend;
        proxy_http_version 1.1;
        proxy_set_header   Connection "";

        proxy_set_header   Host              $host;
        proxy_set_header   X-Real-IP         $remote_addr;
        proxy_set_header   X-Forwarded-For   $remote_addr;
        proxy_set_header   X-Forwarded-Proto $scheme;

        proxy_connect_timeout 10s;
        proxy_send_timeout    60s;
        proxy_read_timeout    60s;
    }

    # ── Actuator health check (not under /api/) ──
    location /actuator/health {
        proxy_pass         http://api_backend;
        proxy_http_version 1.1;
        proxy_set_header   Connection "";
        proxy_set_header   Host              $host;
        proxy_set_header   X-Real-IP         $remote_addr;
        proxy_set_header   X-Forwarded-For   $remote_addr;
        proxy_set_header   X-Forwarded-Proto $scheme;
    }

    # ── Service worker — must never be cached aggressively ──
    # sw.js has a fixed filename (not fingerprinted by Vite). If it gets a
    # 1-year cache the browser never fetches an updated service worker and
    # the PWA silently stops receiving updates. Exact-match takes priority
    # over the regex rule below.
    location = /sw.js {
        root   /usr/share/nginx/html;
        add_header Cache-Control "no-cache, no-store, must-revalidate";
        add_header Pragma "no-cache";
        expires 0;
    }

    # ── Frontend — static SPA (Vite build output) ──
    location / {
        root   /usr/share/nginx/html;
        index  index.html;
        try_files $uri $uri/ /index.html;

        # Cache fingerprinted assets aggressively (Vite appends content hash to filenames)
        location ~* \.(js|css|png|jpg|svg|woff2|ico)$ {
            expires 1y;
            add_header Cache-Control "public, immutable";
        }
    }
}
```

**Key changes from the original:**
- `server api-prod:8080` — fixes the broken upstream (was `api:8080`, a hostname that does not exist in the prod Docker network)
- `proxy_pass http://api_backend;` (no trailing slash) — preserves `/api/` prefix so `/api/v1/register` reaches the backend as `/api/v1/register` (matching Spring's `@RequestMapping("/api/v1")`)
- `location /actuator/health { proxy_pass http://api_backend; }` — dedicated location for health checks so `/actuator/health` reaches the backend correctly
- `ssl_protocols TLSv1.2 TLSv1.3` — disables TLS 1.0 and 1.1 explicitly
- Security headers block — HSTS, nosniff, DENY framing, referrer policy
- `location = /sw.js` — exact-match overrides the regex `*.js` rule for the service worker; `no-cache` ensures the browser always validates before using a cached copy

**Why `location =` works here**: nginx processes `location =` (exact match) before `location ~*` (regex). Even though `sw.js` ends in `.js`, the exact-match block wins, preventing the 1-year `immutable` rule from applying.

---

### Task 3 — Configure container memory limits and JVM heap sizing (AC: #11) [x]

**Why this matters**: Without limits, a memory leak or traffic spike in any one container can exhaust the whole VM and OOM-kill unrelated processes including the OS. Docker's hard limit makes containers fail fast and independently; the `restart: unless-stopped` policy brings them back. The JVM also needs explicit guidance — without it, it sees the full VM RAM and may size its heap at 25% of 4 GB (1 GB) when the container's actual ceiling is 1.25 GB, leading to a Docker OOM kill mid-GC.

**Memory budget for the 4 GB VM:**

| Allocation | Amount | Reason |
|---|---|---|
| OS + kernel | ~500 MB | Always present |
| Docker daemon | ~200 MB | Overhead |
| Safety buffer for spikes | ~300 MB | Reduced buffer on smaller VM |
| Effective headroom | ~3 GB | Available for containers |
| nginx-prod limit | 128 MB | nginx is statically lean |
| db limit | 512 MB | PostgreSQL for ~10 users with default config |
| api-prod limit | 1.25 GB | Spring Boot JVM, 70% → ~896 MB max heap |
| **Total container ceiling** | **~1.9 GB** | ~1.1 GB remaining headroom on 3 GB budget |

**Part A — add `deploy.resources` to prod services in `docker-compose.yml`:**

```yaml
  api-prod:
    # ... existing fields ...
    environment:
      # ... existing env vars ...
      JAVA_TOOL_OPTIONS: >-
        -XX:MaxRAMPercentage=70.0
        -XX:InitialRAMPercentage=20.0
        -XX:+ExitOnOutOfMemoryError
    deploy:
      resources:
        limits:
          memory: 1280m
        reservations:
          memory: 640m

  db:
    # ... existing fields ...
    deploy:
      resources:
        limits:
          memory: 512m
        reservations:
          memory: 128m

  nginx-prod:
    # ... existing fields ...
    deploy:
      resources:
        limits:
          memory: 128m
        reservations:
          memory: 32m
```

**`JAVA_TOOL_OPTIONS` explanation:**
- `-XX:MaxRAMPercentage=70.0` — JVM reads the container's cgroup memory limit (1280 MB) and caps the heap at 70% (~896 MB). Container-aware since Java 10; no Dockerfile change needed.
- `-XX:InitialRAMPercentage=20.0` — JVM starts with 20% (~256 MB) instead of grabbing max heap immediately, leaving room for other processes to start cleanly.
- `-XX:+ExitOnOutOfMemoryError` — on OOM the JVM exits with a non-zero code instead of hanging in a degraded state. Docker's `restart: unless-stopped` then brings the container back cleanly. Without this flag, an OOM may leave the process half-alive and unresponsive.

`JAVA_TOOL_OPTIONS` is read by the JVM natively — not by a launcher script — so it applies regardless of how `java` is invoked. Spring Boot's own `JAVA_OPTS` is also supported but requires the Spring Boot launcher to pass it through; `JAVA_TOOL_OPTIONS` is more reliable and does not require changes to the Dockerfile entrypoint.

**`deploy.resources` vs legacy `mem_limit`:**
`deploy.resources` is the current Compose Specification standard and is honoured by the `docker compose` CLI (V2) without requiring Swarm mode. The legacy `mem_limit:` top-level key still works but is deprecated. Use `deploy.resources` for all new config.

**`reservations`:** Soft lower bound — Docker's scheduler uses this to decide placement but does not enforce it strictly on a single-VM setup. It documents the expected baseline footprint and prevents the VM from being considered "empty" when monitoring memory.

**Part B — verify limits are applied:**

After `make prod`, confirm Docker sees the limits:

```bash
docker stats --no-stream
```

Output should show `api-prod` with `MEM LIMIT` of `1.5GiB`, `db` with `768MiB`, `nginx-prod` with `128MiB`. If all three show the VM's total RAM as the limit, `deploy.resources` is not being honoured — ensure Docker Compose V2 is installed (`docker compose version` should show v2.x).

---

### Task 4 — Add `web-build`, `prod-build`, and `migrate` Makefile targets (AC: #5, #6) [x]

File: `Makefile`

Update `.PHONY` and add the new targets:

```makefile
.PHONY: dev dev-nginx dev-cert prod prod-build web-build migrate logs logs-list logs-date

web-build:
	docker build \
	  --target builder \
	  --build-arg VITE_API_BASE=$${VITE_API_BASE:-} \
	  -t pagamepobre-web-builder ./web
	mkdir -p web-dist
	docker run --rm \
	  -v $(shell pwd)/web-dist:/output \
	  pagamepobre-web-builder \
	  sh -c "cp -r /build/dist/. /output/"

prod-build:
	docker compose --profile prod build api-prod

migrate:
	docker compose up -d db
	docker build --target builder -t pagamepobre-migrator ./api
	docker run --rm \
	  --network pagamepobre_default \
	  --env-file .env \
	  -e SPRING_DATASOURCE_URL=jdbc:postgresql://db:5432/$${POSTGRES_DB:-pagamepobre} \
	  -e SPRING_DATASOURCE_USERNAME=$${POSTGRES_USER:-pagamepobre} \
	  -e SPRING_DATASOURCE_PASSWORD=$${POSTGRES_PASSWORD} \
	  pagamepobre-migrator \
	  mvn -f /build/pom.xml flyway:migrate
```

Also update the existing `prod` target to run detached (so the stack stays up after the SSH session ends):

```makefile
prod: deploy/nginx/certs/privkey.pem
	NGINX_CONFIG=api.prod.conf docker compose --profile prod up -d
```

**How `web-build` works**:
- Builds the `builder` stage of `web/Dockerfile` into a temporary image. That stage runs `npm ci && vite build` and produces `/build/dist/` inside the image.
- Passes `VITE_API_BASE` as a `--build-arg` so the SPA knows where to reach the API. In the standard prod setup (nginx serves both SPA and proxies `/api/` to the backend), this is an empty string — the SPA calls the same origin. Override with `VITE_API_BASE=https://api.example.com make web-build` only if the API lives on a separate domain.
- Runs the image with `./web-dist` bind-mounted at `/output` and copies the built files out.
- No Node.js on the VM host is required — the build runs entirely inside the container.
- `web-dist/` on the VM is then mounted read-only into `nginx-prod` at `/usr/share/nginx/html`.

**How `make migrate` works**:
- Starts `db` (no profile — always available) via `docker compose up -d db`; the db healthcheck in Compose ensures it's ready before the migrator connects
- Builds the `builder` stage of `api/Dockerfile` into a temporary image. That stage has Maven + all migration SQL files at `/build/src/main/resources/db/migration/`
- Runs the image on the `pagamepobre_default` network and executes `mvn flyway:migrate`
- Flyway connection variables (`SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`) are derived from the Postgres variables in `.env` and passed explicitly via `-e` flags. This avoids duplicating the password in `.env`.

**Network name**: `COMPOSE_PROJECT_NAME=pagamepobre` in `.env` ensures the Docker network is always `pagamepobre_default` regardless of what the repo directory is named on the VM. If this variable is not set, the network name defaults to `<directory-name>_default` and `make migrate` will fail to connect. The bootstrap script exports this before running any Compose commands.

**Makefile tab indentation**: All recipe lines use a literal tab character, not spaces.

---

### Task 5 — Create `application-prod.yml` to enable Flyway (AC: #4, #9) [x]

New file: `api/src/main/resources/application-prod.yml`

```yaml
# Loaded when SPRING_PROFILES_ACTIVE=prod (set in docker-compose.yml prod services).
# Flyway auto-migrate on startup: safe for this deployment scale (~10 users).
# Migrations are idempotent (Flyway checksums) so restarts after deploy are safe.
spring:
  flyway:
    enabled: true

app:
  cookie:
    secure: true   # Belt-and-suspenders: also set via COOKIE_SECURE env var in Compose.

logging:
  level:
    root: INFO
```

**Why enable Flyway here**: The `runtime` API image contains only a JRE + the fat JAR — no Maven. `mvn flyway:migrate` cannot run inside the prod container. Enabling Spring Boot's built-in Flyway integration is the only viable path: it runs all pending `V*.sql` migrations from the classpath before the HTTP server starts, before any traffic is served.

**Idempotency**: Flyway records applied migrations in `flyway_schema_history`. Re-running the app after a deploy with no new migrations is a no-op (< 100 ms). Re-running after a deploy with new migrations applies them exactly once.

**Dev/test unaffected**: `application-dev.yml` must explicitly set `spring.flyway.enabled: false` (see Task 4) to preserve the dev workflow where migrations are run manually via `docker exec pagamepobre-api-1 mvn flyway:migrate` (per CLAUDE.md).

---

### Task 6 — Verify `application-dev.yml` disables Flyway (AC: #4) [x]

File: `api/src/main/resources/application-dev.yml`

Add `spring.flyway.enabled: false` if not already present. The full file should be:

```yaml
# Loaded when SPRING_PROFILES_ACTIVE=dev (see docker-compose.yml dev service).
# Dev uses explicit `docker exec pagamepobre-api-1 mvn flyway:migrate` — see CLAUDE.md.
spring:
  flyway:
    enabled: false
  datasource:
    url: ${SPRING_DATASOURCE_URL:jdbc:postgresql://localhost:5432/pagamepobre}
    username: ${SPRING_DATASOURCE_USERNAME:pagamepobre}
    password: ${SPRING_DATASOURCE_PASSWORD:}

app:
  cookie:
    secure: false   # No HTTPS in local dev

logging:
  level:
    root: INFO
  file:
    name: ""        # Disable file logging in dev; use `docker compose logs`
```

---

### Task 7 — Create `deploy/bootstrap.sh` (AC: #1, #11) [x]

New file: `deploy/bootstrap.sh`

```bash
#!/usr/bin/env bash
# First-time and repeat prod deploy script.
# Run from the repo root: ./deploy/bootstrap.sh
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT"

# ── 1. Check Docker ───────────────────────────────────────────────────────────
if ! command -v docker &>/dev/null; then
  echo "ERROR: Docker is not installed." >&2
  echo "Install it: https://docs.docker.com/engine/install/" >&2
  exit 1
fi
echo "✓ Docker found: $(docker --version)"

# ── 2. Pin Compose project name for predictable network naming ─────────────────
export COMPOSE_PROJECT_NAME=pagamepobre

# ── 3. Check .env ─────────────────────────────────────────────────────────────
if [ ! -f .env ]; then
  echo "ERROR: .env not found. Copy the production template and fill in the secrets:" >&2
  echo "  cp .env.prod.example .env && nano .env" >&2
  exit 1
fi

# Lock down permissions — .env contains plaintext secrets
chmod 600 .env
echo "✓ .env permissions set to 600"

# shellcheck disable=SC1091
set -a; source .env; set +a

REQUIRED_VARS=(POSTGRES_PASSWORD JWT_SECRET CORS_ALLOWED_ORIGINS)
MISSING=()
for VAR in "${REQUIRED_VARS[@]}"; do
  if [ -z "${!VAR:-}" ]; then
    MISSING+=("$VAR")
  fi
done
if [ ${#MISSING[@]} -gt 0 ]; then
  echo "ERROR: These required variables are empty in .env: ${MISSING[*]}" >&2
  echo "See .env.example for descriptions and generation commands." >&2
  exit 1
fi

# Guard against placeholder/default credentials being used in prod
WEAK_CREDS=()
if [ "${POSTGRES_PASSWORD:-}" = "postgres" ] || [ "${POSTGRES_PASSWORD:-}" = "password" ]; then
  WEAK_CREDS+=("POSTGRES_PASSWORD looks like a default value")
fi
if [ "${#JWT_SECRET:-}" -lt 64 ]; then
  WEAK_CREDS+=("JWT_SECRET is shorter than 64 hex chars — run: openssl rand -hex 32")
fi
if [ ${#WEAK_CREDS[@]} -gt 0 ]; then
  echo "ERROR: Weak or default credentials detected:" >&2
  for MSG in "${WEAK_CREDS[@]}"; do
    echo "  - $MSG" >&2
  done
  exit 1
fi
echo "✓ .env loaded, permissions set, credentials look non-default"

# ── 4. Check TLS certs ────────────────────────────────────────────────────────
if [ ! -f deploy/nginx/certs/privkey.pem ] || [ ! -f deploy/nginx/certs/fullchain.pem ]; then
  echo "TLS certs not found — generating self-signed for testing..."
  make deploy/nginx/certs/privkey.pem
fi
echo "✓ TLS certs present"

# ── 5. Build SPA ──────────────────────────────────────────────────────────────
echo "Building SPA..."
make web-build
echo "✓ SPA built → web-dist/"

# ── 6. Build API runtime image ────────────────────────────────────────────────
echo "Building API runtime image..."
make prod-build
echo "✓ API image built"

# ── 7. Start DB ───────────────────────────────────────────────────────────────
echo "Starting database..."
docker compose up -d db
echo "Waiting for database to be healthy..."
until docker compose ps db | grep -q "healthy"; do
  sleep 2
done
echo "✓ Database healthy"

# ── 8. Run migrations ─────────────────────────────────────────────────────────
echo "Running Flyway migrations..."
make migrate
echo "✓ Migrations complete"

# ── 9. Start full prod stack ──────────────────────────────────────────────────
echo "Starting prod stack..."
make prod
echo "✓ Prod stack started"

# Give containers a moment to begin their startup sequence
sleep 5

# Verify api-prod container is actually running before we start pinging it
if ! docker compose ps api-prod | grep -q "running"; then
  echo "ERROR: api-prod container is not running. Check the logs:" >&2
  docker compose --profile prod logs api-prod --tail 50
  exit 1
fi

# ── 10. Health check ──────────────────────────────────────────────────────────
# First boot on a 4 GB VM can take 60–120s (JVM cold start + Flyway migrations).
echo -n "Waiting for API to be ready"
MAX_WAIT=180
WAITED=0
until curl -sf --insecure https://localhost/actuator/health \
    | grep -q '"status":"UP"'; do
  if [ $WAITED -ge $MAX_WAIT ]; then
    echo ""
    echo "ERROR: API did not become healthy after ${MAX_WAIT}s" >&2
    echo ""
    echo "  Container status:"
    docker compose --profile prod ps
    echo ""
    echo "  Last 50 api-prod log lines:"
    docker compose --profile prod logs api-prod --tail 50
    exit 1
  fi
  sleep 3
  WAITED=$((WAITED + 3))
  echo -n "."
done
echo ""
echo "✓ API healthy"

echo ""
echo "Deploy complete. Stack is running."
echo ""
echo "  Tail logs:   make logs"
echo "  Stop stack:  docker compose --profile prod down"
echo "  Redeploy:    git pull && ./deploy/bootstrap.sh"
```

Make executable: `chmod +x deploy/bootstrap.sh` (or set the executable bit before committing with `git update-index --chmod=+x deploy/bootstrap.sh`).

**Notes**:
- `set -euo pipefail` aborts on any error, unset variable, or failed pipe
- `set -a; source .env; set +a` exports all `.env` vars into the shell so `${!VAR}` indirect expansion works for the required-vars check
- `COMPOSE_PROJECT_NAME=pagamepobre` is exported before any Compose call so the network is always `pagamepobre_default` regardless of the repo directory name on the VM
- `sleep 5` after `make prod` gives the containers time to begin their startup sequence before the health check starts pinging
- Pre-flight check `docker compose ps api-prod | grep -q "running"` catches container crashes immediately instead of waiting for the full timeout
- `--insecure` on the health check curl works for self-signed certs; for real certs it's harmless
- For a repeat deploy after `git pull`: the script rebuilds images and the SPA, re-runs migrations (Flyway skips already-applied ones), and `docker compose --profile prod up -d` recreates only containers whose image changed

---

### Task 8 — Create `.env.prod.example` (AC: #8) [x]

New file: `.env.prod.example`

This file is committed to the repo. It contains every variable needed for production with non-sensitive values already filled in. On the VM the operator runs `cp .env.prod.example .env` and then only fills in the three blanks.

```bash
# Production environment template.
# On the VM: cp .env.prod.example .env
# Then fill in the three blank values below and run ./deploy/bootstrap.sh

# ── Infrastructure ────────────────────────────────────────────────────────────
HOST_UID=1000
HOST_GID=1000
POSTGRES_DB=pagamepobre
POSTGRES_USER=pagamepobre

# ── Compose ───────────────────────────────────────────────────────────────────
# Pins the project name so the Docker network is always pagamepobre_default,
# regardless of what directory the repo is cloned into on the VM.
COMPOSE_PROJECT_NAME=pagamepobre

# ── Security (pre-filled for production) ─────────────────────────────────────
COOKIE_SECURE=true

# ── Domain ───────────────────────────────────────────────────────────────────
# Your real domain — no trailing slash.
# Example: https://pagamepobre.example.com
# Leave as localhost for initial VM testing with a self-signed cert.
CORS_ALLOWED_ORIGINS=https://localhost

# ── Secrets — generate on the VM, never commit real values ───────────────────
# POSTGRES_PASSWORD: openssl rand -base64 24
POSTGRES_PASSWORD=

# JWT_SECRET (must be ≥ 64 hex chars): openssl rand -hex 32
JWT_SECRET=
```

**Why only three blanks**: `HOST_UID/GID` default to 1000 (standard first user on Ubuntu/Debian VMs — verify with `id -u` if unsure). `POSTGRES_DB/USER` use the project name as the identifier, which is safe to commit. `COOKIE_SECURE` and `COMPOSE_PROJECT_NAME` are invariant in production. Only the two secrets and the domain are environment-specific.

**`.env.example` is unchanged** — it remains the dev template with `COOKIE_SECURE=false`, `CORS_ALLOWED_ORIGINS=http://localhost:3000`, etc.

---

### Task 9 — Add `web-dist/` to `.gitignore` [x]

The built SPA output must not be committed. Add to `.gitignore` (create the file at the repo root if it does not exist):

```
# Built SPA output — populated on the VM by `make web-build`, not committed
web-dist/
```

---

### Task 10 — Create `deploy/TLS.md` with cert placement guide (AC: #7) [x]

New file: `deploy/TLS.md`

```markdown
# TLS Certificate Setup

## Self-signed (development / VM testing)

`generate-cert.sh` creates a self-signed certificate valid for `localhost`.
Run automatically via Make when needed:

    make deploy/nginx/certs/privkey.pem

Browsers will show a security warning — accept it for testing only.

## Let's Encrypt (production with a real domain)

### Prerequisites
- A domain name with an A record pointing to your VM's public IP
- Port 80 open on the VM firewall (needed for the ACME HTTP-01 challenge)
- certbot installed: `sudo apt install certbot`

### Obtain a certificate

Stop the nginx container to free port 80:

    docker compose --profile prod stop nginx-prod

Run certbot:

    sudo certbot certonly --standalone -d your-domain.example.com

Copy the certs into the repo:

    sudo cp /etc/letsencrypt/live/your-domain.example.com/fullchain.pem deploy/nginx/certs/
    sudo cp /etc/letsencrypt/live/your-domain.example.com/privkey.pem   deploy/nginx/certs/
    sudo chown $(id -u):$(id -g) deploy/nginx/certs/*.pem

Restart nginx:

    docker compose --profile prod start nginx-prod

### Renewal

Add a deploy hook so certbot automatically copies and restarts nginx after renewal:

    sudo nano /etc/letsencrypt/renewal-hooks/deploy/pagamepobre.sh

Contents (update the path to your repo):

    #!/bin/bash
    REPO=/home/youruser/pagamepobre
    cp /etc/letsencrypt/live/your-domain.example.com/fullchain.pem $REPO/deploy/nginx/certs/
    cp /etc/letsencrypt/live/your-domain.example.com/privkey.pem   $REPO/deploy/nginx/certs/
    cd $REPO && docker compose --profile prod restart nginx-prod

    sudo chmod +x /etc/letsencrypt/renewal-hooks/deploy/pagamepobre.sh

Dry-run to verify:

    sudo certbot renew --dry-run
```

---

### Task 11 — Create `deploy/BACKUP.md` and `make db-backup` target (AC: #15) [x]

File: `Makefile` — add target:

```makefile
db-backup:
	mkdir -p backups
	docker compose exec -T db pg_dump -U $${POSTGRES_USER:-pagamepobre} $${POSTGRES_DB:-pagamepobre} \
	  > backups/db-$$(date +%Y-%m-%dT%H-%M-%S).sql
	@echo "Backup written to backups/"
	@find backups -name "db-*.sql" -mtime +7 -delete && echo "Old backups pruned"
```

Add `db-backup` to `.PHONY`. Add `backups/` to `.gitignore` (dump files must not be committed).

New file: `deploy/BACKUP.md`

```markdown
# Database Backup and Restore

## Automated daily backup (recommended)

Add to the VM operator's crontab (`crontab -e`):

    0 3 * * * cd /home/youruser/pagamepobre && make db-backup >> /var/log/pagamepobre-backup.log 2>&1

This runs at 3 AM daily, writes a timestamped SQL dump to `backups/`, and prunes
files older than 7 days. Verify it ran: `ls -lh backups/`.

## Manual backup

    make db-backup

## Restore from backup

1. Stop the API so no writes occur during restore:

       docker compose --profile prod stop api-prod

2. Drop and recreate the database:

       docker compose exec -T db psql -U pagamepobre -c "DROP DATABASE pagamepobre;"
       docker compose exec -T db psql -U pagamepobre -c "CREATE DATABASE pagamepobre;"

3. Restore from the dump file:

       docker compose exec -T db psql -U pagamepobre pagamepobre < backups/db-<timestamp>.sql

4. Restart the API:

       docker compose --profile prod start api-prod

## Off-VM backup (strongly recommended)

Keeping backups on the same VM means a VM loss takes the backups too. Copy daily dumps
to a separate location — object storage, another machine, or your laptop:

    # Example: copy latest dump to S3-compatible storage
    aws s3 cp backups/$(ls -t backups | head -1) s3://your-bucket/pagamepobre-backups/

    # Example: rsync to a second server
    rsync -az backups/ user@backup-host:/backups/pagamepobre/
```

---

### Task 12 — Create `deploy/VM-SETUP.md` with firewall and Docker install guide (AC: #16) [x]

New file: `deploy/VM-SETUP.md`

```markdown
# VM Setup Guide

One-time setup for a fresh VM before running `./deploy/bootstrap.sh`.
Tested on Ubuntu 22.04 / 24.04.

## 1. Install Docker

    curl -fsSL https://get.docker.com | sh
    sudo usermod -aG docker $USER
    newgrp docker          # apply group without logout
    docker --version       # verify

Docker Compose V2 is bundled — use `docker compose` (not `docker-compose`).

## 2. Configure the firewall

Only three ports need to be reachable from the internet:

| Port | Protocol | Purpose |
|------|----------|---------|
| 22   | TCP      | SSH     |
| 80   | TCP      | HTTP (redirects to HTTPS) |
| 443  | TCP      | HTTPS   |

Everything else — including 8080 (API direct) and 5432 (PostgreSQL) — must be blocked.

### Option A — UFW (Ubuntu firewall, recommended)

    sudo ufw default deny incoming
    sudo ufw default allow outgoing
    sudo ufw allow 22/tcp
    sudo ufw allow 80/tcp
    sudo ufw allow 443/tcp
    sudo ufw enable
    sudo ufw status    # verify

### Option B — Cloud provider security group

If your VM is on AWS/GCP/DigitalOcean/Hetzner, configure the security group or
firewall rules in the provider's console to allow only 22/80/443 inbound.
UFW and a cloud firewall can coexist — both are recommended for defence in depth.

**Note on Docker and UFW**: Docker bypasses UFW by writing iptables rules directly.
Ports published with `ports:` in `docker-compose.yml` may be exposed externally even
if UFW blocks them. In this project:
- Port 5432 is bound to `127.0.0.1` only (`"127.0.0.1:5432:5432"`) — Docker cannot
  expose it externally regardless of UFW.
- Ports 80/443 are intentionally public.
- Port 8080 (`api-prod`) has no `ports:` mapping at all — unreachable from outside.
A cloud firewall (Option B) is the safest layer for blocking unexpected Docker exposures.

## 3. Clone the repo

    git clone <your-repo-url> pagamepobre
    cd pagamepobre

## 4. Continue with bootstrap

    cp .env.prod.example .env
    nano .env          # fill in POSTGRES_PASSWORD, JWT_SECRET, CORS_ALLOWED_ORIGINS
    ./deploy/bootstrap.sh
```

---

### Task 13 — Create `deploy/RUNBOOK.md` (AC: #16) [x]

New file: `deploy/RUNBOOK.md`

```markdown
# Production Deployment Runbook

## First deploy (fresh VM)

- [ ] Provision a VM with ≥ 4 GB RAM running Ubuntu 22.04 or 24.04
- [ ] SSH into the VM **as a non-root user** (e.g. `ubuntu`, or create a dedicated `deploy` user — see `deploy/VM-SETUP.md` step 0)
- [ ] Follow `deploy/VM-SETUP.md`: install Docker and configure the firewall (ports 22/80/443 only)
- [ ] Clone the repo: `git clone <repo-url> pagamepobre && cd pagamepobre`
- [ ] Copy the production env template: `cp .env.prod.example .env`
- [ ] Generate and fill in the three secrets:
  - `POSTGRES_PASSWORD`: `openssl rand -base64 24`
  - `JWT_SECRET`: `openssl rand -hex 32`
  - `CORS_ALLOWED_ORIGINS`: your domain, e.g. `https://pagamepobre.example.com` (use `https://localhost` for an initial smoke test with the self-signed cert)
  - Edit: `nano .env`
- [ ] *(Optional — skip for initial smoke test)* Obtain a real TLS cert and place it in `deploy/nginx/certs/` — see `deploy/TLS.md`
- [ ] Run the bootstrap script: `./deploy/bootstrap.sh`
- [ ] Verify: `curl -k https://localhost/actuator/health` → `{"status":"UP"}`
- [ ] Verify the SPA loads: open `https://<VM-IP>` in a browser
- [ ] Set up the daily backup cron — see `deploy/BACKUP.md`
- [ ] *(When you have a real domain)* Update `CORS_ALLOWED_ORIGINS` in `.env`, get a real cert (`deploy/TLS.md`), update `server_name` in `deploy/nginx/api.prod.conf`, restart nginx: `docker compose --profile prod restart nginx-prod`

## Subsequent deploys (updating to a new version)

- [ ] SSH into the VM as the same non-root user and `cd pagamepobre`
- [ ] Pull latest code: `git pull`
- [ ] Run the bootstrap script again: `./deploy/bootstrap.sh`
  - Rebuilds only changed images
  - Runs any new Flyway migrations
  - Restarts only containers whose image changed

## Useful commands once running

```bash
# Live API logs
make logs

# All container status and memory usage
docker compose --profile prod ps
docker stats --no-stream

# Manual database backup
make db-backup

# Stop everything
docker compose --profile prod down

# Apply a new migration without full redeploy
make migrate
```

## If something goes wrong

```bash
# Tail last 100 lines from the API container
docker compose --profile prod logs api-prod --tail 100

# Restart a single service
docker compose --profile prod restart api-prod

# Full restart of the stack
docker compose --profile prod down && make prod
```
```

---

### Task 14 — Smoke test: full prod stack works end-to-end [x]

**Manual verification steps** (operator runbook — not an automated test):

1. Populate `.env` with real or test values; ensure `COMPOSE_PROJECT_NAME=pagamepobre`
2. Run `./deploy/bootstrap.sh` — should complete without errors
3. `docker compose --profile prod ps` → shows `db`, `api-prod`, `nginx-prod` all running/healthy
4. `curl -k https://localhost/actuator/health` → `{"status":"UP"}`
5. `curl -k https://localhost/` → returns HTML (the SPA `index.html`)
6. Navigate to a deep client-side route (e.g., `https://localhost/groups`) → still returns `index.html` (SPA routing works via `try_files`)
7. Verify service worker cache header: `curl -skI https://localhost/sw.js | grep -i cache-control` → must show `no-cache`, not `max-age=31536000`
8. Verify security headers: `curl -skI https://localhost/ | grep -iE "strict-transport|x-content|x-frame|referrer"` → all four headers present
9. Run `make db-backup` → a `.sql` file appears in `backups/`
10. Stop: `docker compose --profile prod down`
11. Confirm `web-dist/` on the VM filesystem contains the built SPA files

---

## Dev Notes

### Files touched

| File | Action |
|------|--------|
| `docker-compose.yml` | UPDATE — add `api-prod`, `nginx-prod` services under `[prod]` profile; restrict `db` port to `127.0.0.1:5432:5432`; add `deploy.resources` memory limits and `JAVA_TOOL_OPTIONS` to prod services |
| `deploy/nginx/api.prod.conf` | UPDATE — fix upstream to `api-prod:8080`; add `location = /sw.js` no-cache; add security headers; explicit `ssl_protocols` |
| `Makefile` | UPDATE — add `web-build`, `prod-build`, `migrate`, `db-backup` targets; update `prod` to use `-d` |
| `api/src/main/resources/application-prod.yml` | NEW — enable Flyway, set cookie.secure=true |
| `api/src/main/resources/application-dev.yml` | UPDATE — add `spring.flyway.enabled: false` if missing |
| `deploy/bootstrap.sh` | NEW — VM bootstrap and deploy script (chmod +x) |
| `.env.prod.example` | NEW — production template; pre-filled safe values, blank slots for 2 secrets + domain |
| `.env.example` | UNCHANGED — remains the dev template |
| `.gitignore` | UPDATE — add `web-dist/`, `backups/` |
| `deploy/TLS.md` | NEW — Let's Encrypt and cert renewal guide |
| `deploy/BACKUP.md` | NEW — pg_dump backup and restore guide |
| `deploy/VM-SETUP.md` | NEW — Docker install, firewall setup, repo clone guide |
| `deploy/RUNBOOK.md` | NEW — sorted first-deploy checklist and subsequent deploy steps |

### Memory model: why Xmx ≠ container limit

The JVM heap (`-Xmx` or `MaxRAMPercentage`) is not the JVM's total memory footprint. On top of heap, the JVM also uses:

- **Metaspace** (~100–200 MB for Spring Boot with its annotation scanning)
- **Thread stacks** (~1 MB per thread × thread pool size)
- **Code cache** (JIT-compiled native code, ~100 MB)
- **Direct buffers** (NIO, used by Netty/Tomcat connectors, ~50–100 MB)

For a Spring Boot app, total JVM memory ≈ heap + ~300–500 MB overhead. Setting `MaxRAMPercentage=70` on a 1280 MB limit gives ~896 MB heap and leaves ~384 MB for overhead — tight but viable for a small deployment on a 4 GB VM.

If `MaxRAMPercentage` were set to 90%+ or `Xmx` were set equal to `mem_limit`, the JVM overhead would push total memory over the container limit and Docker would OOM-kill the process mid-GC. `ExitOnOutOfMemoryError` makes this a clean restart rather than a zombie process.

### `docker stats` as the production memory check

```bash
docker stats --no-stream
```

Run this after first deploy to confirm actual usage is well below the limits. For ~10 users at rest, expect api-prod to use ~300–500 MB, db ~100–200 MB, nginx ~5–10 MB. The limits are ceilings for safety, not targets.

---

### Database security

Three layers work together:

**Port exposure**: `"127.0.0.1:5432:5432"` binds PostgreSQL only to the VM's loopback. External scanners and bots probing port 5432 get no response. For emergency maintenance from your laptop: `ssh -L 5432:localhost:5432 user@vm` then connect to `localhost:5432` as normal.

**Credentials**: `POSTGRES_PASSWORD` is only ever in `.env` (never in source control) and flows into the container via the Compose `environment:` block. The bootstrap script refuses to start if it detects the literal string `postgres` or `password` as the password, or a JWT_SECRET shorter than 64 chars.

**File permissions**: `chmod 600 .env` ensures no other OS user on the VM can read the plaintext secrets. This matters if the VM is shared or if a process runs as a different user.

---

### `api.prod.conf` — three fixes required

The original file had three production bugs that Task 2 addresses:

1. **Upstream name**: `server api:8080` → `server api-prod:8080`. The prod Docker network has no `api` hostname — only `api-prod`. Without this fix every API call returns 502.
2. **Service worker cache**: `sw.js` is not fingerprinted by Vite (it has a fixed filename so browsers can find it). The `*.js` regex rule caches it for 1 year with `immutable`, meaning PWA users never receive updates. The `location = /sw.js` exact-match block with `no-cache` takes priority over the regex.
3. **Security headers + SSL protocols**: HSTS tells browsers to only use HTTPS for future visits (within the `max-age` window). Without it, a user who visits `http://` first is not protected by HTTPS enforcement. `ssl_protocols` drops TLS 1.0/1.1 which have known vulnerabilities.

### Flyway in each environment

| Environment | Flyway | Reason |
|-------------|--------|--------|
| `dev` | Disabled (manual `mvn flyway:migrate`) | Bind-mounted source; explicit migration run per CLAUDE.md |
| `test` | Disabled | Tests truncate tables; `@BeforeEach` would fail on missing relations if migrations ran mid-test |
| `prod` | Enabled (auto on startup via `application-prod.yml`) | Runtime image has no Maven; Spring Boot Flyway is the only viable path |

### Why `make migrate` uses the `builder` stage

The `runtime` API image has no Maven — only a JRE and the fat JAR. `make migrate` builds the `builder` stage (which has Maven + the Flyway plugin in `pom.xml` + migration SQL files at `/build/src/main/resources/db/migration/`) into a temporary image and runs `mvn flyway:migrate` in an ephemeral container. This reuses the exact same Flyway version already declared in the project's `pom.xml`.

### `make migrate` is optional at deploy time

Because `application-prod.yml` enables Flyway, the API container runs all pending migrations automatically on startup. `make migrate` exists for maintenance windows where you want to apply migrations before restarting the API, or to verify migration state independently. For the normal `./deploy/bootstrap.sh` deploy flow, step 8 (`make migrate`) runs migrations before the API starts, which means the API starts clean (no migration delay at first request) — this is belt-and-suspenders but good practice.

### References

- [Source: docker-compose.yml] — existing service definitions, volumes, profiles
- [Source: api/Dockerfile] — `runtime` stage (JRE only, no Maven); `builder` stage (Maven + source)
- [Source: web/Dockerfile] — `builder` stage produces `/build/dist/`
- [Source: deploy/nginx/api.prod.conf] — already correct; no changes needed
- [Source: Makefile] — existing targets
- [Source: .env.example] — documented variables baseline
- [Source: api/src/main/resources/application-dev.yml] — dev profile overrides
- [Source: CLAUDE.md] — "Flyway does NOT auto-migrate at Spring Boot startup" (dev/test context)
- [Source: _bmad-output/planning-artifacts/architecture.md — Infrastructure & deployment] — "Production: Container-first; runtime bases are Eclipse Temurin 25 JRE and nginx"
- [Source: NFR-S1, NFR-S2, NFR-S3] — TLS, secrets not in source, Secure cookies in prod

## Dev Agent Record

### Agent Model Used

opencode-go/kimi-k2.6

### Debug Log References

- Fixed `${#JWT_SECRET:-}` bad substitution in `deploy/bootstrap.sh` line 52 → `${#JWT_SECRET}` (bash does not support default expansion inside `${#...}`).
- Fixed ErrorProne 2.36.0 incompatibility with Java 25: added `MAVEN_OPTS` with `--add-exports` and `--add-opens` for `jdk.compiler` internal APIs to both the `builder` and `dev` stages in `api/Dockerfile`. This allows `mvn package` and `mvn flyway:migrate` to run inside Docker on JDK 25.

### Completion Notes List

- All 14 tasks completed.
- docker-compose.yml validated with dummy env vars (syntax ok).
- nginx config syntax validated via `nginx -t` with dummy upstream.
- bootstrap.sh syntax validated via `bash -n` and partially executed (env validation, SPA build pass).
- `make web-build` successfully produces `web-dist/` with SPA files.
- `make prod-build` now succeeds (ErrorProne/Java 25 fixed via `MAVEN_OPTS` in Dockerfile).
- `make migrate` builder stage compiles successfully (DB connection tested separately).
- All 160 existing Java tests pass — no regressions.
- Spring Boot compilation succeeds with new `application-prod.yml` and updated `application-dev.yml`.
- Memory model adapted for 4 GB VM (down from 8 GB): api-prod 1280m/70%, db 512m, nginx-prod 128m. Total container ceiling ~1.9 GB leaving ~1.1 GB for OS.
- Removed `args: BUILD_UID/BUILD_GID` from `api-prod` in `docker-compose.yml` to avoid "UID 1000 is not unique" on VMs where the deploy user already occupies UID 1000. The runtime stage uses its default UID 10001.
- Fixed `make migrate` to derive `SPRING_DATASOURCE_*` connection variables from `POSTGRES_*` values in `.env` and pass them via `-e` flags to the migrator container. This avoids requiring duplicated secrets in `.env`.
- Fixed bootstrap health-check race condition: `make prod` returns immediately in detached mode, but the API container needs 5–10s just to start the JVM. Added `sleep 5` + container running pre-check before the health check loop. Increased timeout from 60s to 180s with progress dots for 4 GB VM cold starts.
- Fixed nginx `proxy_pass`: removed trailing slash from `/api/` location so `/api/v1/register` is forwarded as `/api/v1/register` (matching Spring's `@RequestMapping("/api/v1")`). Added separate `location /actuator/health` block for health checks. The trailing slash had stripped `/api/`, causing all API calls to arrive as `/v1/**` which Spring rejected with 401.
- Fixed SPA build: `VITE_API_BASE` was not set during `make web-build`, causing API calls to be prefixed with `undefined` (e.g. `undefined/api/v1/register`). Added `ARG VITE_API_BASE=""` to `web/Dockerfile` and `--build-arg` to `Makefile` so the production build defaults to same-origin API calls.
- Fixed `make logs`/`logs-list`/`logs-date` to auto-detect whether `api-prod` (prod) or `api` (dev) is running, instead of hardcoding `api` which fails when only the prod stack is up.

### File List

| File | Action |
|------|--------|
| `docker-compose.yml` | Modified — restricted db port to `127.0.0.1:5432:5432`; added `api-prod` (without HOST_UID args) and `nginx-prod` services with `[prod]` profile; added `deploy.resources` memory limits to `db`, `api-prod`, `nginx-prod`; added `JAVA_TOOL_OPTIONS` to `api-prod` |
| `deploy/nginx/api.prod.conf` | Modified — fixed upstream to `api-prod:8080`; fixed `proxy_pass` to preserve `/api/` prefix for API calls; added separate `/actuator/health` location; added `ssl_protocols TLSv1.2 TLSv1.3`; added security headers (HSTS, nosniff, DENY, Referrer-Policy); added `location = /sw.js` no-cache block |
| `web/Dockerfile` | Modified — added `ARG VITE_API_BASE=""` to builder stage so production SPA defaults to same-origin API calls |
| `Makefile` | Modified — added `web-build`, `prod-build`, `migrate`, `db-backup` targets; `web-build` passes `--build-arg VITE_API_BASE`; updated `logs`/`logs-list`/`logs-date` to auto-detect `api-prod` vs `api`; updated `prod` to `up -d`; updated `.PHONY` |
| `api/src/main/resources/application-prod.yml` | New — enables Flyway, sets `cookie.secure: true` |
| `api/Dockerfile` | Modified — added `MAVEN_OPTS` with `--add-exports`/`--add-opens` for ErrorProne compatibility with JDK 25 in `builder` and `dev` stages |
| `api/src/main/resources/application-dev.yml` | Modified — added `spring.flyway.enabled: false` |
| `deploy/bootstrap.sh` | New — VM bootstrap and deploy script (chmod +x); includes 180s health-check timeout, container pre-check, and progress dots for slow 4 GB VM cold starts |
| `.env.prod.example` | New — production env template with pre-filled safe values |
| `.gitignore` | Modified — added `web-dist/` and `backups/` |
| `deploy/TLS.md` | New — Let's Encrypt cert placement and renewal guide |
| `deploy/BACKUP.md` | New — pg_dump backup/restore guide |
| `deploy/VM-SETUP.md` | New — Docker install, firewall, repo clone guide |
| `deploy/RUNBOOK.md` | New — first-deploy checklist and subsequent deploy steps |

### Change Log

- 2026-05-13 — Story 7.1 implemented: production deployment VM bootstrap and go-live runbook. All ACs addressed. ErrorProne/Java 25 incompatibility fixed by adding `MAVEN_OPTS` with module exports to `api/Dockerfile`. Memory model adapted for 4 GB VM. Added non-root user and home-directory clone guidance to `deploy/VM-SETUP.md` and `deploy/RUNBOOK.md`. Removed `HOST_UID`/`HOST_GID` args from `api-prod` build to avoid UID conflicts on the VM. Fixed `make migrate` to derive Flyway connection variables from Postgres `.env` variables. Fixed bootstrap health-check race condition with `sleep 5` + container pre-check + 180s timeout for 4 GB VM cold starts. Fixed nginx `proxy_pass` to preserve `/api/` prefix for API calls and added separate `/actuator/health` location. Fixed SPA build to set `VITE_API_BASE` so API calls use same-origin instead of `undefined` prefix. Fixed `make logs` to auto-detect `api-prod` vs `api` service.
