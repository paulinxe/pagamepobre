# Story 1.3-api: `POST /api/v1/refresh` with refresh-token rotation

Status: done



## Story

As an API service,
I want to validate the HttpOnly refresh cookie, rotate the stored refresh token, and issue a new short-lived access token,
So that the PWA can restore sessions on reload without re-entering a password when the refresh credential is still valid (FR2).

## Split note

- **This file** owns **contract + Spring implementation + DB rotation + API tests** for refresh only.
- **PWA work** (`http.ts`, `AuthProvider` bootstrap, router gate) lives in `**1-3-web-silent-refresh-for-a-valid-session.md`**.
- **Order:** Ship **1.3-api** first and **1.3-web** later.

## Acceptance Criteria

1. **Given** a request to `**POST /api/v1/refresh`** with `**Content-Type: application/json**`, body `**{}**`, and a **valid** refresh cookie (name and attributes consistent with `POST /api/v1/register` from Story 1.2-api),
  **When** the refresh token hashes to an active, non-revoked row in `refresh_tokens` for a known `user_id`,
   **Then** the API responds `**200 OK`** with JSON `**{ "accessToken": "<jwt>" }**` where the JWT matches 1.2-api rules (**TTL 15 minutes**, `sub` = that user's UUID string, same signing approach as register).
2. **And** the `**200`** response includes `**Set-Cookie**` with a **new** HttpOnly refresh cookie; the **previous** refresh row for that rotation chain is **invalidated** (revoked or superseded) per [Source: `docs/user-identification.md` — Refresh token rotation].
3. **And** when the cookie is **missing, unknown, expired, or already revoked**, the API responds `**401 Unauthorized`** with JSON `**{ "code": "<STABLE>", "message": "…", "details"? }**`; document all refresh-specific `code` values in README (e.g. one umbrella `REFRESH_TOKEN_INVALID` is acceptable if messages stay generic — **no** leakage whether row existed vs wrong hash).
4. **And** **reuse / theft:** if a **superseded or revoked** refresh token is presented again, **revoke the token family** (or equivalent using `refresh_tokens` columns from Story 1.1) and return **401** with a stable `code`; document the policy in README.
5. **And** **README** documents `**POST /api/v1/refresh`** only for this story's **new** surface (register remains documented from 1.2-api): request body, `200` schema, `401` schema, `**Set-Cookie`** on success, cookie flags (**HttpOnly**, **Secure** in prod, **SameSite** per current product default from 1.2-api), and CORS note for credentialed calls.
6. **And** **Spring Security** exposes `**POST /api/v1/refresh`** as `**permitAll**` at the filter-chain level; **authentication** is performed **inside** application code from the cookie (this path **must not** require `Authorization: Bearer`). Other `/api/v1/`** routes keep existing JWT expectations from 1.2-api.
7. **And** **structured logs** never include refresh plaintext, JWT strings, or raw `Set-Cookie` values — [Source: `architecture.md` — Logging].
8. **And** **functional (endpoint) tests** (real PostgreSQL + full HTTP cycle, same pattern as 1.2-api — shared dev/Compose DB): (a) happy path via register (or SQL fixture) → `POST /refresh` with cookie jar → `200`, non-empty `accessToken`, new `Set-Cookie`, DB shows rotation; (b) **second** request with the **first** (stale) refresh cookie → `401` and documented family-revocation side effect; (c) no cookie → `401`.

## Tasks / Subtasks

- [x] **README** (AC: #5): operation, schemas, error codes, cookie behavior.
- [x] **DTOs**: `RefreshResponse` (`accessToken`); reuse `ApiErrorResponse`.
- [x] **Controller**: `RefreshController` — `ResponseEntity` + `ResponseCookie` like 1.2-api register [Source: `1-2-api-first-visit-password-registration.md`].
- [x] **Service** `@Transactional`: parse cookie → hash lookup → validate → revoke old / insert new refresh → `JwtService` for new access → return body + cookie.
- [x] **Repository**: extend `RefreshTokenRepository` (`findByTokenHash`, `revokeById`, `revokeFamilyByFamilyId`) — `NamedParameterJdbcTemplate` only.
- [x] **SecurityConfig**: `permitAll` for `/api/v1/refresh`; added `JwtDecoder` + `oauth2ResourceServer` for protected routes; CORS unchanged.
- [x] **Flyway**: no V2 migration needed — V1 schema already has `family_id` and `revoked_at`.
- [x] **Functional (endpoint) tests** (AC: #8).
- [x] **README**: refresh semantics, rotation policy, `curl` cookie-jar example for local dev.

## Dev Notes

### Dependencies

- **Prerequisite:** Story **1.2-api** (`POST /api/v1/register`) issues refresh cookies and `refresh_tokens` rows in the shape this story consumes.
- **Consumer:** Story **1.3-web** calls this endpoint with `credentials: 'include'`.

### Architecture compliance

- Paths under `**/api/v1`**; errors `{ code, message, details? }` — [Source: `architecture.md` — Format patterns].
- `**controller` → `service` → `repository**`; no JPA — [Source: `architecture.md` — API layering].

### File structure (API)

```
api/src/main/java/com/pagamepobre/auth/
├── controller/
│   └── RefreshController.java
├── service/
│   └── AuthService.java   # or RefreshTokenService — keep TX boundaries clear
├── repository/
│   └── RefreshTokenRepository.java
└── dto/
    └── RefreshResponse.java
```

### Testing

- **Mandatory:** Implement every scenario in AC #8 as endpoint tests against the shared dev database (full HTTP cycle).
- **Manual:** `curl` with `-c` / `-b` against local API after register.

### Previous story intelligence

- Reuse **JwtService** / cookie naming / `ResponseCookie` builder from **1.2-api** story; never log secrets.

### Latest technical information

- **Spring Security 7 / Boot 4:** ensure JWT filter or authorization rules do not block `POST /api/v1/refresh` before controller runs; use explicit `requestMatchers` + `permitAll` ordering per current docs.

## Dev Agent Record

### Agent Model Used

claude-sonnet-4-6

### Debug Log References

- Theft-detection revocation was silently rolled back because `@Transactional` rolls back on unchecked exceptions. Fixed with `@Transactional(noRollbackFor = RefreshTokenInvalidException.class)` so family revocations always persist even when returning a 401.

### Completion Notes List

- Implemented `POST /api/v1/refresh` with token rotation and RFC 6819 §5.2.2 family revocation.
- Repository extended with `findByTokenHash` (any status, for theft detection), `revokeById`, and `revokeFamilyByFamilyId` — all using `NamedParameterJdbcTemplate`.
- `AuthService.refresh()` handles four cases: missing cookie → 401, unknown token → 401, revoked token → family revoke + 401, expired token → revoke + 401, valid token → rotate + 200.
- `JwtDecoder` bean added to `JwtConfig`; `SecurityConfig` wired `oauth2ResourceServer` so protected routes return 401 (not 403). Updated existing registration test that expected 403.
- No Flyway migration: V1 schema already contains `family_id` and `revoked_at`.
- All 47 tests pass (13 registration + 3 refresh + existing unit tests).

### File List

- `api/src/main/java/com/pagamepobre/api/auth/controller/RefreshController.java` (new)
- `api/src/main/java/com/pagamepobre/api/auth/dto/RefreshResponse.java` (new)
- `api/src/main/java/com/pagamepobre/api/auth/dto/RefreshResult.java` (new)
- `api/src/main/java/com/pagamepobre/api/auth/exception/RefreshTokenInvalidException.java` (new)
- `api/src/main/java/com/pagamepobre/api/auth/dto/ApiErrorCode.java` (modified — added `REFRESH_TOKEN_INVALID`)
- `api/src/main/java/com/pagamepobre/api/auth/repository/RefreshTokenRepository.java` (modified — added `findByTokenHash`, `revokeById`, `revokeFamilyByFamilyId`)
- `api/src/main/java/com/pagamepobre/api/auth/service/AuthService.java` (modified — added `refresh()`)
- `api/src/main/java/com/pagamepobre/api/config/GlobalExceptionHandler.java` (modified — added `RefreshTokenInvalidException` handler)
- `api/src/main/java/com/pagamepobre/api/config/SecurityConfig.java` (modified — `permitAll` for refresh + `oauth2ResourceServer`)
- `api/src/main/java/com/pagamepobre/api/config/JwtConfig.java` (modified — added `JwtDecoder` bean)
- `api/src/test/java/com/pagamepobre/api/functional/auth/controller/RefreshControllerTest.java` (new)
- `api/src/test/java/com/pagamepobre/api/functional/auth/controller/RegistrationControllerTest.java` (modified — 403→401 on unknown route)
- `api/README.md` (modified — added refresh endpoint documentation)

## Change Log

- 2026-05-01: Implemented story 1.3-api — `POST /api/v1/refresh` with token rotation, theft detection (family revocation), JWT ResourceServer for protected routes, and 3 endpoint tests.

## Story context generation

Split from combined 1.3 story — API slice only; `ready-for-dev`.
