# Story 2.4-api: Request membership — API (`GET` + `POST /api/v1/invites/{token}`)

Status: done

## Story

As an API service,
I want to expose invite token validation and authenticated join-request endpoints,
So that the PWA can show a group preview from an invite link and submit a pending membership with a display name (FR7; backend for **2.4-web**).

## Split note

- **This file** owns `GET /api/v1/invites/{token}` (authenticated group preview), `POST /api/v1/invites/{token}/join` (authenticated join request), and all **API functional (endpoint) tests** for this story.
- **New Flyway migration V4** — adds `UNIQUE` index on `(group_id, LOWER(display_name))` to `group_members` (see Dev Notes below). V2 already has `status` + `display_name` columns; V3 has `invite_tokens`.
- **PWA** (join flow, `PasteInviteField`, `openInviteUrl`, locales) lives in `**2-4-web-request-membership-with-display-name-via-one-invite-entry-path.md**`.
- **Order:** Ship **2.4-api** first (stable contract required by web).
- **Depends on:** 2.3-api (`invite_tokens` table and token generation must be done).

## Acceptance Criteria

1. **Given** a valid Bearer token for an authenticated user and an invite token that exists in `invite_tokens`,
   **When** I `GET /api/v1/invites/{token}`,
   **Then** the API returns `200 OK` with `{ "groupId": "<uuid-string>", "groupName": "<string>" }`.

2. **And** `GET /api/v1/invites/{token}` returns `401 UNAUTHORIZED` if Bearer is missing or invalid.

3. **And** if the token does not exist in `invite_tokens`,
   `GET /api/v1/invites/{token}` returns `404 NOT_FOUND` with `{ "code": "NOT_FOUND", "message": "..." }`. **Do not** reveal whether any group exists (token is the only authorization here).

4. **Given** a valid Bearer token for an authenticated user and an existing invite token,
   **When** I `POST /api/v1/invites/{token}/join` with `{ "displayName": "<valid name>" }`,
   **Then** the API returns `201 Created` with `{ "status": "pending" }` and inserts a `group_members` row with `status = 'pending'` and the provided `displayName`.

5. **And** calling `POST /api/v1/invites/{token}/join` again with the **same userId** (already pending) returns `200 OK` with `{ "status": "pending" }` (idempotent — no duplicate row inserted).

6. **And** if the authenticated user is **already an approved member** of the group, `POST /api/v1/invites/{token}/join` returns `409 Conflict` with `{ "code": "ALREADY_MEMBER", "message": "..." }`.

7. **And** if the provided `displayName` (case-insensitive) is already in use by any member (pending or approved) of the group, `POST /api/v1/invites/{token}/join` returns `409 Conflict` with `{ "code": "DISPLAY_NAME_TAKEN", "message": "..." }`.

8. **And** `displayName` validation rules (same as group display name in 2.1-api):
   - Trim whitespace before validation and before persisting
   - Trimmed length: **2–50 characters**
   - Any printable Unicode allowed (covers Spanish ñ/accents)
   - Invalid display name returns `400` with `{ "code": "VALIDATION_ERROR", "message": "...", "details": [{...}] }`

9. **And** `POST /api/v1/invites/{token}/join` returns `401 UNAUTHORIZED` if Bearer is missing or invalid.

10. **And** `POST /api/v1/invites/{token}/join` returns `404 NOT_FOUND` if the invite token does not exist.

11. **And** both endpoints participate in rate limiting (write-operation policy for `POST`; read policy for `GET`; add `// TODO(story-6.2): rate limit` comments if infrastructure is not yet implemented).

12. **And** both endpoints are documented in README: path, response schemas, error codes.

## Tasks / Subtasks

- [x] **New model: `InvitePreview`** (AC: #1)
  - `model/InvitePreview.java` (Java record): `UUID groupId`, `String groupName`

- [x] **Update `InviteTokenRepository`** (AC: #1, #2)
  - Add `findGroupByToken(String token) → Optional<InvitePreview>` to existing `InviteTokenRepository.java`:
    ```sql
    SELECT g.id AS group_id, g.name AS group_name
    FROM invite_tokens it
    JOIN groups g ON g.id = it.group_id
    WHERE it.token = :token
    ```

- [x] **Update `GroupRepository`** (AC: #3, #4, #5)
  - Add `findMembershipStatus(UUID groupId, UUID userId) → Optional<String>` — returns the `status` value for the (groupId, userId) pair, or empty if no row
  - Add `addPendingMember(UUID groupId, UUID userId, String displayName) → void` — `INSERT INTO group_members (group_id, user_id, status, display_name) VALUES (..., 'pending', ...)`

- [x] **New service: `InviteJoinService`** (AC: #1–#8)
  - `service/InviteJoinService.java`:
    - `getGroupPreview(String token) → InvitePreview`: calls `inviteTokenRepository.findGroupByToken(token)` → throws `NotFoundException` if empty
    - `requestJoin(String token, UUID userId, String displayName) → JoinResult` (returns `status` and `isNew`):
      1. Resolve `groupId` via `inviteTokenRepository.findGroupByToken(token)` → throws `NotFoundException` if empty
      2. Check `groupRepository.findMembershipStatus(groupId, userId)`:
         - If `"approved"` → throw `AlreadyMemberException` (409)
         - If `"pending"` → return `JoinResult("pending", false)` (idempotent, no DB write)
         - If empty → call `groupRepository.addPendingMember(groupId, userId, displayName.trim())` → return `JoinResult("pending", true)`
      - `addPendingMember` may throw `DuplicateKeyException` if the display name is already taken (V4 unique index). `GlobalExceptionHandler` maps this to `409 DISPLAY_NAME_TAKEN`.
      - No `@Transactional` needed (single-row INSERT; DB constraints are the concurrency safety net)

- [x] **New DTOs** (AC: #3, #6, #10)
  - `dto/InvitePreviewResponse.java`: `String groupId`, `String groupName`
  - `dto/JoinRequest.java`: `@NotBlank @Size(min=2, max=50) String displayName`
  - `dto/JoinResponse.java`: `String status`

- [x] **New `InviteController`** (AC: #1–#11)
  - `controller/InviteController.java`:
    - `GET /api/v1/invites/{token}` — resolve `userId` from JWT subject; call `inviteJoinService.getGroupPreview(token)`, return `200 InvitePreviewResponse`
    - `POST /api/v1/invites/{token}/join` — resolve `userId` from JWT subject; call `inviteJoinService.requestJoin(token, userId, request.displayName())`; return `ResponseEntity.status(201).body(new JoinResponse("pending"))` for new join, `ResponseEntity.ok(new JoinResponse("pending"))` for idempotent

- [x] **New Flyway migration: V4** (AC: #7)
  - `V4__add_group_members_display_name_unique.sql`:
    ```sql
    CREATE UNIQUE INDEX idx_group_members_group_display_name_unique
    ON group_members (group_id, LOWER(display_name));
    ```
  - This prevents duplicate display names (case-insensitive) within a group, for both pending and approved members.

- [x] **No security config change needed** (AC: #2, #9)
  - Both endpoints fall under the existing `/api/v1/**` authenticated catch-all in `SecurityConfig.java`. No `permitAll` rule is required.

- [x] **Exception handling** (AC: #5, #7)
  - Add `AlreadyMemberException` custom exception
  - Add handler in `GlobalExceptionHandler` → `409 Conflict` with `{ "code": "ALREADY_MEMBER", "message": "..." }`
  - Also ensure `DuplicateKeyException` for the `group_members` UNIQUE constraint maps to `ALREADY_MEMBER` (handles race condition)
  - Add `DisplayNameTakenException` custom exception
  - Add handler in `GlobalExceptionHandler` → `409 Conflict` with `{ "code": "DISPLAY_NAME_TAKEN", "message": "..." }`
  - Also ensure `DuplicateKeyException` for the `idx_group_members_group_display_name_unique` constraint maps to `DISPLAY_NAME_TAKEN` (handles race condition)

- [x] **README** (AC: #12)
  - `GET /api/v1/invites/{token}`: `200 InvitePreviewResponse`, `401 UNAUTHORIZED`, `404 NOT_FOUND`
  - `POST /api/v1/invites/{token}/join`: request body `JoinRequest` (`displayName`), `201 JoinResponse` (new pending), `200 JoinResponse` (idempotent already-pending), `400 VALIDATION_ERROR`, `401 UNAUTHORIZED`, `404 NOT_FOUND`, `409 ALREADY_MEMBER`, `409 DISPLAY_NAME_TAKEN`

- [x] **API functional (endpoint) tests** (AC: #1–#11)
  - Shared dev PostgreSQL (Compose — same DB you use for manual checks; follow 2.3-api pattern — create users, groups, invite tokens before assertions):
    1. User B: `GET /invites/{validToken}` with valid Bearer → `200` with correct `groupId` and `groupName`
    2. `GET /invites/{validToken}` without Bearer → `401`
    3. `GET /invites/{unknownToken}` with valid Bearer → `404`
    4. User B: `POST /invites/{validToken}/join { "displayName": "Ana" }` → `201 { status: "pending" }`; verify `group_members` row exists with `status='pending'`, `display_name='Ana'`
    5. User B repeats call → `200 { status: "pending" }` (idempotent; still one row)
    6. User A (already-approved creator): `POST /invites/{token}/join` → `409 ALREADY_MEMBER`
    7. User C: `POST /invites/{validToken}/join { "displayName": "Ana" }` → `409 DISPLAY_NAME_TAKEN` (exact match)
    8. User C: `POST /invites/{validToken}/join { "displayName": "  ana  " }` → `409 DISPLAY_NAME_TAKEN` (case-insensitive via LOWER)
    9. `POST /invites/{token}/join` without Bearer → `401`
    10. `POST /invites/{unknownToken}/join` with Bearer → `404`
    11. `POST /invites/{token}/join { "displayName": "X" }` (1 char after trim) → `400 VALIDATION_ERROR`
    12. `POST /invites/{token}/join { "displayName": "  Ana  " }` → `201`; verify stored `display_name` is `"Ana"` (trimmed)

## Dev Notes

### Flyway migration V4

Add `src/main/resources/db/migration/V4__add_group_members_display_name_unique.sql`:
```sql
CREATE UNIQUE INDEX idx_group_members_group_display_name_unique
ON group_members (group_id, LOWER(display_name));
```

This enforces that no two members (pending or approved) in the same group can share the same display name, regardless of case (`"Ana"` and `"ana"` are treated as duplicates).

V2 (`V2__create_groups_and_members.sql` from 2.1-api) already includes:
```sql
status       VARCHAR(10) NOT NULL DEFAULT 'approved' CHECK (status IN ('approved', 'pending')),
display_name VARCHAR(50) NOT NULL,
UNIQUE (group_id, user_id)
```

V3 (`V3__add_invite_tokens.sql` from 2.3-api) has the `invite_tokens` table with `UNIQUE (group_id)` and `UNIQUE (token)`.

### `InviteTokenRepository` — new method

Add to the existing class (do not create a new repository):
```java
public Optional<InvitePreview> findGroupByToken(String token) {
    String sql = """
        SELECT g.id AS group_id, g.name AS group_name
        FROM invite_tokens it
        JOIN groups g ON g.id = it.group_id
        WHERE it.token = :token
        """;
    return jdbcTemplate.query(sql, Map.of("token", token),
        (rs, rowNum) -> new InvitePreview(
            UUID.fromString(rs.getString("group_id")),
            rs.getString("group_name")
        )
    ).stream().findFirst();
}
```

### `GroupRepository` — new methods

Add to the existing class (do not create a new repository):
```java
public Optional<String> findMembershipStatus(UUID groupId, UUID userId) {
    String sql = """
        SELECT status FROM group_members
        WHERE group_id = :groupId AND user_id = :userId
        """;
    return jdbcTemplate.query(sql,
        Map.of("groupId", groupId, "userId", userId),
        (rs, rowNum) -> rs.getString("status")
    ).stream().findFirst();
}

public void addPendingMember(UUID groupId, UUID userId, String displayName) {
    String sql = """
        INSERT INTO group_members (group_id, user_id, status, display_name)
        VALUES (:groupId, :userId, 'pending', :displayName)
        """;
    jdbcTemplate.update(sql, Map.of(
        "groupId", groupId,
        "userId", userId,
        "displayName", displayName
    ));
}
```

### Security config — no changes needed

Both `GET /api/v1/invites/{token}` and `POST /api/v1/invites/{token}/join` require authentication. They fall under the existing `/api/v1/**` authenticated catch-all in `SecurityConfig.java` — no new rules are needed for this story.

### Race condition safety for concurrent joins

Two `UNIQUE` constraints on `group_members` prevent invalid states under concurrency:

1. **`UNIQUE(group_id, user_id)`** — prevents duplicate membership rows. If a race condition causes two threads to both pass the `findMembershipStatus` empty check and both attempt `addPendingMember`, the second INSERT throws `DuplicateKeyException`. Map this in `GlobalExceptionHandler` → return `409 ALREADY_MEMBER` (or `200 { status: "pending" }` if you prefer the safer UX; the story accepts either).

2. **`UNIQUE(group_id, LOWER(display_name))`** (V4 index) — prevents duplicate display names. If two users concurrently pick the same name, the second INSERT throws `DuplicateKeyException`. Map this in `GlobalExceptionHandler` by checking the constraint name (`idx_group_members_group_display_name_unique`) → return `409 DISPLAY_NAME_TAKEN`.

### `InviteController` — return 201 vs 200

The service returns `"pending"` for both new and idempotent cases. Track which path was taken by checking whether `findMembershipStatus` was empty before the INSERT:
```java
boolean isNew = status == null; // pseudo: check before or after addPendingMember
return isNew
    ? ResponseEntity.status(201).body(new JoinResponse("pending"))
    : ResponseEntity.ok(new JoinResponse("pending"));
```
Alternatively, since both return `{ status: "pending" }`, you can simplify to always return `200` if differentiating 201 vs 200 adds complexity. The web story handles both the same way.

### Architecture compliance

- `controller → service → repository` only; SQL stays in `repository/`
- `InviteController` is a new controller — do **not** add these endpoints to `GroupController`
- `InviteTokenRepository` and `GroupRepository` are **extended**, not duplicated
- No `@Transactional` on join path (single INSERT, DB constraint is the safety net)
- `InvitePreviewResponse` and `JoinResponse` are `dto` types — never return `model` from controller

### Previous story intelligence

- `InviteTokenRepository.java` (from 2.3-api): has `findTokenByGroupId` and `save`. Add `findGroupByToken` to the **same class**.
- `GroupRepository.java` (from 2.1-api): has `create`, `addMember`, `findById`, `isMember`. Add `findMembershipStatus` and `addPendingMember` to the **same class**. Note: existing `isMember` checks `status = 'approved'` — the new `findMembershipStatus` returns the raw status string for both approved and pending.
- `GlobalExceptionHandler` (from Epic 1): already handles 401, 400 (MethodArgumentNotValidException), 403. Verify/add: `NotFoundException → 404`, `AlreadyMemberException → 409`, `DisplayNameTakenException → 409`. Also add `DuplicateKeyException` handlers for the two `group_members` unique constraints (`UNIQUE(group_id, user_id)` → `ALREADY_MEMBER` or `200 pending`; `idx_group_members_group_display_name_unique` → `DISPLAY_NAME_TAKEN`).
- `SecurityConfig.java` (from Epic 1): currently requires authentication on `/api/v1/**`. No changes needed — both invite endpoints are authenticated and already covered by the existing rule.

### Git intelligence

- Commit pattern: `2-4-api` prefix (following `2-3-api` precedent).

### References

- [Source: `_bmad-output/planning-artifacts/epics.md` — Epic 2 Story 2.4]
- [Source: `_bmad-output/planning-artifacts/architecture.md` — Layering, Security patterns, API patterns]
- [Source: `_bmad-output/planning-artifacts/prd.md` — FR7]
- [Source: `_bmad-output/implementation-artifacts/2-1-api-create-a-named-group.md` — V2 schema (group_members with status+display_name), GroupRepository pattern, isMember check]
- [Source: `_bmad-output/implementation-artifacts/2-3-api-invitation-artifact-shareable-invite-url.md` — InviteTokenRepository, InviteService, token format, authorization pattern, V3 schema]

## Dev Agent Record

### Agent Model Used

kimi-k2.6

### Debug Log References

### Completion Notes List

- Implemented `GET /api/v1/invites/{token}` returning `InvitePreviewResponse` with groupId and groupName.
- Implemented `POST /api/v1/invites/{token}/join` accepting `JoinRequest`, returning `201` for new pending memberships and `200` for idempotent re-requests.
- Added V4 Flyway migration for case-insensitive unique display name constraint on `group_members`.
- Extended `InviteTokenRepository` with `findGroupByToken` and `GroupRepository` with `findMembershipStatus` / `addPendingMember`.
- Created `InviteJoinService` with `JoinResult` to differentiate new vs idempotent join responses.
- Added custom exceptions `AlreadyMemberException` and `DisplayNameTakenException`, plus `DuplicateKeyException` handler in `GlobalExceptionHandler` for race-condition safety.
- Added 12 endpoint tests covering all ACs; all 55 project tests pass with no regressions.
- Updated README with new endpoints, request/response schemas, and error codes.

### File List

- `api/src/main/java/com/pagamepobre/api/group/model/InvitePreview.java` — new
- `api/src/main/java/com/pagamepobre/api/group/dto/InvitePreviewResponse.java` — new
- `api/src/main/java/com/pagamepobre/api/group/dto/JoinRequest.java` — new
- `api/src/main/java/com/pagamepobre/api/group/dto/JoinResponse.java` — new
- `api/src/main/java/com/pagamepobre/api/group/service/JoinResult.java` — new
- `api/src/main/java/com/pagamepobre/api/group/service/InviteJoinService.java` — new
- `api/src/main/java/com/pagamepobre/api/group/controller/InviteController.java` — new
- `api/src/main/java/com/pagamepobre/api/exception/AlreadyMemberException.java` — new
- `api/src/main/java/com/pagamepobre/api/exception/DisplayNameTakenException.java` — new
- `api/src/main/java/com/pagamepobre/api/group/repository/InviteTokenRepository.java` — modified
- `api/src/main/java/com/pagamepobre/api/group/repository/GroupRepository.java` — modified
- `api/src/main/java/com/pagamepobre/api/auth/dto/ApiErrorCode.java` — modified
- `api/src/main/java/com/pagamepobre/api/config/GlobalExceptionHandler.java` — modified
- `api/src/main/resources/db/migration/V4__add_group_members_display_name_unique.sql` — new
- `api/src/test/java/com/pagamepobre/api/functional/group/controller/InviteControllerTest.java` — new
- `api/README.md` — modified

## Change Log

- Addressed code review findings — 0 items resolved (Date: 2026-05-06)
- Implemented story 2.4-api: invite preview and join endpoints with display name validation, idempotency, and race-condition safety (Date: 2026-05-06)

## Story context generation

Split from Epic 2 Story 2.4 — API slice only; `ready-for-dev`.
