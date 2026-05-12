# Story 6.6: Aggregate operational visibility (no behavioral profiling)

Status: ready-for-dev

## Story

As an authorized operator,
I want aggregate health signals via secured Actuator endpoints and correlation-ID-tagged logs,
so that I can run the service responsibly without per-user tracking dashboards (FR26; NFR-D2).

## Acceptance Criteria

1. **Given** a `GET /actuator/health` without credentials,
   **When** the service is up,
   **Then** it returns **200** with `{"status":"UP"}` — still public, no regression.

2. **Given** a `GET /actuator/metrics` without credentials,
   **When** received,
   **Then** the service returns **401** with a `WWW-Authenticate: Basic` header.

3. **Given** a `GET /actuator/metrics` with valid operator HTTP Basic credentials,
   **When** received,
   **Then** the service returns **200** with a JSON object whose `names` array includes `"http.server.requests"`.

4. **Given** a `GET /actuator/metrics/http.server.requests` with operator credentials,
   **When** the metric detail is inspected,
   **Then** `availableTags[*].tag` does **not** contain `"userId"` (NFR-D2: no per-user behavioral tags in metrics).

5. **Given** a `GET /actuator/info` without credentials,
   **When** received,
   **Then** the service returns **401**.

6. **Given** any HTTP request handled by the API (after the correlation filter runs),
   **When** the request completes,
   **Then** logs contain a `correlationId` field — populated from the `X-Correlation-Id` request header if present, otherwise from a freshly generated `UUID.randomUUID()`.

7. **Given** `OPERATOR_USERNAME` and `OPERATOR_PASSWORD` are set in the environment,
   **When** the service starts,
   **Then** those credentials authenticate HTTP Basic access to `/actuator/metrics` and `/actuator/info`.

## Tasks / Subtasks

### Task 1 — Update `application.yml`: expose endpoints, operator config, structured logging (AC: #1–#5, #7) [ ]

File: `api/src/main/resources/application.yml`

**Change** the `management:` block from:
```yaml
management:
  endpoints:
    web:
      exposure:
        include: health
  endpoint:
    health:
      show-details: never
```
**To:**
```yaml
management:
  endpoints:
    web:
      exposure:
        include: health, metrics, info
  endpoint:
    health:
      show-details: never
```

**Add** under the `app:` block (alongside `jwt:`, `refresh-token:`, etc.):
```yaml
  operator:
    username: ${OPERATOR_USERNAME}
    password: ${OPERATOR_PASSWORD}
```

**Add** at the top level (alongside `spring:` and `app:`):
```yaml
logging:
  structured:
    format:
      console: ecs
```
This uses Spring Boot 4.0's native structured logging (no new dependency). The `ecs` format (Elastic Common Schema) emits JSON with `@timestamp`, `log.level`, `message`, and all MDC entries (including `correlationId`). In dev, the text format is kept readable by NOT setting this key in `application-dev.yml`.

---

### Task 2 — Create `ActuatorSecurityConfig` (AC: #1, #2, #3, #5, #7) [ ]

New file: `api/src/main/java/com/pagamepobre/api/config/ActuatorSecurityConfig.java`

```java
package com.pagamepobre.api.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class ActuatorSecurityConfig {

    @Bean
    @Order(1)
    public SecurityFilterChain actuatorFilterChain(HttpSecurity http) throws Exception {
        http
            .securityMatcher("/actuator/**")
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/actuator/health").permitAll()
                .anyRequest().hasRole("OPERATOR")
            )
            .httpBasic(Customizer.withDefaults())
            .csrf(csrf -> csrf.disable());
        return http.build();
    }

    @Bean
    public UserDetailsService operatorUserDetailsService(
        @Value("${app.operator.username}") String username,
        @Value("${app.operator.password}") String password,
        PasswordEncoder passwordEncoder
    ) {
        var operator = User.builder()
            .username(username)
            .password(passwordEncoder.encode(password))
            .roles("OPERATOR")
            .build();
        return new InMemoryUserDetailsManager(operator);
    }
}
```

**How the chain ordering works**: `SecurityConfig.securityFilterChain` has no `securityMatcher` so it is a catch-all. With `@Order(1)` on the actuator chain, Spring Security evaluates it first for every request. Because it declares `.securityMatcher("/actuator/**")`, only actuator paths match and are processed here; all other paths fall through to the main JWT chain. No changes to `SecurityConfig` are needed.

**PasswordEncoder**: The `PasswordEncoder` bean is already defined in `SecurityConfig` as a `DelegatingPasswordEncoder` (default `{bcrypt}`). Injecting it here BCrypt-encodes the raw operator password from env before storing in-memory. This is the correct approach.

**UserDetailsService conflict**: `InMemoryUserDetailsManager` is the only `UserDetailsService` bean. OAuth2 resource server (JWT) does NOT use `UserDetailsService` — it uses the `JwtDecoder` bean directly. No interference.

---

### Task 3 — Create `CorrelationIdFilter` (AC: #6) [ ]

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
        try {
            chain.doFilter(req, res);
        } finally {
            MDC.clear();
        }
    }
}
```

**Order note**: `RateLimitFilter` is `@Order(Ordered.HIGHEST_PRECEDENCE)` = `Integer.MIN_VALUE` (runs first). This filter runs at `HIGHEST_PRECEDENCE + 1` — immediately after. Requests that hit the rate-limit short-circuit (429) won't have `correlationId` in MDC, but `RateLimitFilter` currently does not log anything, so this is acceptable.

**MDC.clear()** in `finally` is required: Logback reuses threads; failing to clear MDC leaks the previous request's correlationId into the next request on that thread.

---

### Task 4 — Update `docker-compose.yml`: add operator env vars (AC: #7) [ ]

In `docker-compose.yml`, in the `api` service's `environment:` block, add alongside the existing `JWT_SECRET` line:

```yaml
      OPERATOR_USERNAME: ${OPERATOR_USERNAME:?OPERATOR_USERNAME is required}
      OPERATOR_PASSWORD: ${OPERATOR_PASSWORD:?OPERATOR_PASSWORD is required}
```

---

### Task 5 — Update `.env.example`: document operator credentials (AC: #7) [ ]

Add at the end of `.env.example`:

```dotenv
# Operator credentials for secured Actuator endpoints (/actuator/metrics, /actuator/info)
# Generate a strong password: openssl rand -base64 24
OPERATOR_USERNAME=operator
OPERATOR_PASSWORD=
```

---

### Task 6 — Functional test: `ActuatorVisibilityTest` (AC: #1–#5) [ ]

New file: `api/src/test/java/com/pagamepobre/api/functional/actuator/ActuatorVisibilityTest.java`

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

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
    "app.jwt.secret=test-secret-at-least-32-bytes-ok!",
    "app.operator.username=test-op",
    "app.operator.password=test-secret-password!"
})
@AutoConfigureMockMvc
class ActuatorVisibilityTest {

    private static final String OP_USER = "test-op";
    private static final String OP_PASS = "test-secret-password!";

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeEach
    void truncate() {
        TestDbTruncator.truncateAll(jdbcTemplate);
    }

    @Test
    void health_returns_200_without_credentials() throws Exception {
        mockMvc.perform(get("/actuator/health"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void metrics_returns_401_without_credentials() throws Exception {
        mockMvc.perform(get("/actuator/metrics"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void metrics_returns_200_with_operator_credentials() throws Exception {
        mockMvc.perform(get("/actuator/metrics")
                .header("Authorization", basicAuth(OP_USER, OP_PASS)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.names").isArray())
            .andExpect(jsonPath("$.names").value(hasItem("http.server.requests")));
    }

    @Test
    void http_server_requests_metric_has_no_user_id_tag() throws Exception {
        // Trigger one request so the http.server.requests metric is recorded
        mockMvc.perform(get("/actuator/health"));

        mockMvc.perform(get("/actuator/metrics/http.server.requests")
                .header("Authorization", basicAuth(OP_USER, OP_PASS)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.availableTags[*].tag").value(not(hasItem("userId"))));
    }

    @Test
    void info_returns_401_without_credentials() throws Exception {
        mockMvc.perform(get("/actuator/info"))
            .andExpect(status().isUnauthorized());
    }

    private static String basicAuth(String user, String pass) {
        return "Basic " + Base64.getEncoder()
            .encodeToString((user + ":" + pass).getBytes(StandardCharsets.UTF_8));
    }
}
```

**Note on `http_server_requests_metric_has_no_user_id_tag`**: The metric must have been observed at least once for the `/actuator/metrics/http.server.requests` endpoint to return 200. One prior request to `/actuator/health` (public, no auth) is enough to seed it.

## Dev Notes

### On Micrometer and the Observation API (user's original question)

**Micrometer** is already on the classpath via `spring-boot-starter-actuator`. Spring Boot 4.0 auto-configures `WebMvcObservationFilter` (a `ServerHttpObservationFilter` under the hood) which records every HTTP request as an observation, automatically creating the `http.server.requests` metric. **No code changes or new dependencies are needed** to get HTTP status class rates — they are already being collected; we just expose and secure the endpoint.

**Observation API**: Not needed for this story. The Observation API (from `micrometer-observation`, also already on the classpath) is useful when you want to instrument custom business operations so they appear as both metrics AND distributed traces in one shot. For 6-6, the built-in HTTP metrics cover the AC completely. The Observation API becomes relevant in a future story if you want, e.g., a `expense.created` counter with custom tags.

### Default metric tags — NFR-D2 compliance

Spring Boot's auto-configured `http.server.requests` tags are: `exception`, `method`, `outcome`, `status`, `uri`. **`userId` is not a tag and must never be added as one** — user IDs are high-cardinality values and would constitute per-user behavioral profiling (violates NFR-D2). The functional test in AC #4 verifies this invariant.

### Spring Boot 4.0 native structured logging

`logging.structured.format.console: ecs` is a first-party Spring Boot 4.0 feature. It emits JSON lines to stdout with Elastic Common Schema fields plus all MDC entries. **No external dependency** (no `logstash-logback-encoder`, no `logback-spring.xml`). The dev profile (`application-dev.yml`) intentionally does not set this key, so local development stays human-readable.

### Rate limiting interplay

`RateLimitFilter` already classifies all `/actuator/**` requests into the `HEALTH` tier (200 req/min). Operator polling `/actuator/metrics` is well within that budget. No changes to `RateLimitFilter` needed.

### SecurityFilterChain ordering

| Order | Chain | securityMatcher | Auth mechanism |
|-------|-------|-----------------|----------------|
| 1 | `ActuatorSecurityConfig.actuatorFilterChain` | `/actuator/**` | HTTP Basic (OPERATOR role) |
| default | `SecurityConfig.securityFilterChain` | (catch-all) | JWT OAuth2 Resource Server |

Spring Security evaluates chains in order and uses the first that matches the request URI. The catch-all in `SecurityConfig` never sees actuator requests.

### Files touched

| File | Action |
|------|--------|
| `api/src/main/resources/application.yml` | UPDATE — expose endpoints, add operator config, add structured logging |
| `api/src/main/java/com/pagamepobre/api/config/ActuatorSecurityConfig.java` | NEW |
| `api/src/main/java/com/pagamepobre/api/config/CorrelationIdFilter.java` | NEW |
| `docker-compose.yml` | UPDATE — add OPERATOR_USERNAME, OPERATOR_PASSWORD to api environment |
| `.env.example` | UPDATE — document operator credentials |
| `api/src/test/java/com/pagamepobre/api/functional/actuator/ActuatorVisibilityTest.java` | NEW |

### Project Structure Notes

- New config classes go in `config/` alongside `SecurityConfig`, `RateLimitFilter`, etc. — consistent with architecture.
- No new npm/Java dependencies needed (Spring Boot 4.0 structured logging is built-in; Micrometer is already present).
- No DB schema changes, no Flyway migrations.

### References

- [Source: _bmad-output/planning-artifacts/epics.md#Story 6.6] — user story, AC, FR26/NFR-D2
- [Source: _bmad-output/planning-artifacts/architecture.md — Observability section] — "Spring Boot Actuator and structured logs; aggregate metrics consistent with NFR-D2"
- [Source: _bmad-output/planning-artifacts/architecture.md — Logging section] — "correlationId, userId when known, path, status — never raw passwords or refresh tokens"
- [Source: _bmad-output/planning-artifacts/architecture.md — FR25–FR26 mapping] — `config` (Spring rate limits), `deploy/nginx`, Actuator in `application.yml`
- [Source: api/src/main/java/com/pagamepobre/api/config/SecurityConfig.java] — existing security chain structure and PasswordEncoder bean
- [Source: api/src/main/java/com/pagamepobre/api/config/RateLimitFilter.java] — HEALTH tier already covers /actuator/** at 200/min
- [Source: api/src/main/resources/application.yml] — current management config and app.* structure
- [Spring Boot 4.0 docs — Structured Logging] — native `logging.structured.format.console: ecs`, no external encoder needed
- [Spring Boot 4.0 docs — Actuator Security] — `securityMatcher + @Order(1)` pattern for separate filter chain

## Dev Agent Record

### Agent Model Used

claude-sonnet-4-6

### Debug Log References

### Completion Notes List

### File List
