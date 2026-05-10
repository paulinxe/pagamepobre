# Story 4.1-api: Who-owes-whom balance view — API

Status: done

## Story

As an API service,
I want to expose an endpoint that returns the materialized balance snapshot for a group (with member display names),
so that clients can display who owes whom without recomputing the ledger on demand (FR17; backend for 4-1-web).

## Split note

- **This file** owns: `findBalanceSnapshotsWithDisplayNames` repository method, `BalanceEntryResponse` + `GroupBalancesResponse` DTOs, `GetGroupBalances` service, `BalanceController`, and `BalanceControllerTest`.
- **PWA** (rendering the balance panel) lives in `4-1-web-who-owes-whom-balance-view.md`.
- **Order:** Ship **4-1-api** first — the web story depends on `GET /api/v1/groups/{groupId}/balances` being stable.
- **Depends on:** 3-1-api (balance_snapshots schema and write path), 3-1-api–3-5-api (all expense mutation paths that call `BalanceRecomputer.recompute()`, keeping snapshot up to date).

## Acceptance Criteria

1. **Given** an approved group member with a valid Bearer token calls `GET /api/v1/groups/{groupId}/balances`,
   **When** the group has expenses (and thus balance snapshot rows),
   **Then** the API returns `200` with `{ "entries": [...] }` where each entry has `userId`, `displayName`, and `netBalanceCents`; entries are sorted by `netBalanceCents DESC` (most positive first).

2. **And** when the group has no expenses (no snapshot rows), the API returns `200` with `{ "entries": [] }`.

3. **And** when the caller is not an approved group member, the API returns `403` with a stable `{ "code": "forbidden", ... }` body.

4. **And** `netBalanceCents` reflects the materialized snapshot value written by `BalanceRecomputer` — it is **not** recomputed on-the-fly at read time.

5. **And** `displayName` comes from `group_members.display_name` for the same group (joining on `user_id`).

## Tasks / Subtasks

- [x] **Repository: `findBalanceSnapshotsWithDisplayNames`** (AC: #1, #2, #4, #5)
  - [x] Add an inner record to `ExpenseRepository`:
    ```java
    public record BalanceSnapshotEntry(UUID userId, String displayName, int netBalanceCents) {}
    ```
  - [x] Add method `findBalanceSnapshotsWithDisplayNames(UUID groupId)` returning `List<BalanceSnapshotEntry>`:
    ```java
    public List<BalanceSnapshotEntry> findBalanceSnapshotsWithDisplayNames(UUID groupId) {
        return jdbc.query(
            """
                SELECT bs.user_id, gm.display_name, bs.net_balance_cents
                FROM balance_snapshots bs
                JOIN group_members gm ON gm.user_id = bs.user_id AND gm.group_id = bs.group_id
                WHERE bs.group_id = :groupId
                ORDER BY bs.net_balance_cents DESC
                """,
            new MapSqlParameterSource("groupId", groupId),
            (rs, rowNum) -> new BalanceSnapshotEntry(
                rs.getObject("user_id", UUID.class),
                rs.getString("display_name"),
                rs.getInt("net_balance_cents")
            ));
    }
    ```
  - [x] SQL joins `balance_snapshots bs` with `group_members gm` using **both** `user_id` and `group_id` — prevents cross-group display name leakage if the same user is in multiple groups.
  - [x] `ORDER BY net_balance_cents DESC` so the client sees creditors first.

- [x] **DTOs: `BalanceEntryResponse` and `GroupBalancesResponse`** (AC: #1, #2)
  - [x] Create `api/src/main/java/com/pagamepobre/api/expense/dto/BalanceEntryResponse.java`:
    ```java
    package com.pagamepobre.api.expense.dto;

    public record BalanceEntryResponse(
        String userId,
        String displayName,
        int netBalanceCents
    ) {}
    ```
  - [x] Create `api/src/main/java/com/pagamepobre/api/expense/dto/GroupBalancesResponse.java`:
    ```java
    package com.pagamepobre.api.expense.dto;

    import java.util.List;

    public record GroupBalancesResponse(List<BalanceEntryResponse> entries) {}
    ```
  - [x] `netBalanceCents` is `int` — matches the `INTEGER` column in `balance_snapshots` and the `int` type in `BalanceSnapshot` model.

- [x] **Service: `GetGroupBalances`** (AC: #1, #2, #3, #4, #5)
  - [x] Create `api/src/main/java/com/pagamepobre/api/expense/service/GetGroupBalances.java`:
    ```java
    package com.pagamepobre.api.expense.service;

    import com.pagamepobre.api.exception.ForbiddenException;
    import com.pagamepobre.api.expense.dto.BalanceEntryResponse;
    import com.pagamepobre.api.expense.dto.GroupBalancesResponse;
    import com.pagamepobre.api.expense.repository.ExpenseRepository;
    import com.pagamepobre.api.expense.repository.ExpenseRepository.BalanceSnapshotEntry;
    import com.pagamepobre.api.group.repository.GroupRepository;
    import org.springframework.stereotype.Service;

    import java.util.List;
    import java.util.UUID;

    @Service
    public class GetGroupBalances {

        private final ExpenseRepository expenseRepository;
        private final GroupRepository groupRepository;

        public GetGroupBalances(ExpenseRepository expenseRepository, GroupRepository groupRepository) {
            this.expenseRepository = expenseRepository;
            this.groupRepository = groupRepository;
        }

        public GroupBalancesResponse execute(UUID groupId, UUID authenticatedUserId) {
            if (!groupRepository.isMember(groupId, authenticatedUserId)) {
                throw new ForbiddenException("forbidden");
            }

            List<BalanceSnapshotEntry> entries = expenseRepository.findBalanceSnapshotsWithDisplayNames(groupId);

            List<BalanceEntryResponse> dtos = entries.stream()
                .map(e -> new BalanceEntryResponse(e.userId().toString(), e.displayName(), e.netBalanceCents()))
                .toList();

            return new GroupBalancesResponse(dtos);
        }
    }
    ```
  - [x] Authorization uses `groupRepository.isMember()` — same check as `ListExpenses.execute()`. This method checks `status = 'approved'` so pending members are also rejected (AC: #3).
  - [x] **No `@Transactional`** — this is a read-only path that fetches pre-computed data; no write or snapshot recompute involved.

- [x] **Controller: `BalanceController`** (AC: #1, #2, #3)
  - [x] Create `api/src/main/java/com/pagamepobre/api/expense/controller/BalanceController.java`:
    ```java
    package com.pagamepobre.api.expense.controller;

    import com.pagamepobre.api.expense.dto.GroupBalancesResponse;
    import com.pagamepobre.api.expense.service.GetGroupBalances;
    import org.springframework.http.ResponseEntity;
    import org.springframework.security.core.Authentication;
    import org.springframework.web.bind.annotation.GetMapping;
    import org.springframework.web.bind.annotation.PathVariable;
    import org.springframework.web.bind.annotation.RequestMapping;
    import org.springframework.web.bind.annotation.RestController;

    import java.util.UUID;

    @RestController
    @RequestMapping("/api/v1/groups/{groupId}/balances")
    public class BalanceController {

        private final GetGroupBalances getGroupBalances;

        public BalanceController(GetGroupBalances getGroupBalances) {
            this.getGroupBalances = getGroupBalances;
        }

        @GetMapping
        public ResponseEntity<GroupBalancesResponse> getBalances(
                @PathVariable UUID groupId,
                Authentication auth) {
            UUID authenticatedUserId = UUID.fromString(auth.getName());
            return ResponseEntity.ok(getGroupBalances.execute(groupId, authenticatedUserId));
        }
    }
    ```
  - [x] The `TODO(story-6.2)` rate limit comment is consistent with all other controllers in this project.

- [x] **Tests: `BalanceControllerTest`** (AC: #1, #2, #3, #4)
  - [x] Create `api/src/test/java/com/pagamepobre/api/functional/expense/controller/BalanceControllerTest.java` following the exact same test setup pattern as `ExpenseListControllerTest`.
  - [x] `@SpringBootTest(properties = "app.jwt.secret=test-secret-at-least-32-bytes-ok!")` + `@AutoConfigureMockMvc`
  - [x] `@BeforeEach` calls `TestDbTruncator.truncateAll(jdbcTemplate)`
  - [x] Test methods (snake_case names per project convention):
    1. `returns_200_with_empty_entries_when_group_has_no_expenses` — create group + approved member, call `GET /balances` → `$.entries` is array with length 0 (AC: #2)
    2. `returns_balances_sorted_by_net_desc` — two-member group, A pays 1000 for A+B → A net=+500, B net=-500; assert `$.entries[0].netBalanceCents = 500` and `$.entries[1].netBalanceCents = -500`; assert `$.entries[0].displayName` matches A's display name (AC: #1, #4, #5)
    3. `returns_403_when_caller_is_not_a_member` — create group, register non-member user, call `GET /balances` with non-member token → 403 (AC: #3)
  - [x] Re-use the same helper methods pattern from `ExpenseListControllerTest` for user registration, group creation, and member addition via HTTP or direct JDBC inserts (whichever is established in the test file).

## Dev Notes

### No Flyway migration needed

The `balance_snapshots` table already exists (created in `V5__create_expenses.sql`). No schema changes required.

### Why `expense.controller` package for `BalanceController`

The balance domain is co-located with the expense domain in this project: `BalanceSnapshot` model, `BalanceCalculator`, and `BalanceRecomputer` are all under `com.pagamepobre.api.expense.*`. Placing `BalanceController` and `GetGroupBalances` in the same package tree is consistent and avoids creating a thin single-class package.

### Authorization: `groupRepository.isMember()` checks `status = 'approved'`

The SQL in `GroupRepository.isMember()` is:
```sql
SELECT COUNT(*) FROM group_members WHERE group_id = :groupId AND user_id = :userId AND status = 'approved'
```
This means pending members are correctly rejected (they get 403, not 200). This is the same behavior as expense list reads.

### `BalanceSnapshotEntry` as an inner record of `ExpenseRepository`

Following the existing pattern in `ExpenseRepository` (which already has `ExpensePageRow`, `ExpenseWithAllParticipants`, `ExpenseWithParticipants` as inner records/classes), `BalanceSnapshotEntry` should be an inner `public record` of `ExpenseRepository`. This keeps all JDBC-level types co-located with their query.

### `netBalanceCents` is `int`, not `long`

The `balance_snapshots.net_balance_cents` column is `INTEGER` (not `BIGINT`). The `BalanceSnapshot` model already uses `int netBalanceCents`. The DTO and record should match: `int`, not `long`. This differs from `totalAmountCents` in the expense list (which is `long` because `SUM(INTEGER)` returns `BIGINT`).

### Join uses both `user_id` AND `group_id`

```sql
JOIN group_members gm ON gm.user_id = bs.user_id AND gm.group_id = bs.group_id
```
The `AND gm.group_id = bs.group_id` condition is critical: it prevents fetching the display name from a different group if the same user has different display names in different groups.

### Architecture compliance

- SQL only in `ExpenseRepository` — no SQL in service.
- `GetGroupBalances` is `@Service` annotated.
- `controller → service → repository` layering preserved.
- `GroupBalancesResponse` and `BalanceEntryResponse` are records in `expense.dto` package.
- DTOs use `String` for UUIDs (`.toString()` in service), consistent with all other DTOs in this project.
- No `@Transactional` on a read-only service — consistent with `ListExpenses`.

### Test setup: create two-member scenario

The "returns_balances_sorted_by_net_desc" test needs:
1. Register userA (POST /register) → save `userIdA` and `tokenA`
2. Register userB (POST /register) → save `userIdB` and `tokenB`
3. Create group as userA → save `groupId`
4. Approve userB into the group (direct JDBC insert into `group_members`, or via invite flow)
5. Create expense via POST /expenses with A as payer, A+B as participants, amount 1000 cents
6. GET /balances → verify A: +500, B: -500, sorted desc

The direct JDBC approach for adding a member (used in other test files) is faster than the full invite flow.

### References

- [Source: `_bmad-output/planning-artifacts/epics.md` — Epic 4 Story 4.1]
- [Source: `_bmad-output/planning-artifacts/prd.md` — FR17]
- [Source: `api/src/main/resources/db/migration/V5__create_expenses.sql` — balance_snapshots schema]
- [Source: `api/src/main/java/com/pagamepobre/api/expense/model/BalanceSnapshot.java` — model type, `int netBalanceCents`]
- [Source: `api/src/main/java/com/pagamepobre/api/expense/service/BalanceRecomputer.java` — recompute call sites]
- [Source: `api/src/main/java/com/pagamepobre/api/expense/service/ListExpenses.java` — auth pattern: `groupRepository.isMember()` + `ForbiddenException`]
- [Source: `api/src/main/java/com/pagamepobre/api/expense/repository/ExpenseRepository.java` — repository pattern, inner records]
- [Source: `api/src/main/java/com/pagamepobre/api/group/repository/GroupRepository.java` — `isMember()` SQL (line 68–76)]
- [Source: `api/src/test/java/com/pagamepobre/api/functional/expense/controller/ExpenseListControllerTest.java` — test class structure]
- [Source: `api/src/test/java/com/pagamepobre/api/functional/TestDbTruncator.java` — truncation helper]
- [Source: `_bmad-output/implementation-artifacts/3-5-api-group-expense-total.md` — previous story learnings]

## Dev Agent Record

### Agent Model Used

deepseek-v4-pro

### Debug Log References

### Completion Notes List

- ✅ **Repository:** Added `BalanceSnapshotEntry` inner record and `findBalanceSnapshotsWithDisplayNames(UUID groupId)` method to `ExpenseRepository`. Query joins `balance_snapshots` with `group_members` on both `user_id` AND `group_id`, ordered by `net_balance_cents DESC`.
- ✅ **DTOs:** Created `BalanceEntryResponse(userId, displayName, netBalanceCents)` and `GroupBalancesResponse(entries)` records in `expense.dto` package. UUIDs serialized as `String`, `netBalanceCents` is `int`.
- ✅ **Service:** Created `GetGroupBalances` service with constructor injection, `groupRepository.isMember()` auth check (throws `ForbiddenException`), and repository call. No `@Transactional` — read-only path.
- ✅ **Controller:** Created `BalanceController` at `GET /api/v1/groups/{groupId}/balances`, extracts `UUID` from `Authentication.auth.getName()`.
- ✅ **Tests:** Created `BalanceControllerTest` with 3 test methods — empty group returns empty entries, balance sorting with display names, and 403 for non-members. All 137 tests pass (0 failures).

### File List

- `api/src/main/java/com/pagamepobre/api/expense/repository/ExpenseRepository.java`
- `api/src/main/java/com/pagamepobre/api/expense/dto/BalanceEntryResponse.java`
- `api/src/main/java/com/pagamepobre/api/expense/dto/GroupBalancesResponse.java`
- `api/src/main/java/com/pagamepobre/api/expense/service/GetGroupBalances.java`
- `api/src/main/java/com/pagamepobre/api/expense/controller/BalanceController.java`
- `api/src/test/java/com/pagamepobre/api/functional/expense/controller/BalanceControllerTest.java`
- `_bmad-output/implementation-artifacts/4-1-api-who-owes-whom-balance-view.md`
