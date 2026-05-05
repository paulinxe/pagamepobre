# Story 2.3-api: Invitation artifact — API (`POST /api/v1/groups/{groupId}/invites`)

Status: done

## Story

As an API service,
I want to generate and persist a cryptographically random invite token for a group (any **approved** participant may request it),
So that the PWA can construct shareable invite URLs and the join flow in Story 2.4 can validate tokens (FR6; backend for **2.3-web**).

## Split note

- **This file** owns the **V3 Flyway migration** (`invite_tokens` table only — **no** `role` on `group_members`; permissions match 2.1-api: all approved members are equal), **`POST /api/v1/groups/{groupId}/invites`** endpoint, and all **API functional (endpoint) tests** for this story.
- **PWA** (`InviteShareActions`, Toast, fallback sheet, locales) lives in `**2-3-web-invitation-artifact-shareable-invite-url.md`** (you may adjust that artifact separately; no `creatorId` from this API).
- **Order:** Ship **2.3-api** first (stable invite endpoint contract required by web).
- **No new tables in V4+** from this story — V3 adds `invite_tokens` only.

## Acceptance Criteria

1. **Given** a valid Bearer token for a user who is an **approved** member of the group,
   **When** I `POST /api/v1/groups/{groupId}/invites`,
   **Then** the API returns `200 OK` with `{ "token": "<url-safe-base64-string>" }` where the token is cryptographically random (≥192 bits of entropy — 24 bytes from `SecureRandom`).

2. **And** calling `POST /api/v1/groups/{groupId}/invites` a second time (by the same or another approved member) returns the **same token** (idempotent; the existing token is returned, no new token is generated).

3. **And** `403 FORBIDDEN` with `{ "code": "FORBIDDEN", "message": "..." }` is returned when the authenticated user is **not** an approved member of the group (includes non-members and members with `status != 'approved'`; group existence is not revealed to unauthorized callers — same pattern as other group-scoped endpoints).

4. **And** `401 UNAUTHORIZED` is returned when Bearer is missing or invalid.

5. **And** `POST /api/v1/groups/{groupId}/invites` participates in rate limiting (write-operation policy; add `// TODO(story-6.2): rate limit` at the endpoint if rate-limit infrastructure is not yet implemented).

6. **And** a **Flyway V3 migration** (`V3__add_invite_tokens.sql`) creates the `invite_tokens` table (see schema in Dev Notes). **Do not** add a `role` column to `group_members` — there is no creator/member role distinction in the schema (see 2.1-api).

7. **And** the endpoint is documented in README: `200` response with `InviteResponse` (`token: string`), `401 UNAUTHORIZED`, `403 FORBIDDEN`.

8. **And** `GET /api/v1/groups/{groupId}` response shape is **unchanged** from 2.1-api (`GroupResponse`: `id`, `name`, `createdAt` only).

## Tasks / Subtasks

- [x] **Flyway: V3__add_invite_tokens.sql** (AC: #6)
  - Create `invite_tokens` table (see schema in Dev Notes)

- [x] **New model: `InviteToken`** (AC: #1)
  - `model/InviteToken.java`: `UUID id`, `UUID groupId`, `String token`, `Instant createdAt`

- [x] **New repository: `InviteTokenRepository`** (AC: #1, #2)
  - `repository/InviteTokenRepository.java` using `NamedParameterJdbcTemplate`
  - `findTokenByGroupId(UUID groupId) → Optional<String>` — returns the raw token string
  - `save(UUID groupId, String token) → void` — INSERT into `invite_tokens`
  - `saveOrGet(UUID groupId, String token) → String` — atomic `INSERT ... ON CONFLICT RETURNING` to eliminate the read-then-write race condition

- [x] **Invite authorization: reuse approved membership** (AC: #3)
  - Use the same "approved member" predicate as `GET /api/v1/groups/{groupId}` (e.g. existing `groupRepository.isMember` / equivalent that requires `status = 'approved'`). **Do not** add `isCreator` or `role`-based checks.

- [x] **New service: `InviteService`** (AC: #1, #2, #3)
  - `service/InviteService.java`:
    ```
    getOrCreateToken(UUID groupId, UUID requesterId) → String
    ```
  - If the user is not an approved member of the group → throw `ForbiddenException` (403)
  - Generate token and call `inviteTokenRepository.saveOrGet(groupId, token)` — atomic insert-or-return via `ON CONFLICT`
  - No `@Transactional` required (atomic `INSERT ... ON CONFLICT RETURNING` handles concurrency at the DB level)

- [x] **New DTO: `InviteResponse`** (AC: #1)
  - `dto/InviteResponse.java`: `String token`

- [x] **Update `GroupController`** (AC: #1, #3, #4, #5)
  - Add `POST /api/v1/groups/{groupId}/invites` handler: resolve `requesterId` from JWT, call `inviteService.getOrCreateToken(groupId, requesterId)`, return `ResponseEntity.ok(new InviteResponse(token))`
  - Leave `GET /api/v1/groups/{groupId}` on existing `GroupResponse` / `GetGroup` — no new fields

- [x] **Exception handling** (AC: #3)
  - If `ForbiddenException` is not already mapped in `GlobalExceptionHandler` → add `403 FORBIDDEN` case with `{ "code": "FORBIDDEN", "message": "..." }`
  - Do **not** create a duplicate exception handler class

- [x] **README** (AC: #7, #8)
  - Document `POST /api/v1/groups/{groupId}/invites`: `200 InviteResponse`, `401`, `403`
  - Document invite URL construction in README: `{appBaseUrl}/join/{token}` (the client constructs the full URL using its own origin)
  - Confirm `GET /api/v1/groups/{groupId}` still documents `GroupResponse` only (no `creatorId`)

- [x] **API functional (endpoint) tests** (AC: #1–#6)
  - Shared dev PostgreSQL (Compose — same DB you use for manual checks; follow 2.2-api endpoint test pattern):
    1. Approved member A calls `POST /api/v1/groups/{groupId}/invites` → `200` with non-empty token (≥22 chars)
    2. Member A calls it again → `200` with **same token** (idempotent)
    3. Approved member B calls invite → `200` with **same token** as A
    4. Non-member calls invite → `403`
    5. `POST` without Bearer → `401`
    6. Verify token uses URL-safe characters only (A-Za-z0-9-_) **and** a row exists in `invite_tokens` after the first successful invite

## Dev Notes

### Flyway V3 migration — full SQL

```sql
-- invite_tokens only (no role column on group_members)
CREATE TABLE invite_tokens (
  id         UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
  group_id   UUID        NOT NULL REFERENCES groups(id) ON DELETE CASCADE,
  token      VARCHAR(64) NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  CONSTRAINT uq_invite_tokens_group  UNIQUE (group_id),
  CONSTRAINT uq_invite_tokens_token  UNIQUE (token)
);
```

**Design notes:**
- `UNIQUE (group_id)` enforces one invite per group in v1. Future revocation/rotation would require removing this constraint.
- `UNIQUE (token)` ensures global token uniqueness — essential for security (two groups cannot accidentally share a token).
- `ON DELETE CASCADE` on `invite_tokens.group_id`: if a group is deleted, its invite token is deleted automatically.

### Token generation — Java pattern

```java
import java.security.SecureRandom;
import java.util.Base64;

private static final SecureRandom SECURE_RANDOM = new SecureRandom();

private String generateToken() {
    byte[] bytes = new byte[24]; // 192 bits of entropy
    SECURE_RANDOM.nextBytes(bytes);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    // Result: exactly 32 URL-safe chars (A-Za-z0-9-_), no padding
}
```

Use a static `SecureRandom` instance — it is thread-safe and expensive to initialize. Do **not** create a new instance per call.

### Invite URL format (documented in README, constructed by client)

The API returns only the **raw token** in `{ "token": "..." }`. The PWA constructs the full URL as:
```
window.location.origin + '/join/' + token
```
e.g. `http://localhost:5173/join/Abc123...` in dev, or `https://app.pagamepobre.com/join/Abc123...` in prod.

This avoids configuring `app.base-url` in the API — the client always knows its own origin. Document this construction formula in README for `POST /api/v1/groups/{groupId}/invites`.

### Authorization pattern for invite endpoint

Follow the 2.1-api precedent (403-before-404) for group-scoped endpoints. For the invite endpoint, use the **same approved-membership check** as `GET /api/v1/groups/{groupId}`:

```
isApprovedMember(groupId, requesterId) → false → 403 FORBIDDEN
// false covers non-members, pending-only members, and unknown groupId — hides existence where applicable
```

Any approved participant may mint or read the group’s invite token; there is **no** creator-only gate.

### GroupMember model

Do **not** add a `role` field to `GroupMember` for this story. `group_members` stays as defined in 2.1-api (`V2__create_groups_and_members.sql`). `CreateGroup` does not need changes for roles.

### Architecture compliance

- `controller → service → repository` only; SQL stays in `repository/`
- `InviteService` does **not** need `@Transactional` (`InviteTokenRepository.saveOrGet()` uses `INSERT ... ON CONFLICT RETURNING` to atomically insert or return the existing token, eliminating the read-then-write race condition)
- `NamedParameterJdbcTemplate` in all repository methods
- `InviteResponse` is a `dto` class — never return `model` types from controller

### Previous story intelligence

- `GroupController.java` has `POST /api/v1/groups` and `GET /api/v1/groups/{groupId}` from 2.1-api. Add the new `POST /{groupId}/invites` mapping to the **same controller class**.
- `GroupRepository.java` has `create`, `addMember`, `findById`, `isMember` from 2.1-api. Reuse existing membership checks for invites; do **not** restructure or rename existing methods unnecessarily.
- `GlobalExceptionHandler` (from Epic 1) handles `401`. **Verify** it has or add a `ForbiddenException → 403` mapping before implementing the invite endpoint.
- `GroupResponse.java` stays as-is for both list and detail `GET` — this story does **not** introduce `GroupDetailResponse`.

### Git intelligence

- Commit pattern: `2-3-api` prefix for backend-only commits (following `2-2-api` precedent).

### References

- [Source: `_bmad-output/planning-artifacts/epics.md` — Epic 2 Story 2.3]
- [Source: `_bmad-output/planning-artifacts/architecture.md` — Layering, Naming patterns, Data architecture]
- [Source: `_bmad-output/planning-artifacts/prd.md` — FR6]
- [Source: `_bmad-output/implementation-artifacts/2-1-api-create-a-named-group.md` — GroupRepository, GroupMember model, GroupController, JWT extraction, authorization pattern, no role column]
- [Source: `_bmad-output/implementation-artifacts/2-2-api-home-group-list-and-empty-state-entry-points.md` — findAllByUserId pattern, GroupResponse reuse]

## Dev Agent Record

### Agent Model Used

kimi-k2.6

### Debug Log References

- TRUNCATE order fix: other test classes (`ReAuthControllerTest`, `RefreshControllerTest`, `RegistrationControllerTest`) needed `invite_tokens` added to their `@BeforeEach` truncate statements because `invite_tokens` references `groups` via FK.

### Completion Notes List

- Implemented `POST /api/v1/groups/{groupId}/invites` endpoint following controller → service → repository architecture.
- Token generation uses static `SecureRandom` + Base64URL without padding, producing exactly 32 URL-safe characters from 24 bytes (192 bits entropy).
- `InviteTokenRepository.saveOrGet()` uses PostgreSQL `INSERT ... ON CONFLICT (group_id) DO UPDATE SET token = invite_tokens.token RETURNING token` to atomically insert or return the existing token, eliminating the read-then-write race condition between concurrent callers.
- Authorization reuses existing `GroupRepository.isMember()` which requires `status = 'approved'`.
- Created custom `ForbiddenException` and mapped it in `GlobalExceptionHandler`; existing `AccessDeniedException` handler preserved.
- All 43 tests pass (19 group tests including 6 new invite tests, plus 24 auth tests).

### File List

- `api/src/main/resources/db/migration/V3__add_invite_tokens.sql`
- `api/src/main/java/com/pagamepobre/api/group/model/InviteToken.java`
- `api/src/main/java/com/pagamepobre/api/group/repository/InviteTokenRepository.java`
- `api/src/main/java/com/pagamepobre/api/group/service/InviteService.java`
- `api/src/main/java/com/pagamepobre/api/group/dto/InviteResponse.java`
- `api/src/main/java/com/pagamepobre/api/group/controller/GroupController.java`
- `api/src/main/java/com/pagamepobre/api/exception/ForbiddenException.java`
- `api/src/main/java/com/pagamepobre/api/config/GlobalExceptionHandler.java`
- `api/README.md`
- `api/src/test/java/com/pagamepobre/api/functional/group/controller/GroupControllerTest.java`
- `api/src/test/java/com/pagamepobre/api/functional/auth/controller/ReAuthControllerTest.java`
- `api/src/test/java/com/pagamepobre/api/functional/auth/controller/RefreshControllerTest.java`
- `api/src/test/java/com/pagamepobre/api/functional/auth/controller/RegistrationControllerTest.java`

### Change Log

- 2026-05-05: Flyway V3 migration created (`invite_tokens` table)
- 2026-05-05: Added `InviteToken` model, `InviteTokenRepository`, `InviteService`, `InviteResponse`
- 2026-05-05: Added `POST /api/v1/groups/{groupId}/invites` endpoint to `GroupController`
- 2026-05-05: Added `ForbiddenException` and mapped it in `GlobalExceptionHandler`
- 2026-05-05: Documented invite endpoint in `api/README.md`
- 2026-05-05: Added 6 API functional tests for invite endpoint; fixed truncate statements in existing auth tests
- 2026-05-05: Fixed race condition in `InviteService.getOrCreateToken()` by replacing `findTokenByGroupId` + `save` with atomic `saveOrGet()` using `INSERT ... ON CONFLICT RETURNING`

## Story context generation

Split from Epic 2 Story 2.3 — API slice only; `ready-for-dev`.
