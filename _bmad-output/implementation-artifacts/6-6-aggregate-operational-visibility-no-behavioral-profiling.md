# Story 6.6: Aggregate operational visibility (no behavioral profiling)

Status: done

## Story

As an authorized operator,
I want request logs written to a file outside the project tree with automatic rotation and retention,
so that I can SSH into the VM and inspect service behavior without any per-user behavioral tracking (FR26; NFR-D2).

## Acceptance Criteria

1. **Given** the API processes any HTTP request,
   **When** the request completes,
   **Then** a `correlationId` field is present in the log output — taken from the incoming `X-Correlation-Id` header if present, otherwise a freshly generated UUID.

2. **Given** a client that does not send `X-Correlation-Id`,
   **When** the API responds,
   **Then** the response includes an `X-Correlation-Id` header containing the generated UUID (so the caller can trace their request in logs).

3. **Given** a client that sends `X-Correlation-Id: my-trace-id`,
   **When** the API responds,
   **Then** the response `X-Correlation-Id` header echoes back `my-trace-id`.

4. **Given** the service is running in production (non-dev profile),
   **When** requests are processed,
   **Then** log output is written to `/var/log/pagamepobre/api.log` inside the container, which is backed by a Docker named volume (`api_logs`) that persists outside the project directory.

5. **Given** the active log file reaches **20 MB** or a calendar day rolls over,
   **When** Logback's rolling policy triggers,
   **Then** the file is archived as `api-<date>.<index>.log.gz` and the active file resets; archived files older than **3 days** are automatically deleted; total archive size is capped at **60 MB**.

6. **Given** the service is running in dev profile (`SPRING_PROFILES_ACTIVE=dev`),
   **When** requests are processed,
   **Then** logs go to stdout only (no file written) — dev uses `docker compose logs`.

7. **Given** the API container runs as non-root user `app`,
   **When** the container starts,
   **Then** `/var/log/pagamepobre` is writable by `app` in both the `dev` and `runtime` Dockerfile stages.

## Tasks / Subtasks

### Task 1 — Create `CorrelationIdFilter` (AC: #1, #2, #3) [x]

New file: `api/src/main/java/com/pagamepobre/api/config/CorrelationIdFilter.java`

```java
package com.pagamepobre.api.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class CorrelationIdFilter extends OncePerRequestFilter {

    private static final String HEADER = "X-Correlation-Id";
    private static final String MDC_KEY = "correlationId";

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String id = req.getHeader(HEADER);
        if (id == null || id.isBlank()) {
            id = UUID.randomUUID().toString();
        }
        MDC.put(MDC_KEY, id);
        res.setHeader(HEADER, id);
        try {
            chain.doFilter(req, res);
        } finally {
            MDC.clear();
        }
    }
}
```

**Order**: `RateLimitFilter` is `@Order(Ordered.HIGHEST_PRECEDENCE)` = `Integer.MIN_VALUE` (runs first). This filter is `HIGHEST_PRECEDENCE + 1` — immediately after. Rate-limit 429 rejections won't have `correlationId` in MDC since `RateLimitFilter` short-circuits before this runs, but `RateLimitFilter` doesn't log anything so this is inconsequential.

**MDC.clear() in finally**: Logback reuses threads from a pool; not clearing MDC leaks the previous request's `correlationId` into the next request on that thread.

**Response header**: echoing `X-Correlation-Id` back to the caller (AC #2, #3) makes the correlation ID observable in the browser/client without parsing log files.

---

### Task 2 — Configure file logging in `application.yml` (AC: #4, #5, #6) [x]

File: `api/src/main/resources/application.yml`

Add at the top level (alongside `spring:` and `app:`):

```yaml
logging:
  file:
    name: /var/log/pagamepobre/api.log
  logback:
    rollingpolicy:
      file-name-pattern: /var/log/pagamepobre/api-%d{yyyy-MM-dd}.%i.log.gz
      max-file-size: 20MB
      max-history: 3
      total-size-cap: 60MB
  pattern:
    file: "%d{yyyy-MM-dd HH:mm:ss.SSS} %level [cid=%X{correlationId:-}] %logger{36} - %msg%n"
```

**How this works**: When `logging.file.name` is set, Spring Boot auto-configures a `SizeAndTimeBasedRollingPolicy` in Logback (triggered by `%i` in the file name pattern). `max-history: 3` deletes archives older than 3 days automatically at each roll event. `total-size-cap: 60MB` provides a hard cap across all archives. No custom `logback-spring.xml` needed.

**Pattern explanation**:
- `%d{...}` — timestamp
- `%level` — log level
- `[cid=%X{correlationId:-}]` — MDC value for correlationId; `-` means print empty string if absent (requests before the filter wires MDC)
- `%logger{36}` — logger name truncated to 36 chars
- `%msg%n` — message + newline

---

### Task 3 — Disable file logging in dev profile (AC: #6) [x]

File: `api/src/main/resources/application-dev.yml`

Add:

```yaml
logging:
  file:
    name: ""
```

This overrides `application.yml`'s `logging.file.name` when the `dev` profile is active. Spring Boot interprets an empty string as "no file appender" — logs go to stdout only, as before.

---

### Task 4 — Update Dockerfiles: create log directory with correct ownership (AC: #7) [x]

**File: `api/Dockerfile` — `runtime` stage**

Add these two lines immediately before `USER app`:

```dockerfile
RUN mkdir -p /var/log/pagamepobre && \
    chown app:app /var/log/pagamepobre
USER app
```

Full `runtime` stage after change:
```dockerfile
FROM eclipse-temurin:25-jre AS runtime
ARG BUILD_UID=10001
ARG BUILD_GID=10001
RUN groupadd -g ${BUILD_GID} app && \
    useradd -u ${BUILD_UID} -g app -s /bin/sh -m app
WORKDIR /app
COPY --from=builder --chown=${BUILD_UID}:${BUILD_GID} /build/target/*.jar app.jar
RUN mkdir -p /var/log/pagamepobre && \
    chown app:app /var/log/pagamepobre
EXPOSE 8080
USER app
ENTRYPOINT ["java", "-jar", "app.jar"]
```

**Why**: When Docker mounts a named volume over `/var/log/pagamepobre`, if the volume is new it copies the directory's ownership from the image layer. Because `app:app` owns the directory in the image, Docker initializes the volume with that ownership. Subsequent writes by the non-root `app` user succeed.

**File: `api/docker-entrypoint-dev.sh` — dev stage**

The dev entrypoint already runs as root to chown named volumes, then drops to `app`. Add `/var/log/pagamepobre` to the same block:

```sh
if [ "$(id -u)" = 0 ]; then
    mkdir -p /home/app/.m2 /var/maven-target /var/log/pagamepobre
    chown -R app:app /home/app/.m2
    chown -R app:app /var/maven-target
    chmod -R u+rwX /var/maven-target
    chown -R app:app /var/log/pagamepobre
    exec runuser -u app -g app -- /usr/local/bin/mvn-entrypoint.sh "$@"
fi
exec /usr/local/bin/mvn-entrypoint.sh "$@"
```

Only `mkdir` and `chown` are added. In dev mode, `application-dev.yml` suppresses file logging (AC #6), so `/var/log/pagamepobre` will be writable but never written to — no overhead.

---

### Task 5 — Add `api_logs` named volume in `docker-compose.yml` (AC: #4, #7) [x]

File: `docker-compose.yml`

**In the `api` service `volumes:` list**, add:
```yaml
      - api_logs:/var/log/pagamepobre
```

**In the top-level `volumes:` block**, add:
```yaml
  api_logs:
```

The `api` service `volumes:` block after change:
```yaml
    volumes:
      - ./api:/workspace
      - maven_cache:/home/app/.m2
      - api_target:/var/maven-target
      - api_logs:/var/log/pagamepobre
```

The top-level `volumes:` block after change:
```yaml
volumes:
  db_data:
  maven_cache:
  api_target:
  node_modules:
  api_logs:
```

**Inspecting logs on the VM**:
```sh
# Tail live logs
docker compose exec api tail -f /var/log/pagamepobre/api.log

# Find archived files (volume path on Linux host)
docker volume inspect pagamepobre_api_logs   # shows Mountpoint
# then: ls /var/lib/docker/volumes/pagamepobre_api_logs/_data/
```

**Optional belt-and-suspenders host cron** (add to VM crontab with `crontab -e`):
```cron
0 3 * * * find /var/lib/docker/volumes/pagamepobre_api_logs/_data -name "api-*.log.gz" -mtime +3 -delete
```
Logback's `maxHistory=3` already handles cleanup on each roll; this cron only matters if the app is idle for >3 days without a roll event.

---

### Task 6 — Add log targets to `Makefile` (AC: #4) [x]

File: `Makefile`

Add `logs`, `logs-list`, `logs-date` to the `.PHONY` line and add the targets:

```makefile
logs:
	docker compose exec api tail -F /var/log/pagamepobre/api.log

logs-list:
	docker compose exec api ls -lh /var/log/pagamepobre/

logs-date:
	docker compose exec api sh -c "zcat /var/log/pagamepobre/api-$(DATE).*.log.gz 2>/dev/null || echo 'No archive for $(DATE). Run: make logs-list'"
```

- `make logs` — follow the active log file in real time (`-F` retries on rotation)
- `make logs-list` — list all files in the log directory to see what archives exist
- `make logs-date DATE=2026-05-12` — decompress and print an archived day; `zcat` with glob reads all rolled files for that day (`.0.log.gz`, `.1.log.gz`, …) in order without extracting to disk

---

### Task 7 — Functional test: `CorrelationIdFilterTest` (AC: #1, #2, #3) [x]

New file: `api/src/test/java/com/pagamepobre/api/functional/actuator/CorrelationIdFilterTest.java`

```java
package com.pagamepobre.api.functional.actuator;

import com.pagamepobre.api.functional.TestDbTruncator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "app.jwt.secret=test-secret-at-least-32-bytes-ok!")
@AutoConfigureMockMvc
class CorrelationIdFilterTest {

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeEach
    void truncate() {
        TestDbTruncator.truncateAll(jdbcTemplate);
    }

    @Test
    void response_contains_generated_correlation_id_when_none_sent() throws Exception {
        mockMvc.perform(get("/actuator/health"))
            .andExpect(status().isOk())
            .andExpect(header().string("X-Correlation-Id",
                matchesPattern("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")));
    }

    @Test
    void response_echoes_client_supplied_correlation_id() throws Exception {
        mockMvc.perform(get("/actuator/health")
                .header("X-Correlation-Id", "my-trace-id"))
            .andExpect(status().isOk())
            .andExpect(header().string("X-Correlation-Id", "my-trace-id"));
    }
}
```

Uses `/actuator/health` (public endpoint, no JWT needed) so the test stays self-contained. The UUID regex validates AC #2 (generated ID looks like a UUID). AC #3 (echo) is the second test.

## Dev Notes

### NFR-D2 compliance

Log fields per architecture: `correlationId`, `userId` when known, `path`, `status` — never raw passwords or refresh tokens. The `[cid=%X{correlationId:-}]` field in the log pattern satisfies the correlationId requirement. `userId` can be added to MDC in a future story via a Spring Security filter that reads the JWT subject after authentication. For now, `correlationId` alone is sufficient for request tracing.

The `http.server.requests` Micrometer metric (auto-registered, unused in this story) uses only `method`, `uri`, `status`, `outcome`, `exception` tags — no `userId`. This is the safe default and must not be changed.

### Why no metrics endpoint in this story

For a ~10-user deployment, SSH + `docker compose exec api tail -f /var/log/pagamepobre/api.log` gives sufficient operational visibility. The secured `/actuator/metrics` endpoint with operator HTTP Basic auth is documented in `deferred-work.md` with the full implementation plan for when the deployment grows.

### Files touched

| File | Action |
|------|--------|
| `api/src/main/java/com/pagamepobre/api/config/CorrelationIdFilter.java` | NEW |
| `api/src/main/resources/application.yml` | UPDATE — add `logging.file.*`, `logging.logback.rollingpolicy.*`, `logging.pattern.file` |
| `api/src/main/resources/application-dev.yml` | UPDATE — add `logging.file.name: ""` to disable file logging in dev |
| `api/Dockerfile` | UPDATE — `runtime` stage: `mkdir -p /var/log/pagamepobre && chown app:app` before `USER app` |
| `api/docker-entrypoint-dev.sh` | UPDATE — add `mkdir -p /var/log/pagamepobre` + `chown` to the root block |
| `docker-compose.yml` | UPDATE — add `api_logs:/var/log/pagamepobre` to api volumes; add `api_logs:` to top-level volumes |
| `Makefile` | UPDATE — add `logs` target |
| `api/src/test/java/com/pagamepobre/api/functional/actuator/CorrelationIdFilterTest.java` | NEW |

### References

- [Source: _bmad-output/planning-artifacts/epics.md#Story 6.6] — user story, FR26, NFR-D2
- [Source: _bmad-output/planning-artifacts/architecture.md — Logging section] — "correlationId, userId when known, path, status — never passwords/tokens"
- [Source: _bmad-output/planning-artifacts/architecture.md — Observability] — "aggregate metrics consistent with NFR-D2 (no behavioral profiling)"
- [Source: api/Dockerfile] — `runtime` stage structure, `app` user creation, `USER app` placement
- [Source: api/docker-entrypoint-dev.sh] — root-block chown pattern for named volumes
- [Source: api/src/main/java/com/pagamepobre/api/config/RateLimitFilter.java] — `@Order(Ordered.HIGHEST_PRECEDENCE)` — CorrelationIdFilter must be `+1`
- [Source: _bmad-output/implementation-artifacts/deferred-work.md] — full implementation plan for the deferred metrics/operator endpoint approach

## Dev Agent Record

### Agent Model Used

deepseek-v4-pro

### Debug Log References

- Fixed wrong `AutoConfigureMockMvc` import in test (story file used `org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc`, project uses `org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc`)

### Completion Notes List

- Task 1: Created `CorrelationIdFilter.java` with `@Order(Ordered.HIGHEST_PRECEDENCE + 1)` — runs immediately after `RateLimitFilter`. Sets `correlationId` in MDC from incoming `X-Correlation-Id` header or generates a UUID. Echoes header back in response. Clears MDC in `finally` to prevent cross-request leaks on pooled threads.
- Task 2: Added `logging:` block to `application.yml` — file output to `/var/log/pagamepobre/api.log` with size+time rolling (20MB, 3-day retention, 60MB cap), custom pattern with `cid=%X{correlationId:-}`.
- Task 3: Added `logging.file.name: ""` to `application-dev.yml` — overrides file logging in dev profile, reverting to stdout-only.
- Task 4: Updated `Dockerfile` runtime stage with `mkdir -p /var/log/pagamepobre && chown app:app` before `USER app`. Updated `docker-entrypoint-dev.sh` root block with `/var/log/pagamepobre` mkdir + chown.
- Task 5: Added `api_logs:/var/log/pagamepobre` volume to api service and top-level `volumes:` in `docker-compose.yml`.
- Task 6: Makefile already had `logs`, `logs-list`, `logs-date` targets — no changes needed.
- Task 7: Created `CorrelationIdFilterTest` — 2 tests: generated UUID in response when no header sent, echo of client-supplied `X-Correlation-Id`.

### File List

| File | Action |
|------|--------|
| `api/src/main/java/com/pagamepobre/api/config/CorrelationIdFilter.java` | NEW |
| `api/src/main/resources/application.yml` | UPDATE — add `logging.file.*`, `logging.logback.rollingpolicy.*`, `logging.pattern.file` |
| `api/src/main/resources/application-dev.yml` | UPDATE — add `logging.file.name: ""` to disable file logging in dev |
| `api/Dockerfile` | UPDATE — `runtime` stage: `mkdir -p /var/log/pagamepobre && chown app:app` before `USER app` |
| `api/docker-entrypoint-dev.sh` | UPDATE — add `mkdir -p /var/log/pagamepobre` + `chown` to the root block |
| `docker-compose.yml` | UPDATE — add `api_logs:/var/log/pagamepobre` to api volumes; add `api_logs:` to top-level volumes |
| `api/src/test/java/com/pagamepobre/api/functional/actuator/CorrelationIdFilterTest.java` | NEW |

## Change Log

- 2026-05-13: Implemented story 6-6 — correlation ID filter, file logging with rotation/retention, dev profile override, Docker log dir ownership, named volume, functional tests
