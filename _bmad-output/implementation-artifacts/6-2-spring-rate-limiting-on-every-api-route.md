# Story 6.2: Spring rate limiting on every API route

Status: done

## Story

As the system,
I want per-endpoint rate limits with stricter policies on auth, join, and writes,
so that abuse and cost stay bounded (FR25; NFR-S5).

## Acceptance Criteria

1. **Given** the deployed API,
   **When** a client exceeds the configured threshold for any endpoint tier,
   **Then** it receives **429** with a stable `code` field of `RATE_LIMIT_EXCEEDED` in the canonical error JSON `{ code, message }` and a `Retry-After` header in seconds.

2. **Given** any endpoint under `/api/v1/**` or `/actuator/health`,
   **When** it handles a request,
   **Then** the rate-limit filter participates — **no endpoint is exempt** from some limit, even if its tier is generous.

3. **Given** the policy table defined in this story,
   **When** the filter evaluates a request,
   **Then** it selects the correct tier bucket based on HTTP method + URI prefix match (auth → join → write → read → health, first-match wins).

4. **Given** OPTIONS preflight requests (CORS),
   **When** received,
   **Then** they pass through without consuming tokens.

5. **Given** rate limit configuration in `application.yml`,
   **When** a test overrides those properties with very low values,
   **Then** the functional test can trigger a 429 reliably by sending N+1 requests to an endpoint whose tier capacity is set to N.

## Policy Table

Assign every route to exactly one tier. First-match wins top-to-bottom.

| Tier | Match criteria | Default capacity | Default refill |
|------|---------------|------------------|----------------|
| `AUTH_STRICT` | POST `/api/v1/register` or POST `/api/v1/refresh` | 10 | 10 / minute |
| `JOIN` | POST `/api/v1/invites/*/join` or POST `/api/v1/invites/*/claim` | 5 | 5 / minute |
| `WRITE` | any POST, PUT, or DELETE under `/api/v1/**` | 30 | 30 / minute |
| `READ` | any GET under `/api/v1/**` | 120 | 120 / minute |
| `HEALTH` | GET `/actuator/health` | 200 | 200 / minute |

Key: capacity = burst ceiling; refill = greedy refill (tokens/minute). All limits are **per client IP**.

## Tasks / Subtasks

### Task 1 — Add `bucket4j-core` dependency to `pom.xml` (AC: all) [x]

File: `api/pom.xml`

Add inside `<dependencies>`:

```xml
<dependency>
    <groupId>com.bucket4j</groupId>
    <artifactId>bucket4j-core</artifactId>
    <version>8.10.1</version>
</dependency>
```

**Verify version**: check [Maven Central `com.bucket4j:bucket4j-core`](https://central.sonatype.com/artifact/com.bucket4j/bucket4j-core) for the latest stable before coding. The artifact `bucket4j-core` (groupId `com.bucket4j`) is the in-memory-only core JAR — no distributed backend, no Spring Boot auto-config — which is intentional for this single-instance deployment.

---

### Task 2 — Add `RATE_LIMIT_EXCEEDED` to `ApiErrorCode` (AC: #1) [x]

File: `api/src/main/java/com/pagamepobre/api/auth/dto/ApiErrorCode.java`

Add the new constant to the existing enum (append at the end):

```java
RATE_LIMIT_EXCEEDED
```

Full enum after change:
```java
public enum ApiErrorCode {
    VALIDATION_ERROR,
    REGISTER_USER_ID_NOT_ALLOWED,
    LOGIN_FAILED,
    REFRESH_TOKEN_INVALID,
    UNAUTHORIZED,
    FORBIDDEN,
    NOT_FOUND,
    ALREADY_MEMBER,
    DISPLAY_NAME_TAKEN,
    DUPLICATE_IDEMPOTENCY_KEY,
    GHOST_MEMBER_ALREADY_CLAIMED,
    PENDING_JOIN_EXISTS,
    RATE_LIMIT_EXCEEDED
}
```

---

### Task 3 — Add rate-limit config block to `application.yml` (AC: #5) [x]

File: `api/src/main/resources/application.yml`

Add the `app.rate-limit` block **alongside** the existing `app.*` keys. Each tier has `capacity` and `refill-per-minute`:

```yaml
app:
  rate-limit:
    auth-strict:
      capacity: 10
      refill-per-minute: 10
    join:
      capacity: 5
      refill-per-minute: 5
    write:
      capacity: 30
      refill-per-minute: 30
    read:
      capacity: 120
      refill-per-minute: 120
    health:
      capacity: 200
      refill-per-minute: 200
```

---

### Task 4 — Create `RateLimitProperties` config record (AC: #3, #5) [x]

New file: `api/src/main/java/com/pagamepobre/api/config/RateLimitProperties.java`

```java
package com.pagamepobre.api.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.rate-limit")
public record RateLimitProperties(
    TierConfig authStrict,
    TierConfig join,
    TierConfig write,
    TierConfig read,
    TierConfig health
) {
    public record TierConfig(int capacity, int refillPerMinute) {}
}
```

Enable binding by adding `@EnableConfigurationProperties(RateLimitProperties.class)` to `SecurityConfig` or any `@Configuration` class (easiest to add to `SecurityConfig`):

In `SecurityConfig.java`, add at the class level:
```java
@EnableConfigurationProperties(RateLimitProperties.class)
```

And add the import:
```java
import org.springframework.boot.context.properties.EnableConfigurationProperties;
```

---

### Task 5 — Create `RateLimitFilter` (AC: #1, #2, #3, #4) [x]

New file: `api/src/main/java/com/pagamepobre/api/config/RateLimitFilter.java`

```java
package com.pagamepobre.api.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pagamepobre.api.auth.dto.ApiErrorCode;
import com.pagamepobre.api.auth.dto.ApiErrorResponse;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private enum Tier { AUTH_STRICT, JOIN, WRITE, READ, HEALTH }

    private final RateLimitProperties props;
    private final ObjectMapper objectMapper;
    // Key: "{clientIp}:{tier}" — one bucket per IP per tier
    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();

    public RateLimitFilter(RateLimitProperties props, ObjectMapper objectMapper) {
        this.props = props;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain) throws IOException, ServletException {
        // OPTIONS (CORS preflight) never consume tokens
        if (HttpMethod.OPTIONS.matches(request.getMethod())) {
            chain.doFilter(request, response);
            return;
        }

        Tier tier = resolveTier(request);
        String ip = extractClientIp(request);
        String bucketKey = ip + ":" + tier.name();

        Bucket bucket = buckets.computeIfAbsent(bucketKey, k -> buildBucket(tier));
        ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);

        if (probe.isConsumed()) {
            chain.doFilter(request, response);
            return;
        }

        long retryAfterSeconds = TimeUnit.NANOSECONDS.toSeconds(probe.getNanosToWaitForRefill()) + 1;
        response.setStatus(429);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setHeader("Retry-After", String.valueOf(retryAfterSeconds));
        ApiErrorResponse body = new ApiErrorResponse(
            ApiErrorCode.RATE_LIMIT_EXCEEDED.name(),
            "Too many requests. Please retry after " + retryAfterSeconds + " seconds."
        );
        objectMapper.writeValue(response.getOutputStream(), body);
    }

    private Tier resolveTier(HttpServletRequest req) {
        String method = req.getMethod();
        String uri = req.getRequestURI();

        // AUTH_STRICT: POST /api/v1/register or POST /api/v1/refresh
        if ("POST".equals(method) && (uri.equals("/api/v1/register") || uri.equals("/api/v1/refresh"))) {
            return Tier.AUTH_STRICT;
        }
        // JOIN: POST /api/v1/invites/{token}/join or /claim
        if ("POST".equals(method) && uri.startsWith("/api/v1/invites/") &&
            (uri.endsWith("/join") || uri.endsWith("/claim"))) {
            return Tier.JOIN;
        }
        // WRITE: any non-GET/OPTIONS under /api/v1
        if (uri.startsWith("/api/v1/") &&
            ("POST".equals(method) || "PUT".equals(method) || "DELETE".equals(method))) {
            return Tier.WRITE;
        }
        // HEALTH: GET /actuator/health
        if ("GET".equals(method) && uri.startsWith("/actuator")) {
            return Tier.HEALTH;
        }
        // READ: everything else under /api/v1 (GETs)
        return Tier.READ;
    }

    private Bucket buildBucket(Tier tier) {
        RateLimitProperties.TierConfig cfg = switch (tier) {
            case AUTH_STRICT -> props.authStrict();
            case JOIN        -> props.join();
            case WRITE       -> props.write();
            case READ        -> props.read();
            case HEALTH      -> props.health();
        };
        return Bucket.builder()
            .addLimit(limit -> limit
                .capacity(cfg.capacity())
                .refillGreedy(cfg.refillPerMinute(), Duration.ofMinutes(1)))
            .build();
    }

    private String extractClientIp(HttpServletRequest req) {
        String xff = req.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            // X-Forwarded-For may be "clientIp, proxy1, proxy2"
            int comma = xff.indexOf(',');
            return (comma >= 0 ? xff.substring(0, comma) : xff).strip();
        }
        return req.getRemoteAddr();
    }
}
```

---

### Task 6 — Functional test for rate limiting (AC: #1, #5) [x]

New file: `api/src/test/java/com/pagamepobre/api/functional/ratelimit/controller/RateLimitFilterTest.java`

The test overrides `app.rate-limit.read.capacity` and `app.rate-limit.read.refill-per-minute` to `2` via `@SpringBootTest(properties = {...})`. It then calls `GET /api/v1/groups` 3 times and asserts the third returns 429.

```java
package com.pagamepobre.api.functional.ratelimit.controller;

import com.pagamepobre.api.functional.TestDbTruncator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Uses a low bucket capacity (2) to trigger 429 quickly.
// The RateLimitFilter uses ConcurrentHashMap keyed by IP+tier.
// MockMvc uses 127.0.0.1 as the remote address, so buckets are shared
// across tests in the same Spring context. IMPORTANT: each test needs a
// separate tier or capacity so one test doesn't bleed into another.
@SpringBootTest(properties = {
    "app.jwt.secret=test-secret-at-least-32-bytes-ok!",
    "app.rate-limit.read.capacity=2",
    "app.rate-limit.read.refill-per-minute=2",
    "app.rate-limit.auth-strict.capacity=2",
    "app.rate-limit.auth-strict.refill-per-minute=2",
    "app.rate-limit.write.capacity=2",
    "app.rate-limit.write.refill-per-minute=2"
})
@AutoConfigureMockMvc
class RateLimitFilterTest {

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbcTemplate;

    // WARNING: Buckets are application-scoped singletons (ConcurrentHashMap on the filter bean).
    // These tests are order-sensitive if they share the same IP+tier bucket.
    // The tests are designed so each tier is only exhausted once per context load.
    // Run with serial execution (no parallel test config).

    @BeforeEach
    void truncate() {
        TestDbTruncator.truncateAll(jdbcTemplate);
    }

    @Test
    void read_tier_returns_429_after_capacity_exhausted() throws Exception {
        // capacity=2 → first two requests allowed
        mockMvc.perform(get("/api/v1/groups")
                .header("Authorization", "Bearer invalid-but-doesnt-matter-for-rate-limit-test"))
            .andExpect(status().is(org.hamcrest.Matchers.not(429)));

        mockMvc.perform(get("/api/v1/groups")
                .header("Authorization", "Bearer invalid-but-doesnt-matter-for-rate-limit-test"))
            .andExpect(status().is(org.hamcrest.Matchers.not(429)));

        // Third request exceeds capacity → 429
        mockMvc.perform(get("/api/v1/groups")
                .header("Authorization", "Bearer invalid-but-doesnt-matter-for-rate-limit-test"))
            .andExpect(status().isTooManyRequests())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
            .andExpect(jsonPath("$.code").value("RATE_LIMIT_EXCEEDED"))
            .andExpect(jsonPath("$.message").isString())
            .andExpect(header().string("Retry-After", notNullValue()));
    }

    @Test
    void auth_strict_tier_returns_429_after_capacity_exhausted() throws Exception {
        String body = "{\"password\":\"ValidPass123!\"}";

        mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().is(org.hamcrest.Matchers.not(429)));

        mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().is(org.hamcrest.Matchers.not(429)));

        mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isTooManyRequests())
            .andExpect(jsonPath("$.code").value("RATE_LIMIT_EXCEEDED"));
    }

    @Test
    void options_preflight_never_consumes_tokens_and_passes_through() throws Exception {
        // OPTIONS must always pass regardless of bucket state
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                    .options("/api/v1/groups")
                    .header("Origin", "http://localhost:3000")
                    .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().is(org.hamcrest.Matchers.not(429)));
        }
    }

    @Test
    void x_forwarded_for_isolates_buckets_per_ip() throws Exception {
        // Uses WRITE tier (POST /api/v1/groups, capacity=2). IP "10.0.0.1" exhausts its bucket
        // while IP "10.0.0.2" remains unaffected — verifying per-IP isolation via XFF.
        // The filter runs before auth, so the non-429 requests return 401; that's expected here.
        String groupBody = "{\"name\":\"test\"}";

        mockMvc.perform(post("/api/v1/groups")
                .contentType(MediaType.APPLICATION_JSON)
                .content(groupBody)
                .header("X-Forwarded-For", "10.0.0.1"))
            .andExpect(status().is(org.hamcrest.Matchers.not(429)));

        mockMvc.perform(post("/api/v1/groups")
                .contentType(MediaType.APPLICATION_JSON)
                .content(groupBody)
                .header("X-Forwarded-For", "10.0.0.1"))
            .andExpect(status().is(org.hamcrest.Matchers.not(429)));

        // Third request from 10.0.0.1 → bucket exhausted → 429
        mockMvc.perform(post("/api/v1/groups")
                .contentType(MediaType.APPLICATION_JSON)
                .content(groupBody)
                .header("X-Forwarded-For", "10.0.0.1"))
            .andExpect(status().isTooManyRequests())
            .andExpect(jsonPath("$.code").value("RATE_LIMIT_EXCEEDED"));

        // Different IP "10.0.0.2" has its own fresh bucket → not 429
        mockMvc.perform(post("/api/v1/groups")
                .contentType(MediaType.APPLICATION_JSON)
                .content(groupBody)
                .header("X-Forwarded-For", "10.0.0.2"))
            .andExpect(status().is(org.hamcrest.Matchers.not(429)));
    }

    @Test
    void x_forwarded_for_comma_list_uses_first_ip() throws Exception {
        // XFF with "clientIp, proxy1" — only "20.0.0.1" must be extracted as the key.
        // We send two requests under "20.0.0.1, 172.16.0.1" and confirm they share
        // the same bucket as plain "20.0.0.1" (both count toward the same 2-token WRITE bucket).
        String groupBody = "{\"name\":\"test\"}";

        mockMvc.perform(post("/api/v1/groups")
                .contentType(MediaType.APPLICATION_JSON)
                .content(groupBody)
                .header("X-Forwarded-For", "20.0.0.1, 172.16.0.1"))
            .andExpect(status().is(org.hamcrest.Matchers.not(429)));

        mockMvc.perform(post("/api/v1/groups")
                .contentType(MediaType.APPLICATION_JSON)
                .content(groupBody)
                .header("X-Forwarded-For", "20.0.0.1"))   // same logical IP, no proxy suffix
            .andExpect(status().is(org.hamcrest.Matchers.not(429)));

        // Both previous requests resolved to "20.0.0.1" → bucket now empty → 429
        mockMvc.perform(post("/api/v1/groups")
                .contentType(MediaType.APPLICATION_JSON)
                .content(groupBody)
                .header("X-Forwarded-For", "20.0.0.1, 172.16.0.1"))
            .andExpect(status().isTooManyRequests())
            .andExpect(jsonPath("$.code").value("RATE_LIMIT_EXCEEDED"));
    }
}
```

**WARNING on test bucket sharing**: The `RateLimitFilter` bean holds a `ConcurrentHashMap<String, Bucket>` that persists for the entire Spring context lifetime. MockMvc uses `127.0.0.1` as the remote address. Once a bucket is exhausted in one test, it stays exhausted until the refill timer fires (up to 1 minute). To keep tests independent, each test targets a different tier or endpoint. Do NOT add a test that exhausts the WRITE tier in one test and expects it to be full in another test within the same context.

---

## Dev Notes

### No `WebMvcConfigurer` needed

`RateLimitFilter extends OncePerRequestFilter` and is annotated `@Component`, so Spring Boot auto-registers it in the servlet filter chain. Unlike a `HandlerInterceptor`, this filter runs **before** Spring Security and **before** authentication, which is correct — we want to reject before auth work begins. No additional `@Bean` or `WebMvcConfigurer` is required.

### Why `OncePerRequestFilter` (not `HandlerInterceptor`)

A `HandlerInterceptor` registered through `WebMvcConfigurer` does not intercept `/actuator/*` endpoints — those are handled by a separate `ManagementContextConfiguration`. A servlet filter at the container level catches all requests including Actuator, satisfying the "every endpoint participates" requirement (AC #2).

### Why not `bucket4j-spring-boot-starter`

The Spring Boot starter (`com.bucket4j:bucket4j-spring-boot-starter`) provides auto-configuration with property-driven filter setup. However, as of Spring Boot 4.x its auto-config compatibility is uncertain (the starter targets Boot 3.x). Using `bucket4j-core` directly avoids the compatibility risk and the setup is equally straightforward at this scale.

### Bucket state is in-process memory

`ConcurrentHashMap<String, Bucket>` lives in the JVM heap. On restart, all buckets reset. For this project's scale (~10 users), this is correct behavior (NFR-SC1: "sized for ~10 concurrent humans"). Do not add Redis or any distributed backend — that would be over-engineering.

### Memory growth is bounded in practice

The map grows one entry per distinct `{ip}:{tier}` combination. For ~10 users × 5 tiers = 50 entries max. No eviction is needed at this scale. If this ever becomes a concern, switching the map to `Caffeine` with TTL is a one-line change.

### Client IP with nginx proxy

In production, nginx sits in front of Spring (Story 6.3). `X-Forwarded-For` set by nginx is trusted. The `extractClientIp` method reads the first IP from `X-Forwarded-For` when present, falling back to `request.getRemoteAddr()` in dev. Do not trust `X-Forwarded-For` blindly in a public deployment without nginx stripping client-injected headers — document this in README.

### 429 JSON response bypasses `GlobalExceptionHandler`

Because `RateLimitFilter` runs before `DispatcherServlet`, the `@RestControllerAdvice` in `GlobalExceptionHandler` cannot intercept it. The filter writes the JSON response **directly** via `ObjectMapper.writeValue(response.getOutputStream(), body)`. The response format must manually match `ApiErrorResponse` — and it does since we construct one explicitly.

### `Retry-After` header

RFC 6585 §4 specifies `Retry-After` as the standard way to tell clients when to retry. The client (Story 6.4 / UX-DR14) maps `RATE_LIMIT_EXCEEDED` to a Spanish string. The header value is in seconds and is `nanosToWaitForRefill / 1e9 + 1` (rounded up + 1-second buffer to avoid clients retrying at exactly the refill edge).

### `@EnableConfigurationProperties` placement

The annotation must appear on exactly one `@Configuration` class. `SecurityConfig` already exists and is always loaded — adding `@EnableConfigurationProperties(RateLimitProperties.class)` there avoids creating a new config class. Alternatively, annotate the properties class with `@Configuration` but that is not idiomatic for Spring Boot 3+/4.

### Test isolation caveat (re-stated)

Buckets survive the Spring context. Tests in `RateLimitFilterTest` are designed so each test uses a distinct tier bucket:
- `read_tier_*` exhausts the READ bucket.
- `auth_strict_tier_*` exhausts the AUTH_STRICT bucket.
- `options_preflight_*` never touches any bucket.

If future tests need a fresh bucket, extract a `resetBuckets()` method on the filter (package-visible) and call it from `@BeforeEach`. Do not add this unless tests require it — keep it out of production code unless necessary.

### Error code wire format

The stable code is `RATE_LIMIT_EXCEEDED` (the enum constant name). The web client's `lib/errors.ts` (Story 6.4) will map this to a Spanish string. The `message` field in the 429 body is English ("Too many requests…") — it is informational, not shown to end users.

### Flyway: no migration required

Rate limiting is fully in-memory. No new database tables or migrations are needed for this story.

### `TestDbTruncator`: no change

The truncation helper does not need updating — no new tables.

### Project Structure Notes

All new Java files follow the existing package convention:
- Filter/config: `com.pagamepobre.api.config.*`
- Properties record: `com.pagamepobre.api.config.RateLimitProperties`
- Test: `com.pagamepobre.api.functional.ratelimit.controller.RateLimitFilterTest`

The `ApiErrorCode` enum lives at `com.pagamepobre.api.auth.dto` — append to that file without moving it.

## References

- [Source: `_bmad-output/planning-artifacts/epics.md` — Epic 6, Story 6.2]
- [Source: `_bmad-output/planning-artifacts/architecture.md` — Rate limiting: Spring per-endpoint limits + nginx coarse limits; section "Authentication & security"]
- [Source: `_bmad-output/planning-artifacts/architecture.md` — Error format: `{ code, message, details? }` with stable `code` values]
- [Source: `_bmad-output/planning-artifacts/architecture.md` — NFR-SC1: ~10 concurrent users, tens of groups — in-memory rate limiting is appropriate]
- [Source: `api/src/main/java/com/pagamepobre/api/auth/dto/ApiErrorCode.java` — existing error code enum to extend]
- [Source: `api/src/main/java/com/pagamepobre/api/auth/dto/ApiErrorResponse.java` — canonical error body record]
- [Source: `api/src/main/java/com/pagamepobre/api/config/GlobalExceptionHandler.java` — does NOT handle filter-level 429 (filter runs before DispatcherServlet)]
- [Source: `api/src/main/java/com/pagamepobre/api/config/SecurityConfig.java` — CORS + security filter chain; add `@EnableConfigurationProperties` here]
- [Source: `api/src/main/resources/application.yml` — existing config pattern for `app.*` keys]
- [Source: `api/src/test/java/com/pagamepobre/api/functional/TestDbTruncator.java` — shared truncator (no changes needed)]
- [Source: `api/src/test/java/com/pagamepobre/api/functional/auth/controller/RegistrationControllerTest.java` — test pattern: `@SpringBootTest(properties=...)`, snake_case methods, MockMvc, `@BeforeEach` truncate]
- [Source: Bucket4j docs — `Bucket.builder().addLimit(limit -> limit.capacity(N).refillGreedy(N, Duration.ofMinutes(1))).build()`]
- [Source: NFR-S5 — "Every API endpoint participates in rate limiting with per-route policies"]
- [Source: FR25 — "The system limits request volume for every exposed interface, with stricter or looser limits per operation type"]

## Dev Agent Record

### Agent Model Used

deepseek-v4-pro

### Debug Log References

- Context-load failure: `ObjectMapper` bean not auto-configured by type. Switched to static `new ObjectMapper()` instance.
- Bucket sharing across test contexts: made `buckets` static and added `clearBuckets()` called from `TestDbTruncator.truncateAll()`.
- Filter order: added `@Order(Ordered.HIGHEST_PRECEDENCE)` so RateLimitFilter runs before Spring Security's filter chain, satisfying AC #2 (every endpoint participates).
- `ExpenseListControllerTest.page_size_clamped_to_50` exhausts default WRITE capacity (30); added `app.rate-limit.write.capacity=200` override to the test class's `@SpringBootTest` properties.

### Completion Notes List

- Added `bucket4j-core` 8.10.1 dependency to `api/pom.xml`.
- Added `RATE_LIMIT_EXCEEDED` to `ApiErrorCode` enum.
- Added `app.rate-limit.*` config block to `application.yml` with 5 tiers (auth-strict, join, write, read, health).
- Created `RateLimitProperties` record with `@ConfigurationProperties(prefix = "app.rate-limit")`.
- Created `RateLimitFilter` (`OncePerRequestFilter` + `@Order(HIGHEST_PRECEDENCE)`) implementing tier-based token bucket rate limiting per client IP.
- Added `@EnableConfigurationProperties(RateLimitProperties.class)` to `SecurityConfig`.
- Created `RateLimitFilterTest` with 5 functional tests covering read tier, auth-strict tier, OPTIONS pass-through, X-Forwarded-For IP isolation, and XFF comma-list first-IP extraction.
- Added `RateLimitFilter.clearBuckets()` static utility; `TestDbTruncator.truncateAll()` calls it for test isolation.
- Overrode WRITE capacity in `ExpenseListControllerTest` to accommodate 51-expense test scenario.
- All 158 tests pass (0 failures, 0 errors).

### File List

**New files:**
- `api/src/main/java/com/pagamepobre/api/config/RateLimitProperties.java`
- `api/src/main/java/com/pagamepobre/api/config/RateLimitFilter.java`
- `api/src/test/java/com/pagamepobre/api/functional/ratelimit/controller/RateLimitFilterTest.java`

**Modified files:**
- `api/pom.xml` (add bucket4j-core dependency)
- `api/src/main/java/com/pagamepobre/api/auth/dto/ApiErrorCode.java` (add RATE_LIMIT_EXCEEDED)
- `api/src/main/java/com/pagamepobre/api/config/SecurityConfig.java` (add @EnableConfigurationProperties)
- `api/src/main/resources/application.yml` (add app.rate-limit block)
- `api/src/test/java/com/pagamepobre/api/functional/TestDbTruncator.java` (clear rate-limit buckets in @BeforeEach)
- `api/src/test/java/com/pagamepobre/api/functional/expense/controller/ExpenseListControllerTest.java` (override WRITE capacity for 51-expense test)

## Change Log

- 2026-05-12: Initial implementation — added bucket4j-core, RateLimitProperties, RateLimitFilter, RATE_LIMIT_EXCEEDED error code, and 5 functional rate-limit tests. All 158 tests pass.
- 2026-05-12: Filter order fix — added @Order(HIGHEST_PRECEDENCE) so RateLimitFilter runs before Spring Security. Bucket isolation fix — added static clearBuckets() wired into TestDbTruncator. Test capacity override for ExpenseListControllerTest.
