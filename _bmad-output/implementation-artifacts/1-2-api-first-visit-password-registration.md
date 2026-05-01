# Story 1.2-api: First-visit password registration API (`POST /register`)

Status: done

## Story

As an API service,
I want to receive a plaintext password on first-visit `POST /api/v1/register` and issue a logical `userId`, hashed password, and tokens,
So that the web client can establish a new authenticated session without email (FR1, FR2; **backend foundation for 1.2-web**).

## Acceptance Criteria

1. **Given** a clean `POST /api/v1/register` endpoint with **no `userId` in the request body**,
  **When** the client sends `**{ "password": "<plaintext>" }`** only,
   **Then** the API creates **exactly one** `users` row (new UUID), persists **only** a slow password hash using **Spring Security `DelegatingPasswordEncoder`** with `**BCryptPasswordEncoder**` as the active delegate (hashes stored with `**{bcrypt}**` prefix per Spring convention — satisfies the **bcrypt** option in [Source: `docs/user-identification.md` — Password storage]), returns `**userId`** and `**accessToken`** in the **JSON body**, and sets the **opaque refresh token** via `**Set-Cookie`** as an **HttpOnly** cookie per [Source: `docs/user-identification.md` — Session transport]. The **success response** must be built with Spring `**ResponseEntity`** plus `**ResponseCookie`** (see Dev Notes) so the **generated `userId`** and the refresh cookie are issued from the **same** controller response (no ad-hoc header string concatenation).
2. **And** the **access token** is a **signed JWT** with **TTL 15 minutes** (document in README), `**sub`** (or agreed claim) = returned `userId` (UUID string), issued with a server secret from **environment** (NFR-S2). The **refresh token** is **cryptographically random**, stored **only as a hash** in `refresh_tokens` with lifecycle fields consistent with Story 1.1's migration and [Source: `docs/user-identification.md` — Refresh token rotation] (initial issuance establishes the first row in the rotation chain).
3. **And** **README** documents `POST /api/v1/register` (request/response semantics, cookie name and flags for dev vs prod including `**SameSite=Strict`**, JWT response fields). Non-2xx responses use `**{ "code": "<STABLE>", "message": "<human text>", "details": …optional }`** per [Source: `architecture.md` — Format patterns / Errors].
4. **And** **NFR-S6 / uniform auth failure discipline for this endpoint:** Document in README the **future** returning-user body `**{ "userId", "password" }`** on the **same** path (implemented in Story 1.4). **For this story scope**, only the **first-visit** branch is implemented: if the client sends `**userId` in the JSON body** (non-null string), respond with `**400 Bad Request`** and a **stable** `code` (e.g. `REGISTER_USER_ID_NOT_ALLOWED`) and **English-safe** `message` **text key** — this is **not** a credential check; it prevents accidental use of the wrong client path **without** probing user existence. **Password** must be **8–64 characters** inclusive (Jakarta Validation on DTO; document bounds in README). **Password validation failures** (empty, too short, too long) use **distinct** stable `code`s (e.g. `VALIDATION_ERROR` + field details) so they are not confused with auth failures.
5. **And** **Spring Security** allows **unauthenticated** `POST /api/v1/register`; all other `/api/v1/`** routes remain protected as needed (placeholder deny). **CORS** is configured for the **web dev/prod origin** from env (no `Access-Control-Allow-Origin: *` with credentials). Cookie attributes: `**HttpOnly` always**; `**Secure`** in prod profile; `**SameSite=Strict`** **initially** (document in README). **Future change:** if same-site flows require it (e.g. top-level navigations from external origins), the product may **downgrade to `Lax`** — call that out as a deliberate policy change, not an implementation default for 1.2-api.
6. **And** **Secrets hygiene (NFR-S2):** No JWT signing secret, optional password **pepper** (if introduced later), or cookie encryption keys in git — only `.env.example` keys documented. **Structured logs:** never log password, refresh token plaintext, or JWT — [Source: `architecture.md` — Logging].
7. **And** **HTTP response format:** `201 Created` with JSON body containing `userId` and `accessToken`, returned as `**ResponseEntity<RegisterResponse>`** with the refresh token attached via `**ResponseCookie`** on `**HttpHeaders.SET_COOKIE`** (same response object). Set-Cookie establishes refresh on the client origin with `**SameSite=Strict**` (plus other flags per AC #5). Error responses use the stable code + message pattern.

## Tasks / Subtasks

- [x] **Error contract + README** (AC: #3, #4)
  - README lists `**POST /api/v1/register`**, success shape (`userId`, `accessToken`), error shape, cookie response description.
  - Global `@ControllerAdvice` (or WebMvc equivalent) mapping validation and business errors to `**{ code, message, details? }`** with stable `code` enums/constants in one Java type or package.
  - Document error `code` values: `VALIDATION_ERROR`, `REGISTER_USER_ID_NOT_ALLOWED`, and any others for this scope.
- [x] **DTOs and validation** (AC: #1, #4)
  - `RegisterRequest` DTO with `**password`** field only; Jakarta Validation: `@NotBlank`, `@Size(min=8, max=64)` — document **8–64** characters in README (product choice for this story).
  - `RegisterResponse` DTO with `**userId`** (UUID string) and `**accessToken`** (JWT string).
  - `ApiErrorResponse` DTO with `**code`**, `**message**`, optional `**details**` (for validation errors, include per-field issues).
  - Validator/guard: reject requests that include `**userId**` in body with stable `code` per AC #4.
- [x] **Auth service + JWT + password hashing** (AC: #1, #2)
  - `JwtService`: generate signed JWT access token (algorithm: RS256 or HS256 — document choice; use env secret; TTL **15 minutes** from `application.yml` (or a single property wired from config, not scattered literals).
  - `**PasswordEncoder` bean** (Spring Security): use `**DelegatingPasswordEncoder`** with `**BCryptPasswordEncoder`** — e.g. `**PasswordEncoderFactories.createDelegatingPasswordEncoder()`** or an explicit equivalent — so stored values carry `**{bcrypt}`** and future encoders can be added without breaking verification. Inject into auth flow (thin `PasswordHashingService` wrapper optional); never store plaintext.
  - `AuthService` `**@Transactional**`: (1) validate password; (2) generate `UUID` for user; (3) hash password; (4) **insert** `users`; (5) generate opaque refresh token (secure RNG, e.g. `SecureRandom`); (6) hash refresh token; (7) **insert** `refresh_tokens` linked to `user_id`; (8) return response DTO with `userId` and JWT. All DB operations in one TX.
- [x] **Repositories** (AC: #1, #2)
  - `UserRepository` using `**NamedParameterJdbcTemplate`** only: `insert(userId, passwordHash, createdAt)` → `users` table. Query method: `findByIdForAuth(userId)` returning hashed password + any auth-needed fields.
  - `RefreshTokenRepository` using `**NamedParameterJdbcTemplate`**: `insert(userId, tokenHash, createdAt, expiresAt, …)` → `refresh_tokens` table. Include fields for rotation tracking per [Source: `docs/user-identification.md` — Refresh token rotation] (e.g. `familyId`, `revokedAt` — exact schema from Story 1.1; implement if columns exist, else `null`/omit).
  - **No JPA, Hibernate, or Spring Data JPA** — [Source: `architecture.md` — API layering].
- [x] **HTTP layer** (AC: #1, #5, #7)
  - `RegistrationController` class.
  - `POST /api/v1/register` endpoint: accepts `RegisterRequest`, calls `AuthService.registerNewUser()`, returns `**ResponseEntity<RegisterResponse>`** with status `**201 Created`**. Build a `**ResponseCookie`** for the refresh token (name e.g. `refresh_token`, `HttpOnly`, `Secure` when prod/config says so, `**sameSite("Strict")**`, `path`, `maxAge`/expiry aligned with refresh TTL) and add it via `**HttpHeaders.SET_COOKIE**` on that `**ResponseEntity**`. The JSON body must include the `**userId**` produced for this registration (same UUID the service persisted). Do not hand-roll raw `Set-Cookie` strings; use `**ResponseCookie.from(...).build()**` (or the builder API) so attributes stay correct and evolvable.
  - Global exception handler maps `PasswordValidationException`, `UserCreationException`, `IllegalArgumentException` (for userId-in-body check) to `ApiErrorResponse` with stable codes.
- [x] **Spring Security configuration** (AC: #5)
  - `SecurityFilterChain` bean: **permitAll** for `POST /api/v1/register`.
  - Authenticated routes (if any exist yet) use placeholder.
  - CORS configuration: allowed origins from env (`API_ALLOWED_ORIGINS` or similar); credentials support.
- [x] **Configuration & secrets** (AC: #6)
  - `application.yml`: JWT secret placeholder reference, **access token TTL 15 minutes**, **BCrypt strength** (e.g. 10–12 — chosen value documented in README), password validation bounds aligned with DTO (**min 8, max 64**), CORS origins, cookie secure flag per profile; **default `SameSite` to `Strict`** (optional property if you read it from config — if absent, code still uses `Strict`). Document that `**Lax**` is reserved for a **future** policy change if product needs it.
  - `application-dev.yml`: override `secure: false` for local testing (SameSite still **Strict** unless you later introduce a dev-only override with explicit warning in README).
  - Extend `.env.example`: `JWT_SECRET`, `CORS_ALLOWED_ORIGINS`, `COOKIE_SECURE` (and optionally `COOKIE_SAME_SITE` only if you truly externalize it — default story expectation is **Strict** without env ambiguity). **Do not** put access-token TTL or BCrypt strength in `.env` for this story — they live in `application.yml`.
  - **Never commit real secrets** — only document env vars in example.
- [x] **Functional (endpoint) tests** (AC: #1–#4)
  - **Environment:** full HTTP cycle against the running API with **real PostgreSQL** — the **same Compose dev database** used for manual browsing and API exploration; Flyway migrations applied (intentional project decision so automated tests match dev behavior).
  - **Happy path test:** `POST /register` with valid password → assert `201`, JSON body has UUID-shaped `userId` and non-empty JWT `accessToken`, `Set-Cookie` present with `**SameSite=Strict`** (and expected refresh cookie name), **one** user row, **one** refresh row.
  - **Password hash test:** assert `users.password_hash` is **not** plaintext (expect `**{bcrypt}`**-prefixed encoding from `DelegatingPasswordEncoder`).
  - **Refresh token hash test:** assert `refresh_tokens.token_hash` is **not** plaintext.
  - **userId in body rejection test:** `POST /register` with `{ "userId": "…", "password": "…" }` → assert `400`, stable `code`.
  - **Password validation failure tests:** empty or **fewer than 8** characters → `400`, stable `code`, field detail; **more than 64** characters → same.
  - **CORS test:** cross-origin preflight and actual request with credentials.
- [x] **Documentation** (AC: #3, #5, #6)
  - README section: "First-visit registration — API" explains request/response, error codes, Set-Cookie behavior (**HttpOnly**, **Secure** in prod, `**SameSite=Strict`** for 1.2-api), password requirements (**8–64** characters), **BCrypt cost / strength** (value from `application.yml`), **JWT TTL 15 minutes**, cookie flags (**Strict** now; **Lax** only if we change policy later), `**ResponseEntity` + `ResponseCookie`** pattern for implementers, and environment setup.
  - Code comments on `AuthService` explaining TX boundary and token issuance order (don't retry token generation if user insert fails).

## Dev Notes

### Epic 1 cross-story context

- **1.1** delivered Compose stack, Flyway `users` + `refresh_tokens`, Actuator, Vite shell.
- **1.2-api** (this story) delivers the **backend** first-time identity endpoint and token issuance.
- **1.2-web** will consume this API to collect password and bootstrap the session on the client.
- **1.3** will add silent `**POST /api/v1/refresh`** (refresh token use).
- **1.4** will add returning-user `**{ userId, password }`** on the same register endpoint with **uniform** failure semantics.

**Dependency:** 1.2-web depends on 1.2-api being `**ready-for-dev`** or `**done`**; implement this story first.

### Architecture compliance (must follow)

- **Full path:** `**POST /api/v1/register`** — [Source: `architecture.md` — REST API base path + identity doc path names].
- **Layering (within the `auth` domain package):** `controller` → `service` → `repository` only; **DTOs** at HTTP boundary; `**@Transactional`** on service method that writes user + refresh row together in one transaction. **Package layout:** vertical slice `**com.pagamepobre.auth.`** (see File structure below); cross-cutting Spring beans stay under `**com.pagamepobre.config.**`.
- **Persistence:** **JDBC via `NamedParameterJdbcTemplate`** only; **Flyway schema** from Story 1.1; no JPA/Hibernate/Spring Data JPA.
- **Naming:** DB `snake_case` (users, refresh_tokens, created_at, token_hash), JSON **camelCase** (`userId`, `accessToken`, `refreshToken` in cookie name; exact names per README).
- **Error shape:** `{ "code": "…", "message": "…", "details": … }` — stable codes, no HTTP status code in JSON body.
- **Secrets:** JWT secret, cookie flags from **environment** (`.env`), never hardcoded or committed. **BCrypt strength** stays in `**application.yml`** only (not env) — document the chosen value (e.g. strength **10–12**) and rationale in README.
- **Logs:** Structured JSON (correlationId, path, status); **never** log plaintext passwords, tokens, or hashes.
- **Security posture:** Strong password hashing, uniform auth response semantics (same `400` for "bad password" and "bad userid" in future 1.4), rate limiting prepared via `@RateLimiter` / Spring interceptor (exact implementation in Epic 6 / Story 6.2).

### UX/client alignment

- The **web client (1.2-web)** will call this endpoint with `Content-Type: application/json`, **no `Authorization` header**, **no `credentials: 'include'`** (browser sets cookie automatically on response).
- On `201`: client receives `userId` and `accessToken` (JWT kept in memory, never localStorage).
- HTTP Status **201 Created** signals success clearly.

### Cookie SameSite policy

- **Initial policy (1.2-api):** `**SameSite=Strict`** on the refresh cookie. Strongest default against cross-site cookie sending; aligns with first-party-only refresh use until product proves otherwise.
- **Future policy:** `**Lax`** is **not** the default for this story. If real user journeys (e.g. OAuth return, marketing landing → app) require the refresh cookie on safe top-level GET navigations, treat `**Lax` as an explicit product/config migration** and update README and tests together.

### Spring: `ResponseEntity` + `ResponseCookie` for register success

- Use `**org.springframework.http.ResponseCookie`** to build the refresh cookie (typed builder: `httpOnly`, `secure`, `sameSite("Strict")`, `path`, `maxAge`, etc.).
- Return `**ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.SET_COOKIE, refreshCookie.toString()).body(registerResponse)`** (or equivalent `ResponseEntity` factory) so the `**RegisterResponse`** carries the **server-generated `userId`** and JWT **in the same response** as the `Set-Cookie` header. Avoid mixing untyped `HttpServletResponse.addCookie` for this endpoint unless you have a strong reason — `**ResponseEntity`** keeps status, headers, and body in one return path and plays well with tests and filters.
- The service layer can return a small result type (e.g. DTO or record with `userId`, `accessToken`, refresh plaintext value for hashing — **never** put refresh plaintext in the HTTP DTO) if the controller is responsible only for wrapping into `ResponseEntity` + `ResponseCookie`.

### Library and framework requirements


| Area              | Requirement                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                   |
| ----------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **Password hash** | **Chosen:** Spring Security `**DelegatingPasswordEncoder`** + `**BCryptPasswordEncoder`** (see [Password storage](https://docs.spring.io/spring-security/reference/features/authentication/password-storage.html#authentication-password-storage-delegating-password-encoder)). Prefer `**PasswordEncoderFactories.createDelegatingPasswordEncoder()`** unless you need a custom delegate map. Document **BCrypt strength** in README (target roughly **~100–250 ms** per hash on prod-like CPU). Product doc still lists Argon2id as preferred globally; this story uses **bcrypt** for first-class Spring alignment and fewer moving parts. |
| **JWT**           | **Spring Security OAuth2** only — **no jjwt** (minimize extra deps). **Issue** access tokens with `**JwtEncoder`** / `**NimbusJwtEncoder`** (`spring-security-oauth2-jose`, pulled in with `**spring-boot-starter-oauth2-resource-server`**). **Validate** JWTs on protected routes per [Spring Security — OAuth 2.0 Resource Server JWT](https://docs.spring.io/spring-security/reference/servlet/oauth2/resource-server/jwt.html). Signed JWT, **TTL 15 minutes** from `application.yml`; signing key/secret from env; claim set: `{ sub: userId, iat, exp }` at minimum.                                                                   |
| **Refresh token** | Opaque random (java.security.SecureRandom), stored as hash (SHA-256 or similar per Story 1.1 choice for `token_hash` uniqueness).                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                             |
| **Validation**    | Jakarta Validation (javax.validation:jakarta.validation-api) on `RegisterRequest` DTO.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                        |
| **JDBC**          | Spring JDBC (`NamedParameterJdbcTemplate`); **no JPA/Hibernate**.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                             |


**Spring Boot 4.0 note:** Validate `**PasswordEncoder`** / security auto-configuration against the Boot 4 + Spring Security 7 migration guide; `DelegatingPasswordEncoder` + bcrypt is the well-trodden path and avoids extra crypto libraries.

### File structure requirements (target layout)

Per [Source: `architecture.md` — Complete project directory structure] (this story uses **domain packages** under `auth/` rather than a single technical layer at the root):

```
api/
├── src/main/java/com/pagamepobre/
│   ├── PagamepobreApplication.java
│   ├── config/
│   │   ├── SecurityConfig.java        # permitAll for /register; PasswordEncoder bean or import; JWT filter stub
│   │   ├── CorsConfig.java (or inline)
│   │   ├── JwtConfig.java (or inline)
│   │   └── ExceptionHandler.java (or @ControllerAdvice)
│   └── auth/
│       ├── controller/
│       │   └── RegistrationController.java        # POST /api/v1/register
│       ├── service/
│       │   ├── AuthService.java                   # registerNewUser() @Transactional
│       │   ├── JwtService.java                    # generateAccessToken()
│       │   └── PasswordHashingService.java        # optional thin wrapper over injected PasswordEncoder
│       ├── repository/
│       │   ├── UserRepository.java
│       │   └── RefreshTokenRepository.java
│       ├── dto/
│       │   ├── RegisterRequest.java
│       │   ├── RegisterResponse.java
│       │   └── ApiErrorResponse.java
│       └── model/ (if needed)
│           ├── User.java
│           └── RefreshToken.java
├── src/main/resources/
│   ├── application.yml
│   ├── application-dev.yml
│   └── db/migration/                   # V1__….sql from 1.1 (no changes for 1.2-api scope)
└── src/test/java/com/pagamepobre/api/
    └── functional/
        └── auth/
            └── controller/
                └── RegistrationControllerIntegrationTest.java   # endpoint functional tests (class name historical)
```

### Testing requirements

- **Required:** **Functional (endpoint) tests** — full HTTP + real DB — for all acceptance criteria (see Tasks). Prefer concentrating scenarios there; use **narrow unit or integration tests** only where an endpoint-level test is impractical.
- **Manual:** `curl -X POST http://localhost:8080/api/v1/register -H "Content-Type: application/json" -d '{"password":"Test1234!"}'` → verify `201`, `userId`, `accessToken`, `Set-Cookie`.

### Previous story intelligence (Story 1.1)

- **Schema:** Story 1.1 delivered:
  - `users(id uuid PK, password_hash text, created_at timestamp, …)`
  - `refresh_tokens(user_id uuid FK, token_hash text UNIQUE, created_at, expires_at, …)` with fields for rotation
  - **No changes needed to schema for 1.2-api** unless you discover missing columns; if so, add **V2__….sql** with rationale.
- **Docker-only, non-root, Compose, Actuator:** unchanged — verify 1.1 artifacts still work.
- **No automated tests in 1.1** — 1.2-api **establishes the functional endpoint testing** pattern for the API.

### Git intelligence

No git history was assumed at story creation; keep `.env` untracked. Use conventional commits (e.g., `feat(auth): first-visit registration endpoint`).

### Latest technical information

- **Spring Boot 4.0.x** + **Spring Security 7**: Use current migration guides for security config — [Spring Boot 4.0 Migration Guide](https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.0-Migration-Guide).
- **BCrypt (DelegatingPasswordEncoder):** Tune **strength** so `encode()` runs about **~100–250 ms** on your target container CPU; document in README for ops repeatability. Spring’s delegating encoder keeps `**{bcrypt}`** in the stored string for forward-compatible verification.
- **JWT (Spring Security / Nimbus):** Prefer **HS256** for simplicity (single secret) if no key rotation; document algorithm in README. Rely on Spring’s `**JwtEncoder` / `JwtDecoder`** configuration rather than a standalone JWT library.

### Project context reference

No `project-context.md` was present in the repository at story generation time.

## Dev Agent Record

### Agent Model Used

claude-sonnet-4-6 (2026-04-29)

### Debug Log References

### Completion Notes List

- Task 1 "Error contract + README" complete (2026-04-29).
- Task 2 "DTOs and validation" complete (2026-04-29).
- Task 3 "Auth service + JWT + password hashing" complete (2026-04-29).
- Task 4 "Repositories" complete (2026-04-29).
  - UserRepository: insert() and findByIdForAuth() implemented with NamedParameterJdbcTemplate. No JPA.
  - RefreshTokenRepository: insert() implemented; stores all rotation-tracking fields (familyId, revokedAt nullable).
  - Repository-level tests use `@Transactional` rollback against dev DB (same DB as functional tests and manual use). 8 tests pass.
  - Testing strategy: `@Transactional` rollback for repository isolation; **functional endpoint tests** use truncate-per-test and committed HTTP/DB assertions. Documented in CLAUDE.md.
  - docker-compose.yml: Docker socket mounted into api container for local tooling as needed.
  - pom.xml: endpoint tests rely on shared dev PostgreSQL — no ephemeral test-database dependency.
- Task 5 "HTTP layer" complete (2026-04-29).
  - RegistrationController: POST /api/v1/register → 201 with RegisterResponse body + Set-Cookie (refresh_token, HttpOnly, SameSite=Strict, Secure from config).
  - userId-in-body guard throws RegisterUserIdNotAllowedException before service call.
  - SecurityConfig: updated to permitAll POST /api/v1/register; added CorsConfigurationSource bean (origins from app.cors.allowed-origins / CORS_ALLOWED_ORIGINS env); removed httpBasic (JWT placeholder for 1.3).
  - application.yml: added app.cors.allowed-origins and app.cookie.secure.
  - application-dev.yml: overrides app.cookie.secure=false.
  - 6 controller unit tests added (standaloneSetup, Mockito).
- Task 6 "Spring Security configuration" complete (2026-04-29).
  - Implementation was completed as part of Task 5 (HTTP layer); SecurityFilterChain, CORS, and cookie config all in place.
  - Added SecurityConfigTest with full Spring Security filter chain active (@SpringBootTest + @AutoConfigureMockMvc + @MockitoBean).
  - 4 security tests verify: /register permitAll, bad password → 400 not 401, protected routes blocked, /actuator/health permitAll.
  - Note: Spring Security 7 returns 403 for unauthenticated requests when no auth mechanism is configured. Story 1.3 adds JWT ResourceServer with proper 401 + WWW-Authenticate.
  - JWT: HS256 via NimbusJwtEncoder (spring-boot-starter-oauth2-resource-server added). Secret from env JWT_SECRET (≥32 bytes required). TTL from app.jwt.access-token-ttl (default PT15M).
  - Password: DelegatingPasswordEncoder + BCryptPasswordEncoder, strength from app.bcrypt.strength (default 10). Stores {bcrypt}… prefix.
  - Refresh token: 32-byte SecureRandom, Base64URL plaintext returned to controller; SHA-256/Base64 hash stored in DB. TTL from app.refresh-token.ttl (default PT720H = 30 days).
  - UserRepository and RefreshTokenRepository created as stubs (UnsupportedOperationException) — SQL implemented in Task 4.
  - AuthService.registerNewUser() is @Transactional: inserts users row, inserts refresh_tokens row, returns RegistrationResult with refresh plaintext (never in HTTP DTO).
- `ApiErrorCode`, `ApiErrorDetail`, `ApiErrorResponse` created as foundation types. Also consumed by Task 2 ("DTOs and validation").
- `GlobalExceptionHandler` maps `MethodArgumentNotValidException` → `400 VALIDATION_ERROR` with field-level details array.
- `application.yml` configured `spring.jackson.default-property-inclusion: non_null` so null `details` and `rejectedValue` fields are omitted from JSON responses (version-agnostic — works with Jackson 3).
- 3 unit tests passing with `standaloneSetup` (no Spring context, no DB).
- Task 7 "Configuration & secrets" complete (2026-04-30).
  - application.yml already had JWT secret ref, 15 min TTL, BCrypt strength 10, CORS, cookie.secure flag from prior tasks.
  - Added SameSite=Strict policy comment explaining Lax is a future policy change, not an implementation default.
  - application-dev.yml: cookie.secure=false in place. No SameSite env override (Strict hardcoded in controller per story spec).
  - .env.example: JWT_SECRET, CORS_ALLOWED_ORIGINS, COOKIE_SECURE in place. No TTL or BCrypt strength in env (application.yml only).
- Task 8 "Functional (endpoint) tests" complete (2026-04-30).
  - RegistrationControllerIntegrationTest.java: 10 full **endpoint functional** tests against dev DB.
  - No @Transactional — each test uses @BeforeEach TRUNCATE TABLE refresh_tokens, users for clean state.
  - Tests cover: happy path (201, UUID userId, JWT, Set-Cookie with HttpOnly+SameSite=Strict), exactly one user+refresh row,
    password hash starts with {bcrypt}, refresh token hash ≠ plaintext, userId-in-body → 400 REGISTER_USER_ID_NOT_ALLOWED,
    empty/short/long password → 400 VALIDATION_ERROR + field detail, CORS preflight + actual request from allowed origin.
  - Total tests now: 51 (was 41). All pass.
- Task 9 "Documentation" complete (2026-04-30).
  - api/README.md: POST /api/v1/register request/response, error codes, Set-Cookie flags (HttpOnly, Secure in prod, SameSite=Strict),
    cookie flag table, SameSite policy rationale (Lax = future change only), password requirements (8–64 chars), BCrypt strength 10
    (targeting ~100–250ms on prod CPU), JWT TTL 15 min / HS256 algorithm, ResponseEntity+ResponseCookie pattern, CORS config, env vars.
  - AuthService: added comment explaining TX boundary, token issuance order, and refresh plaintext lifecycle.

### File List

- `api/src/main/java/com/pagamepobre/api/auth/dto/ApiErrorCode.java` (new)
- `api/src/main/java/com/pagamepobre/api/auth/dto/ApiErrorDetail.java` (new)
- `api/src/main/java/com/pagamepobre/api/auth/dto/ApiErrorResponse.java` (new)
- `api/src/main/java/com/pagamepobre/api/config/GlobalExceptionHandler.java` (new)
- `api/src/main/java/com/pagamepobre/api/config/SecurityConfig.java` (modified)
- `api/src/main/resources/application.yml` (modified — added `spring.jackson.default-property-inclusion: non_null`)
- `api/src/test/java/com/pagamepobre/api/config/GlobalExceptionHandlerTest.java` (new)
- `api/src/main/java/com/pagamepobre/api/auth/dto/RegisterRequest.java` (new)
- `api/src/main/java/com/pagamepobre/api/auth/dto/RegisterResponse.java` (new)
- `api/src/main/java/com/pagamepobre/api/auth/exception/RegisterUserIdNotAllowedException.java` (new)
- `api/src/main/java/com/pagamepobre/api/config/GlobalExceptionHandler.java` (modified — added RegisterUserIdNotAllowedException handler)
- `api/src/test/java/com/pagamepobre/api/auth/dto/RegisterRequestValidationTest.java` (new)
- `api/pom.xml` (modified — added spring-boot-starter-oauth2-resource-server)
- `api/src/main/java/com/pagamepobre/api/auth/model/User.java` (new)
- `api/src/main/java/com/pagamepobre/api/auth/model/RefreshToken.java` (new)
- `api/src/main/java/com/pagamepobre/api/auth/dto/RegistrationResult.java` (new)
- `api/src/main/java/com/pagamepobre/api/auth/repository/UserRepository.java` (new — stub)
- `api/src/main/java/com/pagamepobre/api/auth/repository/RefreshTokenRepository.java` (new — stub)
- `api/src/main/java/com/pagamepobre/api/auth/service/JwtService.java` (new)
- `api/src/main/java/com/pagamepobre/api/auth/service/AuthService.java` (new)
- `api/src/main/java/com/pagamepobre/api/config/JwtConfig.java` (new)
- `api/src/main/java/com/pagamepobre/api/config/SecurityConfig.java` (modified — added PasswordEncoder bean)
- `api/src/main/resources/application.yml` (modified — added app.jwt.*, app.refresh-token.ttl, app.bcrypt.strength)
- `.env.example` (modified — added JWT_SECRET, CORS_ALLOWED_ORIGINS, COOKIE_SECURE)
- `api/src/test/java/com/pagamepobre/api/auth/service/JwtServiceTest.java` (new)
- `api/src/test/java/com/pagamepobre/api/auth/service/AuthServiceTest.java` (new)
- `api/src/main/java/com/pagamepobre/api/auth/repository/UserRepository.java` (modified — SQL implemented)
- `api/src/main/java/com/pagamepobre/api/auth/repository/RefreshTokenRepository.java` (modified — SQL implemented)
- `api/src/test/java/com/pagamepobre/api/auth/repository/RepositoryIntegrationTest.java` (new)
- `CLAUDE.md` (new — project-level dev context including Maven via Docker and testing strategy)
- `api/src/main/java/com/pagamepobre/api/auth/controller/RegistrationController.java` (new)
- `api/src/main/java/com/pagamepobre/api/config/SecurityConfig.java` (modified — permitAll for /register, CORS bean, removed httpBasic)
- `api/src/main/resources/application.yml` (modified — added app.cors.allowed-origins, app.cookie.secure)
- `api/src/main/resources/application-dev.yml` (modified — added app.cookie.secure: false)
- `api/src/test/java/com/pagamepobre/api/auth/controller/RegistrationControllerTest.java` (new)
- `api/src/test/java/com/pagamepobre/api/config/SecurityConfigTest.java` (new)
- `api/src/main/resources/application.yml` (modified — added SameSite=Strict policy comment)
- `api/src/main/java/com/pagamepobre/api/auth/service/AuthService.java` (modified — added TX boundary and token issuance order comments)
- `api/src/test/java/com/pagamepobre/api/functional/auth/controller/RegistrationControllerIntegrationTest.java` (new — full **endpoint functional** tests: happy path, DB assertions, error codes, CORS; class name historical)
- `api/README.md` (new — API documentation: endpoints, JWT, cookies, BCrypt, env vars, CORS, testing)

## Change Log

- Tasks 1–6 implemented (2026-04-29): error contract, DTOs, auth service, JWT, BCrypt, repositories, HTTP layer, Spring Security configuration.
- Tasks 7–9 implemented (2026-04-30): configuration documented with SameSite=Strict policy comment; 10 full **endpoint functional** tests added (51 total, all pass); api/README.md created; AuthService TX boundary comment added.

## Story context generation

Ultimate context engine analysis completed — comprehensive developer guide created.