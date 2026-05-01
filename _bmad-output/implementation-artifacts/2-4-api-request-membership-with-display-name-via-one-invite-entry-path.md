# Story 2.4-api: Request membership — API (`GET` + `POST /api/v1/invites/{token}`)

Status: ready-for-dev

## Story

As an API service,
I want to expose invite token validation and authenticated join-request endpoints,
So that the PWA can show a group preview from an invite link and submit a pending membership with a display name (FR7; backend for **2.4-web**).

## Split note

- **This file** owns `GET /api/v1/invites/{token}` (authenticated group preview), `POST /api/v1/invites/{token}/join` (authenticated join request), and all **API functional (endpoint) tests** for this story.
- **No new Flyway migration** — `group_members` already has `status VARCHAR(10) CHECK (status IN ('approved', 'pending'))` and `display_name VARCHAR(50) NOT NULL` from V2 (2.1-api). `invite_tokens` is from V3 (2.3-api).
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

7. **And** `displayName` validation rules (same as group display name in 2.1-api):
   - Trim whitespace before validation and before persisting
   - Trimmed length: **2–50 characters**
   - Any printable Unicode allowed (covers Spanish ñ/accents)
   - Invalid display name returns `400` with `{ "code": "VALIDATION_ERROR", "message": "...", "details": [{...}] }`

8. **And** `POST /api/v1/invites/{token}/join` returns `401 UNAUTHORIZED` if Bearer is missing or invalid.

9. **And** `POST /api/v1/invites/{token}/join` returns `404 NOT_FOUND` if the invite token does not exist.

10. **And** both endpoints participate in rate limiting (write-operation policy for `POST`; read policy for `GET`; add `// TODO(story-6.2): rate limit` comments if infrastructure is not yet implemented).

11. **And** both endpoints are documented in README: path, response schemas, error codes.

## Tasks / Subtasks

- **New model: `InvitePreview`** (AC: #1)
  - `model/InvitePreview.java` (Java record): `UUID groupId`, `String groupName`

- **Update `InviteTokenRepository`** (AC: #1, #2)
  - Add `findGroupByToken(String token) → Optional<InvitePreview>` to existing `InviteTokenRepository.java`:
    ```sql
    SELECT g.id AS group_id, g.name AS group_name
    FROM invite_tokens it
    JOIN groups g ON g.id = it.group_id
    WHERE it.token = :token
    ```

- **Update `GroupRepository`** (AC: #3, #4, #5)
  - Add `findMembershipStatus(UUID groupId, UUID userId) → Optional<String>` — returns the `status` value for the (groupId, userId) pair, or empty if no row
  - Add `addPendingMember(UUID groupId, UUID userId, String displayName) → void` — `INSERT INTO group_members (group_id, user_id, status, display_name) VALUES (..., 'pending', ...)`

- **New service: `InviteJoinService`** (AC: #1–#9)
  - `service/InviteJoinService.java`:
    - `getGroupPreview(String token) → InvitePreview`: calls `inviteTokenRepository.findGroupByToken(token)` → throws `NotFoundException` if empty
    - `requestJoin(String token, UUID userId, String displayName) → String` (returns `status`):
      1. Resolve `groupId` via `inviteTokenRepository.findGroupByToken(token)` → throws `NotFoundException` if empty
      2. Check `groupRepository.findMembershipStatus(groupId, userId)`:
         - If `"approved"` → throw `AlreadyMemberException` (409)
         - If `"pending"` → return `"pending"` (idempotent, no DB write)
         - If empty → call `groupRepository.addPendingMember(groupId, userId, displayName.trim())` → return `"pending"`
      - No `@Transactional` needed (single-row INSERT; `UNIQUE(group_id, user_id)` constraint on `group_members` provides concurrency safety)

- **New DTOs** (AC: #3, #6, #10)
  - `dto/InvitePreviewResponse.java`: `String groupId`, `String groupName`
  - `dto/JoinRequest.java`: `@NotBlank @Size(min=2, max=50) String displayName`
  - `dto/JoinResponse.java`: `String status`

- **New `InviteController`** (AC: #1–#11)
  - `controller/InviteController.java`:
    - `GET /api/v1/invites/{token}` — resolve `userId` from JWT subject; call `inviteJoinService.getGroupPreview(token)`, return `200 InvitePreviewResponse`
    - `POST /api/v1/invites/{token}/join` — resolve `userId` from JWT subject; call `inviteJoinService.requestJoin(token, userId, request.displayName())`; return `ResponseEntity.status(201).body(new JoinResponse("pending"))` for new join, `ResponseEntity.ok(new JoinResponse("pending"))` for idempotent

- **No security config change needed** (AC: #2, #8)
  - Both endpoints fall under the existing `/api/v1/**` authenticated catch-all in `SecurityConfig.java`. No `permitAll` rule is required.

- **Exception handling** (AC: #5)
  - Add `AlreadyMemberException` custom exception
  - Add handler in `GlobalExceptionHandler` → `409 Conflict` with `{ "code": "ALREADY_MEMBER", "message": "..." }`
  - Also ensure `DuplicateKeyException` for the `group_members` UNIQUE constraint maps to `ALREADY_MEMBER` (handles race condition)

- **README** (AC: #11)
  - `GET /api/v1/invites/{token}`: `200 InvitePreviewResponse`, `401 UNAUTHORIZED`, `404 NOT_FOUND`
  - `POST /api/v1/invites/{token}/join`: request body `JoinRequest` (`displayName`), `201 JoinResponse` (new pending), `200 JoinResponse` (idempotent already-pending), `400 VALIDATION_ERROR`, `401 UNAUTHORIZED`, `404 NOT_FOUND`, `409 ALREADY_MEMBER`

- **API functional (endpoint) tests** (AC: #1–#10)
  - Shared dev PostgreSQL (Compose — same DB you use for manual checks; follow 2.3-api pattern — create users, groups, invite tokens before assertions):
    1. User B: `GET /invites/{validToken}` with valid Bearer → `200` with correct `groupId` and `groupName`
    2. `GET /invites/{validToken}` without Bearer → `401`
    3. `GET /invites/{unknownToken}` with valid Bearer → `404`
    4. User B: `POST /invites/{validToken}/join { "displayName": "Ana" }` → `201 { status: "pending" }`; verify `group_members` row exists with `status='pending'`, `display_name='Ana'`
    5. User B repeats call → `200 { status: "pending" }` (idempotent; still one row)
    6. User A (already-approved creator): `POST /invites/{token}/join` → `409 ALREADY_MEMBER`
    7. `POST /invites/{token}/join` without Bearer → `401`
    8. `POST /invites/{unknownToken}/join` with Bearer → `404`
    9. `POST /invites/{token}/join { "displayName": "X" }` (1 char after trim) → `400 VALIDATION_ERROR`
    10. `POST /invites/{token}/join { "displayName": "  Ana  " }` → `201`; verify stored `display_name` is `"Ana"` (trimmed)

## Dev Notes

### No new Flyway migration

V2 (`V2__create_groups_and_members.sql` from 2.1-api) already includes:
```sql
status       VARCHAR(10) NOT NULL DEFAULT 'approved' CHECK (status IN ('approved', 'pending')),
display_name VARCHAR(50) NOT NULL,
UNIQUE (group_id, user_id)
```

V3 (`V3__add_invite_tokens.sql` from 2.3-api) has the `invite_tokens` table with `UNIQUE (group_id)` and `UNIQUE (token)`.

**Do not** create a V4 migration — no schema changes are needed for this story.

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

The `UNIQUE(group_id, user_id)` constraint on `group_members` prevents duplicate rows under concurrent requests. If a race condition causes two threads to both pass the `findMembershipStatus` empty check and both attempt `addPendingMember`, the second INSERT throws a `DuplicateKeyException`. Map this in `GlobalExceptionHandler`:
- Catch `DuplicateKeyException` where the constraint name contains `group_members` (or simply map all `DuplicateKeyException` on the join path) → return `409 ALREADY_MEMBER` or `200 { status: "pending" }`. The safer UX is to return `200 pending` (the intent was to join and the row exists).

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
- `GlobalExceptionHandler` (from Epic 1): already handles 401, 400 (MethodArgumentNotValidException), 403. Verify/add: `NotFoundException → 404`, `AlreadyMemberException → 409`.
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

Unspecified — fill when implementing.

### Debug Log References

### Completion Notes List

### File List

## Story context generation

Split from Epic 2 Story 2.4 — API slice only; `ready-for-dev`.
