# Story 2.8 API: Ghost members — add offline participant and invite-link claim

Status: review

## Story

As an approved group member,
I want to add an offline participant by display name only and let them claim that slot when they join via invite link,
So that people without the app can be represented in the group ledger from day one.

## Acceptance Criteria

1. **Given** I am an approved group member,
  **When** I `POST /api/v1/groups/{groupId}/members` with `{ "displayName": "María" }`,
   **Then** the API inserts a ghost member (`user_id = NULL`, `status = 'approved'`) and returns **201** with `{ "id": "...", "displayName": "María" }`.
2. **Given** a ghost member exists in the group,
  **When** any approved member calls `GET /api/v1/groups/{groupId}/members`,
   **Then** the response includes all approved members — ghost and linked — each with `"id"` (group_members PK), `"userId"` (`null` for ghosts, UUID string for linked), `"displayName"`, and `"joinedAt"`.
3. **Given** ghost members exist in a group,
  **When** any authenticated user calls `GET /api/v1/invites/{token}`,
   **Then** the response includes `"unlinkedMembers": [{ "id": "...", "displayName": "..." }]` (only members with `user_id IS NULL`).
4. **Given** a user sees a ghost member in the invite preview,
  **When** they call `POST /api/v1/invites/{token}/claim` with `{ "memberId": "..." }`,
   **Then** `group_members.user_id` is set to the caller's userId, status stays `approved`, and the response is `{ "status": "approved" }` with **200**.
5. **Given** the same ghost was already claimed by another user,
  **When** a second user attempts `POST /api/v1/invites/{token}/claim`,
   **Then** the API returns **409** `{ "code": "GHOST_MEMBER_ALREADY_CLAIMED" }`.
6. **Given** the caller already has any membership (pending or approved) in the group,
  **When** they call `POST /api/v1/invites/{token}/claim`,
   **Then** the API returns **409** with `ALREADY_MEMBER_OF_GROUP` (approved) or `PENDING_JOIN_EXISTS` (pending).
7. **Given** the display name is already taken in the group,
  **When** a member calls `POST /api/v1/groups/{groupId}/members`,
   **Then** the API returns **409** `{ "code": "DISPLAY_NAME_TAKEN" }`.
8. **Given** a non-member or unauthenticated caller tries to add a ghost member,
  **When** they call `POST /api/v1/groups/{groupId}/members`,
   **Then** the API returns **403** (non-member) or **401** (unauthenticated).

## Tasks / Subtasks

- [x] **V8 migration: make `group_members.user_id` nullable** (AC: #1, #2, #3, #4)
  - [x] Create `api/src/main/resources/db/migration/V8__make_group_members_user_id_nullable.sql`:
    ```sql
    -- Ghost members have no user account; user_id becomes nullable
    ALTER TABLE group_members ALTER COLUMN user_id DROP NOT NULL;

    -- The V2 inline UNIQUE (group_id, user_id) is named group_members_group_id_user_id_key.
    -- Replace it with a partial unique index that only applies to linked members (WHERE user_id IS NOT NULL).
    ALTER TABLE group_members DROP CONSTRAINT group_members_group_id_user_id_key;
    CREATE UNIQUE INDEX idx_group_members_group_user_unique
      ON group_members(group_id, user_id) WHERE user_id IS NOT NULL;
    ```
  - The FK from `user_id` to `users(id)` is NOT removed — when non-null, it still enforces referential integrity. PostgreSQL FK constraints naturally allow NULL values.
  - Display name uniqueness remains enforced by `idx_group_members_group_display_name_unique` (V4).
  - [x] Apply: `docker exec pagamepobre-api-1 mvn -f /workspace/pom.xml flyway:migrate`
- [x] **Model: update `RosterEntry`** (AC: #2)
  - `api/src/main/java/com/pagamepobre/api/group/model/RosterEntry.java`:
    ```java
    public record RosterEntry(UUID id, UUID userId, String displayName, Instant joinedAt) {}
    ```
  - `id` = `group_members.id` (stable primary key, never null)
  - `userId` = `group_members.user_id` (null for ghost members)
  - This breaks callers of the old `(UUID userId, ...)` constructor — all callers are in `GroupRepository.findApprovedMembers()` and `MembershipService.listRoster()`, both updated below.
- [x] **Model: new `GhostMember` record** (AC: #3)
  - Create `api/src/main/java/com/pagamepobre/api/group/model/GhostMember.java`:
    ```java
    package com.pagamepobre.api.group.model;
    import java.util.UUID;
    public record GhostMember(UUID id, String displayName) {}
    ```
- [x] **Model: update `InvitePreview`** (AC: #3)
  - `api/src/main/java/com/pagamepobre/api/group/model/InvitePreview.java`:
    ```java
    import java.util.List;
    public record InvitePreview(UUID groupId, String groupName, List<GhostMember> unlinkedMembers) {}
    ```
  - **Update `InviteTokenRepository.findGroupByToken()`** to pass `List.of()` as the third arg (service enriches the list):
    ```java
    new InvitePreview(
        UUID.fromString(rs.getString("group_id")),
        rs.getString("group_name"),
        List.of()
    )
    ```
- [x] **DTO: update `RosterMemberResponse`** (AC: #2)
  - `api/src/main/java/com/pagamepobre/api/group/dto/RosterMemberResponse.java`:
    ```java
    public record RosterMemberResponse(String id, String userId, String displayName, String joinedAt) {}
    ```
  - `id` = group_members PK (always non-null string)
  - `userId` = user UUID string or `**null**` for ghost members
- [x] **DTO: update `InvitePreviewResponse`** (AC: #3)
  - `api/src/main/java/com/pagamepobre/api/group/dto/InvitePreviewResponse.java`:
    ```java
    import java.util.List;
    public record InvitePreviewResponse(
        String groupId,
        String groupName,
        List<UnlinkedMemberResponse> unlinkedMembers
    ) {}
    ```
- [x] **DTO: new `UnlinkedMemberResponse`** (AC: #3)
  - Create `api/src/main/java/com/pagamepobre/api/group/dto/UnlinkedMemberResponse.java`:
    ```java
    package com.pagamepobre.api.group.dto;
    public record UnlinkedMemberResponse(String id, String displayName) {}
    ```
- [x] **DTO: new `AddGhostMemberRequest`** (AC: #1)
  - Create `api/src/main/java/com/pagamepobre/api/group/dto/AddGhostMemberRequest.java`:
    ```java
    package com.pagamepobre.api.group.dto;
    import jakarta.validation.constraints.NotBlank;
    import jakarta.validation.constraints.Size;
    public record AddGhostMemberRequest(
        @NotBlank @Size(min = 2, max = 50) String displayName
    ) {}
    ```
- [x] **DTO: new `AddedGhostMemberResponse`** (AC: #1)
  - Create `api/src/main/java/com/pagamepobre/api/group/dto/AddedGhostMemberResponse.java`:
    ```java
    package com.pagamepobre.api.group.dto;
    public record AddedGhostMemberResponse(String id, String displayName) {}
    ```
- [x] **DTO: new `ClaimGhostMemberRequest`** (AC: #4)
  - Create `api/src/main/java/com/pagamepobre/api/group/dto/ClaimGhostMemberRequest.java`:
    ```java
    package com.pagamepobre.api.group.dto;
    import jakarta.validation.constraints.NotBlank;
    public record ClaimGhostMemberRequest(@NotBlank String memberId) {}
    ```
- [x] **Exception: new `GhostMemberAlreadyClaimedException`** (AC: #5)
  - Create `api/src/main/java/com/pagamepobre/api/exception/GhostMemberAlreadyClaimedException.java`:
    ```java
    package com.pagamepobre.api.exception;
    public class GhostMemberAlreadyClaimedException extends RuntimeException {
        public GhostMemberAlreadyClaimedException(String message) { super(message); }
    }
    ```
- [x] **Exception: new `PendingJoinExistsException`** (AC: #6)
  - Create `api/src/main/java/com/pagamepobre/api/exception/PendingJoinExistsException.java`:
    ```java
    package com.pagamepobre.api.exception;
    public class PendingJoinExistsException extends RuntimeException {
        public PendingJoinExistsException(String message) { super(message); }
    }
    ```
- [x] `**ApiErrorCode`: add new codes** (AC: #5, #6)
  - `api/src/main/java/com/pagamepobre/api/auth/dto/ApiErrorCode.java` — add:
    ```java
    GHOST_MEMBER_ALREADY_CLAIMED,
    PENDING_JOIN_EXISTS
    ```
- [x] `**GlobalExceptionHandler`: register new handlers** (AC: #5, #6)
  - `api/src/main/java/com/pagamepobre/api/config/GlobalExceptionHandler.java` — add:
    ```java
    @ExceptionHandler(GhostMemberAlreadyClaimedException.class)
    public ResponseEntity<ApiErrorResponse> handleGhostMemberAlreadyClaimed(GhostMemberAlreadyClaimedException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(new ApiErrorResponse(ApiErrorCode.GHOST_MEMBER_ALREADY_CLAIMED.name(), ex.getMessage()));
    }

    @ExceptionHandler(PendingJoinExistsException.class)
    public ResponseEntity<ApiErrorResponse> handlePendingJoinExists(PendingJoinExistsException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(new ApiErrorResponse(ApiErrorCode.PENDING_JOIN_EXISTS.name(), ex.getMessage()));
    }
    ```
- [x] `**GroupRepository`: update `findApprovedMembers()**` (AC: #2)
  - Add `id` to SELECT and update RowMapper to produce the new 4-field `RosterEntry`:
    ```java
    public List<RosterEntry> findApprovedMembers(UUID groupId) {
        return jdbc.query("""
            SELECT id, user_id, display_name, joined_at
            FROM group_members
            WHERE group_id = :groupId AND status = 'approved'
            ORDER BY joined_at ASC
            """,
            new MapSqlParameterSource("groupId", groupId),
            (rs, n) -> new RosterEntry(
                rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class),   // nullable
                rs.getString("display_name"),
                rs.getTimestamp("joined_at").toInstant()
            ));
    }
    ```
- [x] `**GroupRepository`: add `addGhostMember()**` (AC: #1)
  - Returns the new member's UUID:
    ```java
    public UUID addGhostMember(UUID groupId, String displayName) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
            INSERT INTO group_members (id, group_id, user_id, status, display_name, joined_at)
            VALUES (:id, :groupId, NULL, 'approved', :displayName, :joinedAt)
            """,
            new MapSqlParameterSource()
                .addValue("id", id)
                .addValue("groupId", groupId)
                .addValue("displayName", displayName)
                .addValue("joinedAt", Timestamp.from(Instant.now())));
        return id;
    }
    ```
  - Display name uniqueness is already enforced by `idx_group_members_group_display_name_unique` (V4). A duplicate throws `DuplicateKeyException`, which the existing global handler maps to `DISPLAY_NAME_TAKEN`.
- [x] `**GroupRepository`: add `findUnlinkedMembers()**` (AC: #3)
  - Returns ghost members for invite preview:
    ```java
    public List<RosterEntry> findUnlinkedMembers(UUID groupId) {
        return jdbc.query("""
            SELECT id, NULL AS user_id, display_name, joined_at
            FROM group_members
            WHERE group_id = :groupId AND user_id IS NULL AND status = 'approved'
            ORDER BY joined_at ASC
            """,
            new MapSqlParameterSource("groupId", groupId),
            (rs, n) -> new RosterEntry(
                rs.getObject("id", UUID.class),
                null,
                rs.getString("display_name"),
                rs.getTimestamp("joined_at").toInstant()
            ));
    }
    ```
- [x] `**GroupRepository`: add `claimGhostMember()**` (AC: #4, #5)
  - Returns rows affected (1 if claimed, 0 if not found or already claimed):
    ```java
    public int claimGhostMember(UUID memberId, UUID groupId, UUID userId) {
        return jdbc.update("""
            UPDATE group_members
            SET user_id = :userId
            WHERE id = :memberId AND group_id = :groupId AND user_id IS NULL
            """,
            new MapSqlParameterSource()
                .addValue("memberId", memberId)
                .addValue("groupId", groupId)
                .addValue("userId", userId));
    }
    ```
- [x] `**MembershipService`: update `listRoster()` mapping** (AC: #2)
  - Map the new 4-field `RosterEntry` to the updated `RosterMemberResponse`:
    ```java
    .map(e -> new RosterMemberResponse(
        e.id().toString(),
        e.userId() != null ? e.userId().toString() : null,
        e.displayName(),
        e.joinedAt().toString()
    ))
    ```
- [x] `**MembershipService`: add `addGhostMember()**` (AC: #1, #6, #7, #8)
  - New method:
    ```java
    public AddedGhostMemberResponse addGhostMember(UUID groupId, UUID requesterId, String displayName) {
        if (groupRepository.findById(groupId).isEmpty()) {
            throw new NotFoundException("group_not_found");
        }
        if (!groupRepository.isMember(groupId, requesterId)) {
            throw new ForbiddenException("caller_not_group_member");
        }
        // DuplicateKeyException from DB → GlobalExceptionHandler maps to DISPLAY_NAME_TAKEN (AC: #7)
        UUID memberId = groupRepository.addGhostMember(groupId, displayName.trim());
        return new AddedGhostMemberResponse(memberId.toString(), displayName.trim());
    }
    ```
- [x] `**InviteJoinService`: update `getGroupPreview()**` (AC: #3)
  - Inject `GroupRepository` as a new dependency:
    ```java
    public InviteJoinService(InviteTokenRepository inviteTokenRepository, GroupRepository groupRepository) { ... }
    ```
  - Enrich preview with unlinked members:
    ```java
    public InvitePreview getGroupPreview(String token) {
        InvitePreview base = inviteTokenRepository.findGroupByToken(token)
            .orElseThrow(() -> new NotFoundException("invite_token_not_found"));
        List<GhostMember> unlinked = groupRepository.findUnlinkedMembers(base.groupId())
            .stream()
            .map(e -> new GhostMember(e.id(), e.displayName()))
            .toList();
        return new InvitePreview(base.groupId(), base.groupName(), unlinked);
    }
    ```
- [x] `**InviteJoinService`: add `claimGhostMember()**` (AC: #4, #5, #6)
  - New method:
    ```java
    public void claimGhostMember(String token, UUID userId, UUID memberId) {
        InvitePreview base = inviteTokenRepository.findGroupByToken(token)
            .orElseThrow(() -> new NotFoundException("invite_token_not_found"));
        UUID groupId = base.groupId();

        Optional<String> existingStatus = groupRepository.findMembershipStatus(groupId, userId);
        if (existingStatus.isPresent()) {
            if ("approved".equals(existingStatus.get())) {
                throw new AlreadyMemberException("already_member_of_group");
            }
            throw new PendingJoinExistsException("pending_join_exists");
        }

        int rowsAffected = groupRepository.claimGhostMember(memberId, groupId, userId);
        if (rowsAffected == 0) {
            // Either the member doesn't belong to this group or it was already claimed
            if (groupRepository.findMemberById(memberId, groupId).isEmpty()) {
                throw new NotFoundException("member_not_found");
            }
            throw new GhostMemberAlreadyClaimedException("ghost_member_already_claimed");
        }
    }
    ```
- [x] `**MemberController**: add `POST /api/v1/groups/{groupId}/members**` (AC: #1, #6, #8)
  - `api/src/main/java/com/pagamepobre/api/group/controller/MemberController.java`:
    ```java
    // TODO(story-6.2): rate limit — write-operation policy
    @PostMapping
    public ResponseEntity<AddedGhostMemberResponse> addGhostMember(
            @PathVariable UUID groupId,
            @Valid @RequestBody AddGhostMemberRequest request,
            Authentication auth) {
        UUID requesterId = UUID.fromString(auth.getName());
        AddedGhostMemberResponse response = membershipService.addGhostMember(
            groupId, requesterId, request.displayName());
        return ResponseEntity.status(201).body(response);
    }
    ```
- [x] `**InviteController`: update `getGroupPreview()` response mapping** (AC: #3)
  - Map `GhostMember` list to `UnlinkedMemberResponse` list:
    ```java
    @GetMapping("/{token}")
    public ResponseEntity<InvitePreviewResponse> getGroupPreview(@PathVariable String token) {
        InvitePreview preview = inviteJoinService.getGroupPreview(token);
        List<UnlinkedMemberResponse> unlinked = preview.unlinkedMembers().stream()
            .map(m -> new UnlinkedMemberResponse(m.id().toString(), m.displayName()))
            .toList();
        return ResponseEntity.ok(new InvitePreviewResponse(
            preview.groupId().toString(),
            preview.groupName(),
            unlinked
        ));
    }
    ```
- [x] `**InviteController`: add `POST /api/v1/invites/{token}/claim**` (AC: #4, #5, #6)
  - ```java
  // TODO(story-6.2): rate limit — write-operation policy
  @PostMapping("/{token}/claim")
  public ResponseEntity<JoinResponse> claimGhostMember(
          @PathVariable String token,
          @Valid @RequestBody ClaimGhostMemberRequest request,
          @AuthenticationPrincipal Jwt jwt) {
      UUID userId = UUID.fromString(jwt.getSubject());
      UUID memberId = UUID.fromString(request.memberId());
      inviteJoinService.claimGhostMember(token, userId, memberId);
      return ResponseEntity.ok(new JoinResponse("approved"));
  }
  ```
  - Reuse the existing `JoinResponse` DTO (`record JoinResponse(String status)`).
- [x] **Tests: `GhostMemberControllerTest`** (all ACs)
  - Create `api/src/test/java/com/pagamepobre/api/functional/group/controller/GhostMemberControllerTest.java`
  - Same setup: `@SpringBootTest(properties = "app.jwt.secret=test-secret-at-least-32-bytes-ok!")`, `@AutoConfigureMockMvc`, `@BeforeEach` truncates via `TestDbTruncator.truncateAll(jdbcTemplate)`
  - Test methods (snake_case):
    1. `approved_member_can_add_ghost_member_returns_201` (AC: #1)
      - Register user A, create group, get token
      - `POST /api/v1/groups/{groupId}/members` with `{ "displayName": "María" }`
      - Assert 201, `$.id` non-blank, `$.displayName` = "María"
      - JDBC: verify `group_members` row has `user_id IS NULL` and `status = 'approved'`
    2. `ghost_member_appears_in_roster_with_null_user_id` (AC: #2)
      - Register user A, create group, add ghost "Offline Bob" via endpoint
      - `GET /api/v1/groups/{groupId}/members`
      - Assert response contains a member with `displayName = "Offline Bob"` and `userId = null`
    3. `invite_preview_includes_unlinked_members` (AC: #3)
      - Register user A, create group, get invite token, add ghost "Offline Bob"
      - Register user B, `GET /api/v1/invites/{token}`
      - Assert `$.unlinkedMembers` has one entry with `displayName = "Offline Bob"` and a non-blank `id`
    4. `claiming_ghost_member_via_invite_returns_200_approved` (AC: #4)
      - Setup: user A creates group, add ghost "Offline Bob", get invite token
      - Register user B, `GET /api/v1/invites/{token}` to get the ghost member's `id`
      - User B: `POST /api/v1/invites/{token}/claim` with `{ "memberId": "..." }`
      - Assert 200, `$.status = "approved"`
      - JDBC: verify `group_members` row for the ghost now has `user_id = user_B_id`
    5. `claimed_ghost_no_longer_appears_in_unlinked_members` (AC: #3, #4)
      - After claim, `GET /api/v1/invites/{token}` → `$.unlinkedMembers` is empty
    6. `claiming_already_claimed_ghost_returns_409` (AC: #5)
      - User B claims ghost. User C tries to claim the same ghost.
      - Assert 409, `$.code = "GHOST_MEMBER_ALREADY_CLAIMED"`
    7. `caller_already_approved_cannot_claim_ghost` (AC: #6 — approved case)
      - User B joins normally (pending then approved). User B tries to claim a ghost.
      - Assert 409, `$.code = "ALREADY_MEMBER"` (reuses existing AlreadyMemberException)
    8. `caller_pending_cannot_claim_ghost` (AC: #6 — pending case)
      - User B has a pending join request. User B tries to claim a ghost.
      - Assert 409, `$.code = "PENDING_JOIN_EXISTS"`
    9. `non_member_cannot_add_ghost_returns_403` (AC: #8)
      - Register user A (no group). Register user B, create group. User A attempts to add ghost.
      - Assert 403
    10. `duplicate_display_name_returns_409_display_name_taken` (AC: #7)
      - User A creates group, adds ghost "María". User A tries to add another "María".
        - Assert 409, `$.code = "DISPLAY_NAME_TAKEN"`
- [x] **Update existing `InviteControllerTest`**: add assertion for `$.unlinkedMembers` being an array (empty, since no ghosts added in existing tests) — prevents regression on the new field shape.
- [x] **Update existing `MemberControllerTest`**: update the roster response assertions to check `$.members[0].id` (non-blank) and `$.members[0].userId` (non-blank string for linked members). Existing test data has only linked members, so `userId` must not be null there.

## Scope Extension: Expense table migration to group_members

Expenses, expense participants, and balance snapshots are now tied to `group_members.id` instead of `users.id`. This makes ghost members full participants in the expense ledger. The migration is part of this story.

**Key principle:** `expenses.created_by` stays as a `users.id` FK — it records who submitted the expense via the API, which is always an authenticated real user. Only `payer_id`, `expense_participants`, and `balance_snapshots` move to `group_members.id`.

- [x] **V9 migration: move expense/participant/balance FKs to `group_members`**
  - Create `api/src/main/resources/db/migration/V9__expense_references_group_members.sql`:
    ```sql
    -- expenses.payer_id: drop FK to users(id), add FK to group_members(id)
    -- Column name stays payer_id — no rename needed.
    ALTER TABLE expenses DROP CONSTRAINT expenses_payer_id_fkey;
    ALTER TABLE expenses ADD CONSTRAINT fk_expenses_payer_member
      FOREIGN KEY (payer_id) REFERENCES group_members(id);

    -- expense_participants: rename user_id → member_id, move FK to group_members(id)
    ALTER TABLE expense_participants DROP CONSTRAINT expense_participants_expense_id_user_id_key;
    ALTER TABLE expense_participants DROP CONSTRAINT expense_participants_user_id_fkey;
    ALTER TABLE expense_participants RENAME COLUMN user_id TO member_id;
    ALTER TABLE expense_participants ADD CONSTRAINT expense_participants_expense_id_member_id_key
      UNIQUE (expense_id, member_id);
    ALTER TABLE expense_participants ADD CONSTRAINT fk_expense_participants_member
      FOREIGN KEY (member_id) REFERENCES group_members(id);

    -- balance_snapshots: rename user_id → member_id, move FK to group_members(id)
    ALTER TABLE balance_snapshots DROP CONSTRAINT balance_snapshots_group_id_user_id_key;
    ALTER TABLE balance_snapshots DROP CONSTRAINT balance_snapshots_user_id_fkey;
    ALTER TABLE balance_snapshots RENAME COLUMN user_id TO member_id;
    ALTER TABLE balance_snapshots ADD CONSTRAINT balance_snapshots_group_id_member_id_key
      UNIQUE (group_id, member_id);
    ALTER TABLE balance_snapshots ADD CONSTRAINT fk_balance_snapshots_member
      FOREIGN KEY (member_id) REFERENCES group_members(id);
    ```
  - Note: `expenses.created_by` is **not changed** — it stays `REFERENCES users(id)`.
  - Apply after V8: `docker exec pagamepobre-api-1 mvn -f /workspace/pom.xml flyway:migrate`
- [x] **Model: `ExpenseParticipant` — rename `userId` → `memberId`**
  - `api/.../expense/model/ExpenseParticipant.java`:
    ```java
    public record ExpenseParticipant(UUID id, UUID expenseId, UUID memberId) {}
    ```
- [x] **Model: `BalanceSnapshot` — rename `userId` → `memberId`**
  - `api/.../expense/model/BalanceSnapshot.java`:
    ```java
    public record BalanceSnapshot(UUID id, UUID groupId, UUID memberId, int netBalanceCents, Instant computedAt) {}
    ```
- [x] **DTO: `BalanceEntryResponse` — rename `userId` → `memberId`**
  - `api/.../expense/dto/BalanceEntryResponse.java`:
    ```java
    public record BalanceEntryResponse(String memberId, String displayName, int netBalanceCents) {}
    ```
- [x] `**GroupRepository`: add `isMemberById()**`
  - New method needed because `CreateExpense` and `UpdateExpense` now receive `payerId` as a `group_members.id` (not a user UUID), so the existing `isMember(groupId, userId)` can't be used to validate payers:
    ```java
    public boolean isMemberById(UUID groupId, UUID memberId) {
        Integer count = jdbc.queryForObject(
            "SELECT COUNT(*) FROM group_members WHERE id = :memberId AND group_id = :groupId AND status = 'approved'",
            new MapSqlParameterSource()
                .addValue("memberId", memberId)
                .addValue("groupId", groupId),
            Integer.class);
        return count != null && count > 0;
    }
    ```
- [x] `**ExpenseRepository`: update all affected methods**
  - `addParticipant()`: column `user_id` → `member_id`, field `participant.userId()` → `participant.memberId()`
  - `findParticipantsByExpenseId()`: `SELECT id, expense_id, member_id FROM ...`; `rs.getObject("member_id", UUID.class)`; constructs `new ExpenseParticipant(id, expenseId, memberId)`
  - `areAllApprovedMembers()`: change to validate by `group_members.id` instead of `user_id`:
    ```java
    public boolean areAllApprovedMembers(UUID groupId, List<UUID> memberIds) {
        Integer count = jdbc.queryForObject(
            "SELECT COUNT(DISTINCT id) FROM group_members WHERE group_id = :groupId AND id IN (:memberIds) AND status = 'approved'",
            new MapSqlParameterSource()
                .addValue("groupId", groupId)
                .addValue("memberIds", memberIds),
            Integer.class);
        return count != null && count == memberIds.size();
    }
    ```
  - `insertBalanceSnapshot()`: column `user_id` → `member_id`, param name `userId` → `memberId`:
    ```java
    public void insertBalanceSnapshot(UUID groupId, UUID memberId, int netBalanceCents, Instant computedAt) {
        jdbc.update("""
            INSERT INTO balance_snapshots (id, group_id, member_id, net_balance_cents, computed_at)
            VALUES (:id, :groupId, :memberId, :netBalanceCents, :computedAt)
            ON CONFLICT (group_id, member_id) DO UPDATE
            SET net_balance_cents = :netBalanceCents, computed_at = :computedAt
            """, ...);
    }
    ```
  - `findBalanceSnapshotsWithDisplayNames()`: change JOIN from `gm.user_id = bs.user_id` to `gm.id = bs.member_id`; change SELECT from `bs.user_id` to `bs.member_id`:
    ```sql
    SELECT bs.member_id, gm.display_name, bs.net_balance_cents
    FROM balance_snapshots bs
    JOIN group_members gm ON gm.id = bs.member_id
    WHERE bs.group_id = :groupId
    ORDER BY bs.net_balance_cents DESC
    ```
    Update `BalanceSnapshotEntry` inner record: `userId` → `memberId`.
  - **Expense list JOIN fix** — the two `findExpensePageBy`* queries that currently join `gm.user_id = e.payer_id`:
    ```sql
    -- OLD:
    LEFT JOIN group_members gm ON gm.user_id = e.payer_id AND gm.group_id = e.group_id
    -- NEW (simpler — payer_id is now group_members.id directly):
    LEFT JOIN group_members gm ON gm.id = e.payer_id
    ```
  - `findAllExpensesWithParticipants()`: the participant query selects `ep.user_id as participant_user_id` → rename to `ep.member_id as participant_member_id`; update the row mapper and `ExpenseWithParticipants` record:
    ```java
    private record ExpenseWithParticipants(UUID expenseId, UUID payerId, int amountCents, UUID participantMemberId) {}
    // and ExpenseWithAllParticipants similarly
    ```
- [x] `**CreateExpense` service: update payer validation**
  - Change `groupRepository.isMember(groupId, payerId)` → `groupRepository.isMemberById(groupId, payerId)` (payer is now identified by `group_members.id`)
  - `toResponse()`: `p.userId()` → `p.memberId()`
- [x] `**UpdateExpense` service: update payer validation**
  - Same change: `groupRepository.isMember(groupId, payerId)` → `groupRepository.isMemberById(groupId, payerId)`
  - Check for any `userId` references in participant handling; rename to `memberId`
- [x] `**GetGroupBalances` service: update BalanceSnapshotEntry mapping**
  - `entry.userId()` → `entry.memberId()` in the `BalanceEntryResponse` constructor call
- [x] **Update all expense tests to use `group_members.id`**
  - `ExpenseControllerTest`, `ExpenseUpdateControllerTest`, `ExpenseDeleteControllerTest`, `ExpenseListControllerTest`, `BalanceControllerTest`:
  - `createThreeMemberScenario()` must capture `group_members.id` for each user. Extend `TestUsers` record:
    ```java
    private record TestUsers(
        UUID groupId,
        String tokenA, String tokenB, String tokenC,
        UUID userIdA, UUID userIdB, UUID userIdC,      // still needed for auth/created_by assertions
        UUID memberIdA, UUID memberIdB, UUID memberIdC  // new: group_members.id for expense operations
    ) {}
    ```
    Fetch them after setup via JDBC:
    ```java
    UUID memberIdA = jdbcTemplate.queryForObject(
        "SELECT id FROM group_members WHERE group_id = ? AND user_id = ?",
        UUID.class, groupId, userIdA);
    UUID memberIdB = jdbcTemplate.queryForObject(
        "SELECT id FROM group_members WHERE group_id = ? AND user_id = ?",
        UUID.class, groupId, userIdB);
    UUID memberIdC = jdbcTemplate.queryForObject(
        "SELECT id FROM group_members WHERE group_id = ? AND user_id = ?",
        UUID.class, groupId, userIdC);
    ```
  - Replace all `users.userIdA` / `users.userIdB` / `users.userIdC` in expense request bodies (`payerId`, `participantIds`) with `users.memberIdA` / `users.memberIdB` / `users.memberIdC`
  - Update JDBC assertions: `SELECT payer_id FROM expenses WHERE id = ?` now returns a `group_members.id`; compare against `users.memberIdA`
  - Update JDBC assertions on `expense_participants`: column is now `member_id`
  - Update JDBC assertions on `balance_snapshots`: column is now `member_id`
  - `BalanceControllerTest`: `$.entries[*].userId` assertions → `$.entries[*].memberId`

## Dev Notes

### Why `RosterEntry.id` (not `userId`) is the stable roster key

Ghost members don't have a `userId`. The client needs a stable React key per roster row. `group_members.id` is the permanent row identifier and is always non-null. The `userId` field in `RosterMemberResponse` becomes a separate concern used only by the expense form for `payerId`/`participantIds`.

### `InviteTokenRepository.findGroupByToken()` — `List.of()` placeholder

The repository now passes `List.of()` as the third `InvitePreview` arg. The service enriches it before returning. This is intentional — `InviteJoinService.requestJoin()` also calls `findGroupByToken()` but only needs `groupId`; it never reads `unlinkedMembers`.

### `DuplicateKeyException` for display name — no service catch needed

When `GroupRepository.addGhostMember()` is called with a duplicate display name, the DB throws a `DuplicateKeyException`. The existing `GlobalExceptionHandler.handleDuplicateKey()` already checks for `idx_group_members_group_display_name_unique` in the exception message and returns `DISPLAY_NAME_TAKEN`. No catch is needed in the service.

### `claimGhostMember()` UPDATE semantics

`WHERE user_id IS NULL` is the idempotency guard. Only one caller can win the UPDATE race — the second caller gets 0 rows. The service then distinguishes "member not found" vs "already claimed" by checking `findMemberById()`. This two-step check is safe since declining is not concurrent with claiming.

### `expenses.created_by` stays as `users.id`

`created_by` records which authenticated user submitted the expense. This is always a real user — ghost members cannot call the API. The column is used for edit/delete authorization and must remain a `users.id` FK. No migration for this column.

### Expense test helper migration

All expense test classes share a `createThreeMemberScenario()` pattern (or equivalent). After V9, `payerId` and `participantIds` sent to the expense API are `group_members.id` values. The helper must capture member IDs via JDBC after creating the scenario. This is a cross-cutting change across all 5 expense test classes.

### `BalanceCalculator` — no change

`BalanceCalculator.computeNetBalances()` works with `Map<UUID, Integer>` keyed by the payer/participant ID. After the migration those UUIDs are `group_members.id` values, but the algorithm is ID-agnostic. No code change needed.

### `TestDbTruncator` — no change needed

No new tables are introduced. The existing truncation order remains valid.

### Migration V8 constraint rename

The `UNIQUE (group_id, user_id)` inline constraint from V2 is named `group_members_group_id_user_id_key` by PostgreSQL (auto-generated from table + column names). The partial index replacement `idx_group_members_group_user_unique` follows the project naming convention `idx_{table}_{columns}`.

## Dev Agent Record

### Agent Model Used

deepseek-v4-pro (via opencode)

### Completion Notes List

- Created V8 migration: `group_members.user_id` made nullable with partial unique index for linked members
- Created V9 migration: converted expense FK references (payer_id, participant member_id, balance_snapshot member_id) from `users.id` to `group_members.id` with data migration
- Created V10 migration: added ON DELETE CASCADE to new member FKs for group purge compatibility
- Updated `RosterEntry` model: added `id` (group_members PK) as first field, `userId` now nullable
- Created `GhostMember` model record for invite preview
- Updated `InvitePreview` model: added `unlinkedMembers` list field
- Updated `RosterMemberResponse` DTO: added `userId` field (nullable for ghosts)
- Updated `InvitePreviewResponse` DTO: added `unlinkedMembers` list
- Created DTOs: `UnlinkedMemberResponse`, `AddGhostMemberRequest`, `AddedGhostMemberResponse`, `ClaimGhostMemberRequest`
- Created exceptions: `GhostMemberAlreadyClaimedException`, `PendingJoinExistsException`
- Extended `ApiErrorCode` enum with `GHOST_MEMBER_ALREADY_CLAIMED` and `PENDING_JOIN_EXISTS`
- Registered new exception handlers in `GlobalExceptionHandler`
- Updated `GroupRepository`: modified `findApprovedMembers()` to include `id`, added `addGhostMember()`, `findUnlinkedMembers()`, `claimGhostMember()`, `isMemberById()`
- Updated `MembershipService`: updated roster mapping, added `addGhostMember()` with membership check
- Updated `InviteJoinService`: enriched `getGroupPreview()` with unlinked members, added `claimGhostMember()` with conflict handling
- Updated `MemberController`: added `POST /api/v1/groups/{groupId}/members` endpoint
- Updated `InviteController`: updated preview response mapping, added `POST /api/v1/invites/{token}/claim` endpoint
- Updated expense models: `ExpenseParticipant.userId` → `memberId`, `BalanceSnapshot.userId` → `memberId`
- Updated `BalanceEntryResponse.userId` → `memberId`
- Updated `ExpenseRepository`: all SQL queries and record fields from user_id to member_id
- Updated `CreateExpense`/`UpdateExpense`/`GetGroupBalances` services for member_id references
- Created `GhostMemberControllerTest` with 12 test methods covering all ACs
- Updated existing tests for roster (userId field), invite preview (unlinkedMembers), and all 5 expense test classes to use `group_members.id`
- All 152 tests pass (0 failures, 0 errors)

### File List

- `api/src/main/resources/db/migration/V8__make_group_members_user_id_nullable.sql` (new)
- `api/src/main/resources/db/migration/V9__expense_references_group_members.sql` (new)
- `api/src/main/resources/db/migration/V10__add_cascade_to_member_fks.sql` (new)
- `api/src/main/java/com/pagamepobre/api/group/model/RosterEntry.java` (modified)
- `api/src/main/java/com/pagamepobre/api/group/model/GhostMember.java` (new)
- `api/src/main/java/com/pagamepobre/api/group/model/InvitePreview.java` (modified)
- `api/src/main/java/com/pagamepobre/api/group/dto/RosterMemberResponse.java` (modified)
- `api/src/main/java/com/pagamepobre/api/group/dto/InvitePreviewResponse.java` (modified)
- `api/src/main/java/com/pagamepobre/api/group/dto/UnlinkedMemberResponse.java` (new)
- `api/src/main/java/com/pagamepobre/api/group/dto/AddGhostMemberRequest.java` (new)
- `api/src/main/java/com/pagamepobre/api/group/dto/AddedGhostMemberResponse.java` (new)
- `api/src/main/java/com/pagamepobre/api/group/dto/ClaimGhostMemberRequest.java` (new)
- `api/src/main/java/com/pagamepobre/api/exception/GhostMemberAlreadyClaimedException.java` (new)
- `api/src/main/java/com/pagamepobre/api/exception/PendingJoinExistsException.java` (new)
- `api/src/main/java/com/pagamepobre/api/auth/dto/ApiErrorCode.java` (modified)
- `api/src/main/java/com/pagamepobre/api/config/GlobalExceptionHandler.java` (modified)
- `api/src/main/java/com/pagamepobre/api/group/repository/GroupRepository.java` (modified)
- `api/src/main/java/com/pagamepobre/api/group/repository/InviteTokenRepository.java` (modified)
- `api/src/main/java/com/pagamepobre/api/group/service/MembershipService.java` (modified)
- `api/src/main/java/com/pagamepobre/api/group/service/InviteJoinService.java` (modified)
- `api/src/main/java/com/pagamepobre/api/group/controller/MemberController.java` (modified)
- `api/src/main/java/com/pagamepobre/api/group/controller/InviteController.java` (modified)
- `api/src/main/java/com/pagamepobre/api/expense/model/ExpenseParticipant.java` (modified)
- `api/src/main/java/com/pagamepobre/api/expense/model/BalanceSnapshot.java` (modified)
- `api/src/main/java/com/pagamepobre/api/expense/dto/BalanceEntryResponse.java` (modified)
- `api/src/main/java/com/pagamepobre/api/expense/repository/ExpenseRepository.java` (modified)
- `api/src/main/java/com/pagamepobre/api/expense/service/CreateExpense.java` (modified)
- `api/src/main/java/com/pagamepobre/api/expense/service/UpdateExpense.java` (modified)
- `api/src/main/java/com/pagamepobre/api/expense/service/GetGroupBalances.java` (modified)
- `api/src/test/java/com/pagamepobre/api/functional/group/controller/GhostMemberControllerTest.java` (new)
- `api/src/test/java/com/pagamepobre/api/functional/group/controller/InviteControllerTest.java` (modified)
- `api/src/test/java/com/pagamepobre/api/functional/group/controller/MemberControllerTest.java` (modified)
- `api/src/test/java/com/pagamepobre/api/functional/expense/controller/ExpenseControllerTest.java` (modified)
- `api/src/test/java/com/pagamepobre/api/functional/expense/controller/ExpenseUpdateControllerTest.java` (modified)
- `api/src/test/java/com/pagamepobre/api/functional/expense/controller/ExpenseDeleteControllerTest.java` (modified)
- `api/src/test/java/com/pagamepobre/api/functional/expense/controller/ExpenseListControllerTest.java` (modified)
- `api/src/test/java/com/pagamepobre/api/functional/expense/controller/BalanceControllerTest.java` (modified)
- `api/src/test/java/com/pagamepobre/api/functional/group/controller/GroupPurgeJobTest.java` (modified)

## Change Log

- 2026-05-11: Implemented ghost members (add and claim), expense FK migration to group_members, V8-V10 migrations, all 152 tests pass

