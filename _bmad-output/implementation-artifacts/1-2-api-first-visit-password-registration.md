# Story 1.2-api: First-visit password registration API (`POST /register`)

Status: ready-for-dev

## Story

As an API service,
I want to receive a plaintext password on first-visit `POST /api/v1/register` and issue a logical `userId`, hashed password, and tokens,
So that the web client can establish a new authenticated session without email (FR1, FR2; **backend foundation for 1.2-web**).

## Acceptance Criteria

1. **Given** a clean `POST /api/v1/register` endpoint with **no `userId` in the request body**,
  **When** the client sends `**{ "password": "<plaintext>" }`** only,
   **Then** the API creates **exactly one** `users` row (new UUID), persists **only** a slow password hash using **Spring Security `DelegatingPasswordEncoder`** with `**BCryptPasswordEncoder**` as the active delegate (hashes stored with `**{bcrypt}**` prefix per Spring convention — satisfies the **bcrypt** option in [Source: `docs/user-identification.md` — Password storage]), returns `**userId`** and `**accessToken`** in the **JSON body**, and sets the **opaque refresh token** via `**Set-Cookie`** as an **HttpOnly** cookie per [Source: `docs/user-identification.md` — Session transport]. The **success response** must be built with Spring `**ResponseEntity`** plus `**ResponseCookie`** (see Dev Notes) so the **generated `userId`** and the refresh cookie are issued from the **same** controller response (no ad-hoc header string concatenation).
2. **And** the **access token** is a **signed JWT** with **TTL 15 minutes** (document in OpenAPI/README), `**sub`** (or agreed claim) = returned `userId` (UUID string), issued with a server secret from **environment** (NFR-S2). The **refresh token** is **cryptographically random**, stored **only as a hash** in `refresh_tokens` with lifecycle fields consistent with Story 1.1's migration and [Source: `docs/user-identification.md` — Refresh token rotation] (initial issuance establishes the first row in the rotation chain).
3. **And** **OpenAPI 3** documents `POST /api/v1/register` (request/response schemas, cookie name and flags for dev vs prod including `**SameSite=Strict`**, JWT response fields). Non-2xx responses use `**{ "code": "<STABLE>", "message": "<human text>", "details": …optional }`** per [Source: `architecture.md` — Format patterns / Errors].
4. **And** **NFR-S6 / uniform auth failure discipline for this endpoint:** Document in OpenAPI the **future** returning-user body `**{ "userId", "password" }`** on the **same** path (implemented in Story 1.4). **For this story scope**, only the **first-visit** branch is implemented: if the client sends `**userId` in the JSON body** (non-null string), respond with `**400 Bad Request`** and a **stable** `code` (e.g. `REGISTER_USER_ID_NOT_ALLOWED`) and **English-safe** `message` **text key** — this is **not** a credential check; it prevents accidental use of the wrong client path **without** probing user existence. **Password** must be **8–64 characters** inclusive (Jakarta Validation on DTO + OpenAPI). **Password validation failures** (empty, too short, too long) use **distinct** stable `code`s (e.g. `VALIDATION_ERROR` + field details) so they are not confused with auth failures.
5. **And** **Spring Security** allows **unauthenticated** `POST /api/v1/register`; all other `/api/v1/`** routes remain protected as needed (placeholder deny). **CORS** is configured for the **web dev/prod origin** from env (no `Access-Control-Allow-Origin: *` with credentials). Cookie attributes: `**HttpOnly` always**; `**Secure`** in prod profile; `**SameSite=Strict`** **initially** (document in OpenAPI/README). **Future change:** if same-site flows require it (e.g. top-level navigations from external origins), the product may **downgrade to `Lax`** — call that out as a deliberate policy change, not an implementation default for 1.2-api.
6. **And** **Secrets hygiene (NFR-S2):** No JWT signing secret, optional password **pepper** (if introduced later), or cookie encryption keys in git — only `.env.example` keys documented. **Structured logs:** never log password, refresh token plaintext, or JWT — [Source: `architecture.md` — Logging].
7. **And** **HTTP response format:** `201 Created` with JSON body containing `userId` and `accessToken`, returned as `**ResponseEntity<RegisterResponse>`** with the refresh token attached via `**ResponseCookie`** on `**HttpHeaders.SET_COOKIE**` (same response object). Set-Cookie establishes refresh on the client origin with `**SameSite=Strict**` (plus other flags per AC #5). Error responses use the stable code + message pattern.

## Tasks / Subtasks

- **OpenAPI + error contract** (AC: #3, #4)
  - Add OpenAPI (prefer **springdoc-openapi** for Boot 4 if compatible, else static `openapi.yaml` under `api/src/main/resources/static` or `docs/` with CI check — justify choice in README). List `**POST /api/v1/register`**, success schema (`userId`, `accessToken`), error schema, cookie response description.
  - Global `@ControllerAdvice` (or WebMvc equivalent) mapping validation and business errors to `**{ code, message, details? }`** with stable `code` enums/constants in one Java type or package.
  - Document error `code` values: `VALIDATION_ERROR`, `REGISTER_USER_ID_NOT_ALLOWED`, and any others for this scope.
- **DTOs and validation** (AC: #1, #4)
  - `RegisterRequest` DTO with `**password`** field only; Jakarta Validation: `@NotBlank`, `@Size(min=8, max=64)` — document **8–64** characters in OpenAPI (product choice for this story).
  - `RegisterResponse` DTO with `**userId`** (UUID string) and `**accessToken`** (JWT string).
  - `ApiErrorResponse` DTO with `**code**`, `**message**`, optional `**details**` (for validation errors, include per-field issues).
  - Validator/guard: reject requests that include `**userId**` in body with stable `code` per AC #4.
- **Auth service + JWT + password hashing** (AC: #1, #2)
  - `JwtService`: generate signed JWT access token (algorithm: RS256 or HS256 — document choice; use env secret; TTL **15 minutes** from `application.yml` (or a single property wired from config, not scattered literals).
  - `**PasswordEncoder` bean** (Spring Security): use `**DelegatingPasswordEncoder`** with `**BCryptPasswordEncoder`** — e.g. `**PasswordEncoderFactories.createDelegatingPasswordEncoder()`** or an explicit equivalent — so stored values carry `**{bcrypt}**` and future encoders can be added without breaking verification. Inject into auth flow (thin `PasswordHashingService` wrapper optional); never store plaintext.
  - `AuthService` `**@Transactional**`: (1) validate password; (2) generate `UUID` for user; (3) hash password; (4) **insert** `users`; (5) generate opaque refresh token (secure RNG, e.g. `SecureRandom`); (6) hash refresh token; (7) **insert** `refresh_tokens` linked to `user_id`; (8) return response DTO with `userId` and JWT. All DB operations in one TX.
- **Repositories** (AC: #1, #2)
  - `UserRepository` using `**NamedParameterJdbcTemplate`** only: `insert(userId, passwordHash, createdAt)` → `users` table. Query method: `findByIdForAuth(userId)` returning hashed password + any auth-needed fields.
  - `RefreshTokenRepository` using `**NamedParameterJdbcTemplate`**: `insert(userId, tokenHash, createdAt, expiresAt, …)` → `refresh_tokens` table. Include fields for rotation tracking per [Source: `docs/user-identification.md` — Refresh token rotation] (e.g. `familyId`, `revokedAt` — exact schema from Story 1.1; implement if columns exist, else `null`/omit).
  - **No JPA, Hibernate, or Spring Data JPA** — [Source: `architecture.md` — API layering].
- **HTTP layer** (AC: #1, #5, #7)
  - `RegistrationController` class.
  - `POST /api/v1/register` endpoint: accepts `RegisterRequest`, calls `AuthService.registerNewUser()`, returns `**ResponseEntity<RegisterResponse>`** with status `**201 Created`**. Build a `**ResponseCookie**` for the refresh token (name e.g. `refresh_token`, `HttpOnly`, `Secure` when prod/config says so, `**sameSite("Strict")**`, `path`, `maxAge`/expiry aligned with refresh TTL) and add it via `**HttpHeaders.SET_COOKIE**` on that `**ResponseEntity**`. The JSON body must include the `**userId**` produced for this registration (same UUID the service persisted). Do **not** hand-roll raw `Set-Cookie` strings; use `**ResponseCookie.from(...).build()`** (or the builder API) so attributes stay correct and evolvable.
  - Global exception handler maps `PasswordValidationException`, `UserCreationException`, `IllegalArgumentException` (for userId-in-body check) to `ApiErrorResponse` with stable codes.
- **Spring Security configuration** (AC: #5)
  - `SecurityFilterChain` bean: **permitAll** for `POST /api/v1/register` and OpenAPI endpoints (`/v3/api-docs/`**, `/swagger-ui/`** if springdoc used).
  - Authenticated routes (if any exist yet) use placeholder.
  - CORS configuration: allowed origins from env (`API_ALLOWED_ORIGINS` or similar); credentials support.
- **Configuration & secrets** (AC: #6)
  - `application.yml`: JWT secret placeholder reference, **access token TTL 15 minutes**, **BCrypt strength** (e.g. 10–12 — chosen value documented in README), password validation bounds aligned with DTO (**min 8, max 64**), CORS origins, cookie secure flag per profile; **default `SameSite` to `Strict`** (optional property if you read it from config — if absent, code still uses `Strict`). Document that `**Lax**` is reserved for a **future** policy change if product needs it.
  - `application-dev.yml`: override `secure: false` for local testing (SameSite still **Strict** unless you later introduce a dev-only override with explicit warning in README).
  - Extend `.env.example`: `JWT_SECRET`, `CORS_ALLOWED_ORIGINS`, `COOKIE_SECURE` (and optionally `COOKIE_SAME_SITE` only if you truly externalize it — default story expectation is **Strict** without env ambiguity). **Do not** put access-token TTL or BCrypt strength in `.env` for this story — they live in `application.yml`.
  - **Never commit real secrets** — only document env vars in example.
- **Integration tests** (AC: #1–#4)
  - **Testcontainers PostgreSQL** setup: migrate Flyway, start embedded DB for test.
  - **Happy path test:** `POST /register` with valid password → assert `201`, JSON body has UUID-shaped `userId` and non-empty JWT `accessToken`, `Set-Cookie` present with `**SameSite=Strict`** (and expected refresh cookie name), **one** user row, **one** refresh row.
  - **Password hash test:** assert `users.password_hash` is **not** plaintext (expect `**{bcrypt}`**-prefixed encoding from `DelegatingPasswordEncoder`).
  - **Refresh token hash test:** assert `refresh_tokens.token_hash` is **not** plaintext.
  - **userId in body rejection test:** `POST /register` with `{ "userId": "…", "password": "…" }` → assert `400`, stable `code`.
  - **Password validation failure tests:** empty or **fewer than 8** characters → `400`, stable `code`, field detail; **more than 64** characters → same.
  - **CORS test:** cross-origin preflight and actual request with credentials.
- **Documentation** (AC: #3, #5, #6)
  - OpenAPI endpoint shows request/response, error codes, Set-Cookie behavior (**HttpOnly**, **Secure** in prod, `**SameSite=Strict`** for 1.2-api).
  - README section: "First-visit registration — API" explains password requirements (**8–64** characters), **BCrypt cost / strength** (value from `application.yml`), **JWT TTL 15 minutes**, cookie flags (**Strict** now; **Lax** only if we change policy later), `**ResponseEntity` + `ResponseCookie`** pattern for implementers, and environment setup.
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
- **Layering (within the `auth` domain package):** `controller` → `service` → `repository` only; **DTOs** at HTTP boundary; `**@Transactional`** on service method that writes user + refresh row together in one transaction. **Package layout:** vertical slice `**com.pagamepobre.auth.**` (see File structure below); cross-cutting Spring beans stay under `**com.pagamepobre.config.**`.
- **Persistence:** **JDBC via `NamedParameterJdbcTemplate`** only; **Flyway schema** from Story 1.1; no JPA/Hibernate/Spring Data JPA.
- **Naming:** DB `snake_case` (users, refresh_tokens, created_at, token_hash), JSON **camelCase** (`userId`, `accessToken`, `refreshToken` in cookie name; exact names per OpenAPI).
- **Error shape:** `{ "code": "…", "message": "…", "details": … }` — stable codes, no HTTP status code in JSON body.
- **Secrets:** JWT secret, cookie flags from **environment** (`.env`), never hardcoded or committed. **BCrypt strength** stays in **`application.yml`** only (not env) — document the chosen value (e.g. strength **10–12**) and rationale in README.
- **Logs:** Structured JSON (correlationId, path, status); **never** log plaintext passwords, tokens, or hashes.
- **Security posture:** Strong password hashing, uniform auth response semantics (same `400` for "bad password" and "bad userid" in future 1.4), rate limiting prepared via `@RateLimiter` / Spring interceptor (exact implementation in Epic 6 / Story 6.2, but reserve the route in OpenAPI now).

### UX/client alignment

- The **web client (1.2-web)** will call this endpoint with `Content-Type: application/json`, **no `Authorization` header**, **no `credentials: 'include'`** (browser sets cookie automatically on response).
- On `201`: client receives `userId` and `accessToken` (JWT kept in memory, never localStorage).
- HTTP Status **201 Created** signals success clearly.

### Cookie SameSite policy

- **Initial policy (1.2-api):** `**SameSite=Strict`** on the refresh cookie. Strongest default against cross-site cookie sending; aligns with first-party-only refresh use until product proves otherwise.
- **Future policy:** `**Lax`** is **not** the default for this story. If real user journeys (e.g. OAuth return, marketing landing → app) require the refresh cookie on safe top-level GET navigations, treat `**Lax` as an explicit product/config migration** and update OpenAPI, README, and tests together.

### Spring: `ResponseEntity` + `ResponseCookie` for register success

- Use `**org.springframework.http.ResponseCookie`** to build the refresh cookie (typed builder: `httpOnly`, `secure`, `sameSite("Strict")`, `path`, `maxAge`, etc.).
- Return `**ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.SET_COOKIE, refreshCookie.toString()).body(registerResponse)`** (or equivalent `ResponseEntity` factory) so the `**RegisterResponse**` carries the **server-generated `userId`** and JWT **in the same response** as the `Set-Cookie` header. Avoid mixing untyped `HttpServletResponse.addCookie` for this endpoint unless you have a strong reason — `**ResponseEntity`** keeps status, headers, and body in one return path and plays well with tests and filters.
- The service layer can return a small result type (e.g. DTO or record with `userId`, `accessToken`, refresh plaintext value for hashing — **never** put refresh plaintext in the HTTP DTO) if the controller is responsible only for wrapping into `ResponseEntity` + `ResponseCookie`.

### Library and framework requirements


| Area              | Requirement                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                   |
| ----------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **Password hash** | **Chosen:** Spring Security `**DelegatingPasswordEncoder`** + `**BCryptPasswordEncoder`** (see [Password storage](https://docs.spring.io/spring-security/reference/features/authentication/password-storage.html#authentication-password-storage-delegating-password-encoder)). Prefer `**PasswordEncoderFactories.createDelegatingPasswordEncoder()`** unless you need a custom delegate map. Document **BCrypt strength** in README (target roughly **~100–250 ms** per hash on prod-like CPU). Product doc still lists Argon2id as preferred globally; this story uses **bcrypt** for first-class Spring alignment and fewer moving parts. |
| **JWT**           | **Spring Security OAuth2** only — **no jjwt** (minimize extra deps). **Issue** access tokens with `**JwtEncoder`** / `**NimbusJwtEncoder`** (`spring-security-oauth2-jose`, pulled in with `**spring-boot-starter-oauth2-resource-server`**). **Validate** JWTs on protected routes per [Spring Security — OAuth 2.0 Resource Server JWT](https://docs.spring.io/spring-security/reference/servlet/oauth2/resource-server/jwt.html). Signed JWT, **TTL 15 minutes** from `application.yml`; signing key/secret from env; claim set: `{ sub: userId, iat, exp }` at minimum.                                                                                        |
| **Refresh token** | Opaque random (java.security.SecureRandom), stored as hash (SHA-256 or similar per Story 1.1 choice for `token_hash` uniqueness).                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                             |
| **Validation**    | Jakarta Validation (javax.validation:jakarta.validation-api) on `RegisterRequest` DTO.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                        |
| **OpenAPI**       | **springdoc-openapi-starter-webmvc-ui** (if compatible with Boot 4.0.x) **or** static YAML file under `src/main/resources/static/docs/` with CI artifact check.                                                                                                                                                                                                                                                                                                                                                                                                                                                                               |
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
└── src/test/java/com/pagamepobre/
    └── auth/
        └── controller/
            └── RegistrationControllerIntegrationTest.java
```

### Testing requirements

- **Required:** Integration tests (Testcontainers PostgreSQL) for all acceptance criteria (see Tasks).
- **Manual:** `curl -X POST http://localhost:8080/api/v1/register -H "Content-Type: application/json" -d '{"password":"Test1234!"}'` → verify `201`, `userId`, `accessToken`, `Set-Cookie`.

### Previous story intelligence (Story 1.1)

- **Schema:** Story 1.1 delivered:
  - `users(id uuid PK, password_hash text, created_at timestamp, …)`
  - `refresh_tokens(user_id uuid FK, token_hash text UNIQUE, created_at, expires_at, …)` with fields for rotation
  - **No changes needed to schema for 1.2-api** unless you discover missing columns; if so, add **V2__….sql** with rationale.
- **Docker-only, non-root, Compose, Actuator:** unchanged — verify 1.1 artifacts still work.
- **No automated tests in 1.1** — 1.2-api **starts Testcontainers** testing pattern.

### Git intelligence

No git history was assumed at story creation; keep `.env` untracked. Use conventional commits (e.g., `feat(auth): first-visit registration endpoint`).

### Latest technical information

- **Spring Boot 4.0.x** + **Spring Security 7**: Use current migration guides for security config — [Spring Boot 4.0 Migration Guide](https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.0-Migration-Guide).
- **BCrypt (DelegatingPasswordEncoder):** Tune **strength** so `encode()` runs about **~100–250 ms** on your target container CPU; document in README for ops repeatability. Spring’s delegating encoder keeps `**{bcrypt}`** in the stored string for forward-compatible verification.
- **JWT (Spring Security / Nimbus):** Prefer **HS256** for simplicity (single secret) if no key rotation; document algorithm in OpenAPI. Rely on Spring’s `**JwtEncoder` / `JwtDecoder`** configuration rather than a standalone JWT library.

### Project context reference

No `project-context.md` was present in the repository at story generation time.

## Dev Agent Record

### Agent Model Used

Unspecified — fill when implementing.

### Debug Log References

### Completion Notes List

### File List

## Story context generation

Ultimate context engine analysis completed — comprehensive developer guide created.