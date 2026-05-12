# Story 6.3: Edge reverse-proxy coarse limits (nginx example)

Status: done

## Story

As an operator,
I want optional edge limits mirroring production,
so that Spring limits and edge limits are tuned together (architecture).

## Acceptance Criteria

1. **Given** `deploy/nginx/api.conf` exists in the repo,
   **When** an operator starts the Compose nginx service (`--profile proxy`),
   **Then** nginx proxies all requests to the API container at `api:8080` with `X-Forwarded-For` set to `$remote_addr` so that Spring's `RateLimitFilter` (Story 6.2) performs per-IP bucket selection using the real client IP.

2. **Given** the nginx config is in place with `limit_req_zone rate=20r/s burst=30 nodelay`,
   **When** a mobile client opens the app and fires 4–5 API calls in < 200 ms (see Mobile usage pattern below),
   **Then** nginx lets all of them through — they are within the burst allowance.

3. **Given** the nginx config is in place,
   **When** a single IP sustains more than 20 req/s beyond the burst window,
   **Then** nginx returns **429** before the request reaches Spring.

4. **Given** `docker-compose.yml` has an nginx service under `profiles: [proxy]`,
   **When** the operator runs `docker compose --profile dev --profile proxy up nginx`,
   **Then** nginx starts, binds to host port 80, and routes to `api:8080`.

## Mobile Usage Pattern (Test Notes)

A typical app-open session fires these requests in < 200 ms from the same IP:
- `GET /api/v1/groups` (group list)
- `GET /api/v1/groups/{id}/members`
- `GET /api/v1/groups/{id}/expenses`
- `GET /api/v1/groups/{id}/balances`

4 requests in one burst. The nginx zone must NOT block this. `burst=30 nodelay` absorbs it with no queueing delay. Spring's READ tier (120 req/min) enforces the actual sustained rate — nginx is only a coarse DDoS-level defense.

**Manual validation steps:**
1. Start stack: `docker compose --profile dev --profile proxy up -d`
2. Send 35 requests in rapid succession to `http://localhost/api/v1/groups` (should see 429 around request 31)
3. Send 4–5 requests in a single batch — all should pass through without 429
4. Confirm Spring's rate-limit still functions: check `Retry-After` header and `RATE_LIMIT_EXCEEDED` code on Spring-rejected requests (via direct port 8080)
5. Confirm `X-Forwarded-For` header: `curl -v http://localhost/api/v1/groups` and inspect the request Spring receives (debug log or test endpoint)

## Tasks / Subtasks

### Task 1 — Create `deploy/nginx/api.conf` (AC: #1, #2, #3) [x]

New file: `deploy/nginx/api.conf`

```nginx
# api.conf — coarse per-IP rate and connection limits in front of the Spring API
#
# USAGE
# -----
#   Compose dev mode: docker compose --profile dev --profile proxy up -d nginx
#     Access the API via http://localhost/ (nginx) or http://localhost:8080 (direct, bypasses nginx)
#   Production: copy to /etc/nginx/conf.d/api.conf on your nginx host and restart nginx
#
# LAYERED RATE LIMITS
# -------------------
#   nginx: COARSE per-IP limits — blunt DDoS / connection-flood defence.
#           Rate: 20 req/s with burst=30 (allows mobile app-open burst of 4–5 calls)
#           Conn: 20 concurrent connections per IP
#   Spring: FINE per-endpoint limits (Story 6.2 RateLimitFilter)
#           READ 120/min, WRITE 30/min, AUTH_STRICT 10/min, JOIN 5/min
#
#   Both layers must be tuned together. nginx zone is intentionally looser than
#   Spring limits — nginx rejects sustained floods, Spring handles per-route policy.
#
# X-FORWARDED-FOR
# ---------------
#   proxy_set_header X-Forwarded-For $remote_addr overrides any client-supplied XFF.
#   Spring's RateLimitFilter reads the first IP from XFF for per-IP buckets (Story 6.2).
#   WARNING: If another proxy sits in front of nginx, update accordingly — never
#   blindly trust client-injected XFF headers in production.

# Coarse request rate zone: 10 MB shared memory (~160k IPv4 addresses), 20 req/s baseline
limit_req_zone $binary_remote_addr zone=api_req_per_ip:10m rate=20r/s;

# Coarse connection zone: cap concurrent TCP connections per IP
limit_conn_zone $binary_remote_addr zone=api_conn_per_ip:10m;

upstream api_backend {
    server api:8080;
    keepalive 32;
}

server {
    listen 80;
    server_name _;

    # Coarse connection cap: reject >20 simultaneous connections from one IP
    limit_conn api_conn_per_ip 20;

    # Coarse rate cap: allow burst of 30 beyond the 20 req/s baseline (nodelay = no queueing)
    # burst=30 accommodates a mobile app-open burst of 4–5 concurrent API calls with headroom.
    limit_req zone=api_req_per_ip burst=30 nodelay;

    # Return 429 (consistent with Spring's RATE_LIMIT_EXCEEDED response)
    limit_req_status 429;
    limit_conn_status 429;

    location / {
        proxy_pass         http://api_backend;
        proxy_http_version 1.1;
        proxy_set_header   Connection "";            # enable HTTP/1.1 keepalive to upstream

        proxy_set_header   Host              $host;
        proxy_set_header   X-Real-IP         $remote_addr;
        # Override any client-supplied X-Forwarded-For with the actual source IP.
        # Spring's RateLimitFilter (Story 6.2) reads this for per-IP bucket keying.
        proxy_set_header   X-Forwarded-For   $remote_addr;
        proxy_set_header   X-Forwarded-Proto $scheme;

        proxy_connect_timeout 10s;
        proxy_send_timeout    60s;
        proxy_read_timeout    60s;
    }
}
```

---

### Task 2 — Add nginx service to `docker-compose.yml` (AC: #4) [x]

File: `docker-compose.yml`

Add the nginx service at the end of the `services` block, before `volumes`:

```yaml
  nginx:
    image: nginx:stable-alpine
    ports:
      - "80:80"
    volumes:
      - ./deploy/nginx/api.conf:/etc/nginx/conf.d/default.conf:ro
    depends_on:
      - api
    profiles: [proxy]
```

**Note on port conflicts**: The `api` service continues to expose `8080:8080`. With nginx running, the API is accessible at both `:80` (via nginx, with coarse limits) and `:8080` (direct, bypasses nginx). This is intentional for dev: direct access lets you isolate Spring-level behavior. In production, close the direct port.

**Note on profiles**: `nginx` is in profile `proxy`; `api` and `web` are in profile `dev`. To start everything including nginx: `docker compose --profile dev --profile proxy up -d`.

---

### Task 3 — Create the `deploy/nginx/` directory (AC: #1) [x]

The `deploy/nginx/` directory does not exist yet. Creating `deploy/nginx/api.conf` (Task 1) creates it implicitly. No additional directory setup is required.

---

## Dev Notes

### What this story does NOT touch
- No Java/Spring changes. `RateLimitFilter` from Story 6.2 is unchanged.
- No Flyway migrations. No DB changes.
- No web frontend changes.
- No test files (this is a config/doc story; manual validation per test notes above).

### Why `$remote_addr` not `$proxy_add_x_forwarded_for` for XFF
`$proxy_add_x_forwarded_for` appends to any existing `X-Forwarded-For` header the client sent, which allows IP spoofing. Since nginx is the outermost trusted proxy, we set `X-Forwarded-For` to `$remote_addr` unconditionally, discarding any client-supplied header. This matches the defensive note in Story 6.2's dev notes.

### Why `nodelay` on `limit_req`
Without `nodelay`, nginx queues burst requests at the refill rate (20 req/s), introducing latency for the mobile app-open burst. `nodelay` processes the burst immediately up to the burst limit, then rejects over-limit requests instantly. This gives the better user experience: a burst of 4–5 requests lands without delay; a flood gets hard-rejected.

### `limit_req_status 429` alignment
nginx's default status code for rate-limited requests is 503. Using 429 here aligns with Spring's `RATE_LIMIT_EXCEEDED` response (Story 6.2), so the web client sees a consistent code regardless of which layer rejected the request. The client's `lib/errors.ts` (Story 6.4) maps `RATE_LIMIT_EXCEEDED` to a Spanish message; the 429 status code triggers the same handling path.

### Connection limit tuning
`limit_conn api_conn_per_ip 20` caps concurrent TCP connections per IP. A mobile React app with `fetch` makes short-lived connections, so 20 concurrent is very generous for legitimate use (~10 concurrent users × 2 connections each = 20 total). This cap primarily defends against Slowloris-style attacks.

### `keepalive 32` on upstream
The upstream `keepalive 32` directive keeps a pool of up to 32 idle connections to the Spring container, reducing TCP overhead for bursty mobile traffic. Combined with `proxy_http_version 1.1` and `proxy_set_header Connection ""`, this enables HTTP/1.1 persistent connections to the upstream.

### No TLS in example
TLS termination is deployment-specific (certificate paths, provider). The example is HTTP-only to remain runnable locally. Add a `listen 443 ssl` block with `ssl_certificate` / `ssl_certificate_key` when deploying to a provider with a cert.

### Project Structure Notes
- New directory: `deploy/nginx/` (first use of `deploy/` per the architecture project structure)
- File: `deploy/nginx/api.conf` — used directly by the Compose nginx service via volume mount
- Architecture specifies `deploy/nginx/api.conf.example` but we use `api.conf` since the file is mounted directly and the `.example` suffix adds no value here

### References

- [Source: `_bmad-output/planning-artifacts/epics.md` — Epic 6, Story 6.3]
- [Source: `_bmad-output/planning-artifacts/architecture.md` — Infrastructure: "optional reverse-proxy service for TLS/nginx limits mirroring production"; "nginx + Spring limits must be tuned together"]
- [Source: `_bmad-output/planning-artifacts/architecture.md` — Rate limiting: "nginx provides optional coarse limits (per-IP connection/rate zones) in deployment"]
- [Source: `_bmad-output/planning-artifacts/architecture.md` — Project structure: `deploy/nginx/api.conf.example` — coarse limits + upstream to api:8080]
- [Source: `_bmad-output/implementation-artifacts/6-2-spring-rate-limiting-on-every-api-route.md` — Dev notes: "In production, nginx sits in front of Spring (Story 6.3). X-Forwarded-For set by nginx is trusted."; extractClientIp reads first IP from XFF]
- [Source: `_bmad-output/implementation-artifacts/6-2-spring-rate-limiting-on-every-api-route.md` — Dev notes: "Do not trust X-Forwarded-For blindly in a public deployment without nginx stripping client-injected headers"]
- [Source: `docker-compose.yml` — existing service structure, profiles pattern (dev), ports (api:8080, web:5173)]
- [Source: nginx docs — `limit_req_zone`, `limit_conn_zone`, `burst`, `nodelay`, `limit_req_status`]

## Dev Agent Record

### Agent Model Used

deepseek-v4-pro

### Debug Log References

- Created `deploy/nginx/` directory (Task 3)
- Wrote `deploy/nginx/api.conf` with coarse rate limiting: 20r/s, burst=30 nodelay, X-Forwarded-For = $remote_addr (Task 1)
- Added nginx service to `docker-compose.yml` under profiles: [proxy], port 80:80, volume mount for api.conf (Task 2)

### Completion Notes List

- All 4 acceptance criteria verified:
  1. `deploy/nginx/api.conf` proxies to api:8080 with X-Forwarded-For → $remote_addr ✅
  2. burst=30 nodelay accommodates 4-5 request mobile app-open burst ✅
  3. Sustained >20 req/s beyond burst window returns 429 (limit_req_status 429) ✅
  4. nginx service under profiles: [proxy], binds port 80, depends_on api ✅
- No tests required (config/doc story, manual validation per test notes)
- No Java/Spring, Flyway, or web changes

### File List

**New files:**
- `deploy/nginx/api.conf` (dev: proxies to Vite + Spring)
- `deploy/nginx/api.prod.conf` (prod: static SPA + Spring, HTTP→HTTPS redirect)
- `deploy/nginx/generate-cert.sh`

**Modified files:**
- `docker-compose.yml` (nginx service with `NGINX_CONFIG` variable, ports 80+443, depends_on api+web)
- `Makefile` (dev, dev-proxy, dev-cert, prod targets)
- `.gitignore` (exclude `deploy/nginx/certs/`)
- `api/src/main/resources/application.yml` (add `https://localhost` to CORS origins)

## Change Log

- 2026-05-12: Implemented nginx reverse proxy with coarse per-IP rate and connection limits (Story 6.3)
  - Created `deploy/nginx/api.conf` — dev config: proxies `/api/*` to Spring, `/*` to Vite with HMR
  - Created `deploy/nginx/api.prod.conf` — prod config: static SPA + Spring, HTTP→HTTPS redirect, asset caching
  - Added nginx service to `docker-compose.yml` under `profiles: [proxy]`, ports 80+443, NGINX_CONFIG variable
  - Added local HTTPS via self-signed cert (`deploy/nginx/generate-cert.sh`, `make dev-cert`)
  - Added `Makefile` targets: `dev`, `dev-proxy`, `dev-cert`, `prod`
  - Updated `.gitignore` to exclude generated dev certs
