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
if [ "${#JWT_SECRET}" -lt 64 ]; then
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
until curl -sf --insecure https://localhost/api/actuator/health \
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
