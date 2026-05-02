# Story 1.4-api: Returning-user `POST /api/v1/register` (`{ userId, password }`)

Status: done

## Story

As an API service,
I want to accept `{ userId, password }` on the existing registration path and re-issue access + refresh credentials for that logical user only,
So that a returning visitor never gets a second UUID when their refresh session is dead (FR3, FR2; [Source: `docs/user-identification.md` — Session dead: re-authentication]).

## Split note

- **This file** owns **contract + Spring implementation + DB semantics + API tests** for the **returning-user** branch of `**POST /api/v1/register`**.
- **PWA** (“Volver a entrar” UI, routing, client calls) lives in `**1-4-web-returning-user-password-re-authentication-no-duplicate-identity.md`**.
- **Order:** Ship **1.4-api** first, then **1.4-web**.

## Acceptance Criteria

1. **Given** a JSON body `**{ "userId": "<uuid>", "password": "<plaintext>" }`** on `**POST /api/v1/register`** where `**userId`** is a syntactically valid UUID string and `**password**` satisfies the same **8–64** character rules as Story 1.2-api,
  **When** a row exists in `**users`** for that id and `**PasswordEncoder.matches**` succeeds for the stored hash,
   **Then** the API responds `**200 OK`** (not `201`) with JSON `**{ "userId": "<same uuid>", "accessToken": "<jwt>" }`** using the **same** JWT rules as 1.2-api (**TTL 15 minutes**, `sub` = that user’s UUID), and attaches a **new** HttpOnly refresh `**Set-Cookie`** consistent with 1.2-api / 1.3-api cookie naming and flags.
2. **And** the handler **must not** `INSERT` into `**users`** for this branch; the UUID in the response is always the loaded row’s id ([Source: `docs/user-identification.md` — step 11]).
3. **And** before issuing the new refresh credential, **revoke or supersede all still-active refresh-token rows** for that `user_id` (same theft/rotation hygiene as a fresh login; align with `refresh_tokens` columns from Story 1.1 and rotation notes in 1.3-api) so stale cookies cannot refresh after password re-entry.
4. **And** **uniform failure (NFR-S6 / [Source: `docs/user-identification.md` — Information leakage and semantics]):** if the UUID is unknown **or** the password does not match **or** the stored user row is unusable for auth, respond with `**400 Bad Request`** and JSON `**{ "code": "<STABLE>", "message": "…", "details"? }**` using **one** stable `code` (e.g. `LOGIN_FAILED`) and a **generic** `message` that does not distinguish unknown user vs wrong password. **No `401`** for this branch unless you reuse a shared wrapper incorrectly — prefer `**400**` as the product doc states for bad pairs.
5. **And** **timing discipline:** implement verification so that invalid UUID format, unknown user, and wrong password all follow a **constant-time** password check pattern (e.g. always run `matches` against a dummy hash when the user row is missing — document the approach in `AuthService` javadoc). Do not branch on different exception messages that leak state.
6. **And** **disambiguation from first visit:** request body `**{ "password" }`** only remains **first visit** → `**201 Created`** as in 1.2-api. Request body with **non-blank** `**userId`** string triggers **returning-user** branch (this story). If the client sends `**userId`** together with a missing/blank password, return `**400**` with validation-stable codes per existing global validation handling.
7. **And** **README** documents both branches on `**POST /api/v1/register`**: first-visit (`201`, password-only schema) and returning-user (`200`, `userId` + `password` schema); lists the new stable error `code` for re-auth failure; notes **no new user** on `200`.
8. **And** **Spring Security** keeps `**POST /api/v1/register`** as `**permitAll**` (unchanged from 1.2-api).
9. **And** **structured logs** never include plaintext password, refresh material, or JWTs — [Source: `architecture.md` — Logging].
10. **And** **functional (endpoint) tests** (real PostgreSQL + full HTTP cycle, same stack as 1.2-api / 1.3-api — dev/Compose DB): (a) register new user via password-only path → then `POST /register` with `{ userId, password }` → `200`, same `userId`, new JWT, `Set-Cookie`, DB shows prior refresh rows revoked/superseded and a new active refresh row; (b) wrong password for real `userId` → `400`, stable `code`; (c) random UUID + arbitrary password meeting length rules → **same** `400` `code` as (b); (d) malformed `userId` (not UUID) → `400` (validation or same umbrella code — **must not** `201` or `200`).

## Tasks / Subtasks

- [x] **DTO / binding**: extend `RegisterRequest` (two explicit DTOs, document in README) so `userId` is optional for first visit, required for returning branch when following the returning-user contract.
- [x] **Controller**: `RegistrationController` — dispatch to `AuthService.registerNewUser` vs `AuthService.reauthenticateReturningUser` (names illustrative).
- [x] **Service** `@Transactional` for returning path: load user by id → verify password (constant-time pattern) → revoke refresh family for user → insert new refresh hash row → build JWT + `ResponseCookie` → return `ResponseEntity.ok(...)`.
- [x] **Repository**: `UserRepository.findByIdForAuth`; `RefreshTokenRepository` methods for “revoke all active for user” + insert (reuse 1.3 patterns).
- [x] **README** (AC #7) + exception handler entries for new codes only if needed.
- [x] **Functional (endpoint) tests** (AC #10) + README subsection “Returning-user re-auth — API”.

## Dev Notes

### Dependencies

- **Prerequisite:** **1.2-api** (register + schema), **1.3-api** (refresh rotation patterns / repository shape).
- **Consumer:** **1.4-web**.

### Architecture compliance

- Path `**POST /api/v1/register`**; errors `{ code, message, details? }` — [Source: `architecture.md` — Format patterns].
- `**controller` → `service` → `repository**`; JDBC only, no JPA.

### File structure (API)

Extend existing `com.pagamepobre.auth` slice from 1.2-api / 1.3-api (`RegistrationController`, `AuthService`, DTOs, repositories).

### Previous story intelligence

- 1.2-api **intentionally rejected** `userId` in body with `REGISTER_USER_ID_NOT_ALLOWED` — replace that behavior for the **valid returning** case only; keep rejecting ambiguous payloads if product requires (e.g. empty UUID string) with validation errors, not auth success.
- Reuse **JwtService**, **ResponseCookie** builder, refresh hashing, and **README** documentation patterns from prior auth stories.

### Latest technical information

- Spring Security password verification: use injected `PasswordEncoder` only; never `String.equals` on hashes.

## Dev Agent Record

### Agent Model Used

claude-sonnet-4-6

### Debug Log References

No blockers. All 25 tests (13 RegistrationControllerTest + 3 RefreshControllerTest + 9 ReAuthControllerTest) passed on first run.

### Completion Notes List

- Implemented `ReAuthService` with constant-time BCrypt pattern: dummy hash pre-encoded at construction time; malformed UUID, unknown user, and wrong password all run `passwordEncoder.matches` before throwing `LoginFailedException`.
- Added `revokeAllActiveForUser(UUID, Instant)` to `RefreshTokenRepository`; re-auth revokes all prior active tokens then inserts a fresh one with a new `family_id`.
- `RegistrationController` dispatches on `userId == null || userId.isBlank()` → first-visit (201); non-blank userId → returning-user (200). Cookie builder extracted to private helper.
- `LoginFailedException` + `LOGIN_FAILED` ApiErrorCode + GlobalExceptionHandler entry added.
- Updated `RegistrationControllerTest.malformed_user_id_returns_400_login_failed` (previously expected `REGISTER_USER_ID_NOT_ALLOWED`; now correctly expects `LOGIN_FAILED` since non-blank userId triggers returning-user branch).
- `ReAuthControllerTest` covers AC #10 a/b/c/d plus blank-userId first-visit passthrough and blank-password validation.
- README restructured into two clearly-labelled branches.

### File List

- `api/src/main/java/com/pagamepobre/api/auth/exception/LoginFailedException.java` (new)
- `api/src/main/java/com/pagamepobre/api/auth/service/ReAuthService.java` (new)
- `api/src/test/java/com/pagamepobre/api/functional/auth/controller/ReAuthControllerTest.java` (new)
- `api/src/main/java/com/pagamepobre/api/auth/dto/ApiErrorCode.java` (modified — added LOGIN_FAILED)
- `api/src/main/java/com/pagamepobre/api/auth/repository/RefreshTokenRepository.java` (modified — added revokeAllActiveForUser)
- `api/src/main/java/com/pagamepobre/api/auth/controller/RegistrationController.java` (modified — dispatch + buildResponse helper)
- `api/src/main/java/com/pagamepobre/api/config/GlobalExceptionHandler.java` (modified — LoginFailedException handler)
- `api/src/test/java/com/pagamepobre/api/functional/auth/controller/RegistrationControllerTest.java` (modified — updated malformed UUID test)
- `api/README.md` (modified — two-branch documentation, returning-user subsection)

## Change Log

- 2026-05-02: Implemented returning-user branch of POST /api/v1/register — ReAuthService with constant-time BCrypt, token revocation, LOGIN_FAILED error code, 9 new functional tests, README updated.

## Story context generation

Split from Epic 1 Story 1.4 — API slice only; `ready-for-dev`.