# Story 3.4-api: Remove expense per product rules — API

Status: done

## Story

As an API service,
I want to allow any approved group member to delete an expense, let `ON DELETE CASCADE` clean up its participants, recompute the balance snapshot in the same transaction, and return 204 No Content,
so that invalid entries can leave the group ledger cleanly and balances stay consistent (FR15; backend for 3.4-web).

## Split note

- **This file** owns: `deleteExpense` repository method, `DeleteExpense` service, `DELETE /{expenseId}` controller endpoint, README update, and functional endpoint tests.
- **PWA** (delete button on every expense row, `DeleteExpenseDialog`, `deleteExpense` API call, locale keys) lives in `3-4-web-remove-expense-per-product-rules.md`.
- **Order:** Ship **3.4-api** first — web depends on the stable `DELETE` endpoint.
- **Depends on:** 3.1-api (`ExpenseRepository`, `BalanceRecomputer`, V5 schema ON DELETE CASCADE), 3.3-api (`findByIdInGroup`, `GroupRepository.isMember`, 403-before-404 pattern).

## Product rules (single source of truth for API + UI copy)

- **Who may delete:** Any approved group member. No creator restriction — all members have equal rights. (Aligned with 3.3 edit rules.)
- **Time limit:** None.
- **Approach:** Hard delete — `DELETE FROM expenses WHERE id = :expenseId`. `expense_participants` are removed automatically via `ON DELETE CASCADE` (V5 schema). No tombstone.

## Acceptance Criteria

1. **Given** a valid Bearer for an approved group member,
   **When** I `DELETE /api/v1/groups/{groupId}/expenses/{expenseId}`,
   **Then** the API returns `204 No Content`, the `expenses` row is removed, `expense_participants` rows for that expense are removed (via CASCADE), and `balance_snapshots` are recomputed — all in one `@Transactional` boundary.
2. **And** `DELETE .../expenses/{expenseId}` returns `403 FORBIDDEN` (code `FORBIDDEN`, message `caller_not_group_member`) when the authenticated user is not an approved group member (403-before-404 pattern).
3. **And** `DELETE .../expenses/{expenseId}` returns `404 NOT_FOUND` (code `NOT_FOUND`, message `expense_not_found`) when no expense with `expenseId` exists in `groupId` — checked after membership is confirmed.
4. **And** `DELETE .../expenses/{expenseId}` returns `401 UNAUTHORIZED` when Bearer is missing or invalid.
5. **And** after deletion, `GET /api/v1/groups/{groupId}/expenses` does not include the deleted expense.
6. **And** after deleting the only expense in a group, the `balance_snapshots` table has zero rows for that group.
7. **And** the endpoint is documented in README (path, authorization rule, 204 response, all error codes).

## Tasks / Subtasks

- [x] **Repository: `deleteExpense` method** (AC: #1)
  - [x] Add to `ExpenseRepository.java`:
    ```java
    public void deleteExpense(UUID expenseId) {
        jdbc.update(
            "DELETE FROM expenses WHERE id = :expenseId",
            new MapSqlParameterSource("expenseId", expenseId));
    }
    ```
  - [x] Do NOT call `deleteParticipantsForExpense` before this — `expense_participants` rows are removed automatically via `ON DELETE CASCADE` defined in V5 schema.

- [x] **Service: `DeleteExpense`** (AC: #1–#6)
  - [x] Create `api/src/main/java/com/pagamepobre/api/expense/service/DeleteExpense.java`:
    ```java
    package com.pagamepobre.api.expense.service;

    import com.pagamepobre.api.exception.ForbiddenException;
    import com.pagamepobre.api.exception.NotFoundException;
    import com.pagamepobre.api.expense.repository.ExpenseRepository;
    import com.pagamepobre.api.group.repository.GroupRepository;
    import org.springframework.stereotype.Service;
    import org.springframework.transaction.annotation.Transactional;

    import java.util.UUID;

    @Service
    public class DeleteExpense {

        private final ExpenseRepository expenseRepository;
        private final GroupRepository groupRepository;
        private final BalanceRecomputer balanceRecomputer;

        public DeleteExpense(ExpenseRepository expenseRepository, GroupRepository groupRepository, BalanceRecomputer balanceRecomputer) {
            this.expenseRepository = expenseRepository;
            this.groupRepository = groupRepository;
            this.balanceRecomputer = balanceRecomputer;
        }

        @Transactional
        public void execute(UUID groupId, UUID expenseId, UUID authenticatedUserId) {
            if (!groupRepository.isMember(groupId, authenticatedUserId)) {
                throw new ForbiddenException("caller_not_group_member");
            }

            expenseRepository.findByIdInGroup(expenseId, groupId)
                .orElseThrow(() -> new NotFoundException("expense_not_found"));

            expenseRepository.deleteExpense(expenseId);
            balanceRecomputer.recompute(groupId);
        }
    }
    ```

- [x] **Controller: `DELETE /{expenseId}`** (AC: #1, #4)
  - [x] Add `DeleteMapping` to the imports in `ExpenseController.java`
  - [x] Add `DeleteExpense deleteExpenseService` field — name it `deleteExpenseService` (not `deleteExpense`) to avoid a name collision with the controller method `delete`
  - [x] Add `DeleteExpense deleteExpenseService` to the constructor parameter list and assignment
  - [x] Add endpoint:
    ```java
    // TODO(story-6.2): rate limit — write-operation policy
    @DeleteMapping("/{expenseId}")
    public ResponseEntity<Void> delete(
            @PathVariable UUID groupId,
            @PathVariable UUID expenseId,
            Authentication auth) {
        UUID authenticatedUserId = UUID.fromString(auth.getName());
        deleteExpenseService.execute(groupId, expenseId, authenticatedUserId);
        return ResponseEntity.noContent().build();
    }
    ```

- [x] **README** (AC: #7)
  - [x] Add `DELETE /api/v1/groups/{groupId}/expenses/{expenseId}` section:
    - Auth: Bearer required
    - Authorization: any approved group member
    - Response: 204 No Content
    - Errors: 401 (missing/invalid token), 403 `FORBIDDEN` / `caller_not_group_member` (not a member), 404 `NOT_FOUND` / `expense_not_found` (expense not in this group)

- [x] **Functional endpoint tests** (AC: #1–#6)
  - [x] Test class: `src/test/java/com/pagamepobre/api/functional/expense/controller/ExpenseDeleteControllerTest.java`
  - [x] Test setup: group with 2 approved members A and B; A creates one expense
  - [x] `@BeforeEach` truncation (FK-safe order): `balance_snapshots`, `expense_participants`, `expenses`, `group_members`, `groups`, `users`
  - [x] Test cases:
    1. `creator_can_delete_own_expense_returns_204` — A deletes their expense; assert 204; assert expense row gone from DB; assert `expense_participants` rows gone; assert `balance_snapshots` count for group = 0
    2. `non_creator_approved_member_can_delete_expense_returns_204` — B deletes A's expense → 204; confirms no creator restriction
    3. `non_member_cannot_delete_returns_403` — user not in group → 403, JSON message `caller_not_group_member`
    4. `unknown_expense_returns_404` — valid member, non-existent `expenseId` → 404, JSON message `expense_not_found`
    5. `expense_from_different_group_returns_404` — member of group A uses `expenseId` from group B → 404
    6. `delete_without_bearer_returns_401`
    7. `deleted_expense_not_in_list` — delete expense, then `GET .../expenses`; assert `$.items` is empty array
    8. `balance_snapshots_empty_after_last_expense_deleted` — assert `SELECT COUNT(*) FROM balance_snapshots WHERE group_id = ?` = 0

## Dev Notes

### Authorization order

```
1. isMember(groupId, authenticatedUserId)  → false → 403 caller_not_group_member
2. findByIdInGroup(expenseId, groupId)      → empty → 404 expense_not_found
3. @Transactional: deleteExpense(expenseId) [CASCADE removes expense_participants]
                   balanceRecomputer.recompute(groupId)
4. Return 204 No Content
```

### Why no `deleteParticipantsForExpense` call

V5 migration defines:
```sql
CREATE TABLE expense_participants (
    expense_id  UUID  NOT NULL REFERENCES expenses(id) ON DELETE CASCADE,
    ...
);
```
Deleting the `expenses` row automatically removes all its `expense_participants` rows. Do NOT call `deleteParticipantsForExpense` first — it's an unnecessary extra round-trip and the pattern used by `UpdateExpense` (which does call it) only applies when replacing participants, not removing them.

### Field naming: avoid `deleteExpense` name collision in controller

The injected service field must be named `deleteExpenseService` (or similar). If you name it `deleteExpense`, Java will complain about a clash between the field name and the method name `delete` in the same class when building the response. Using `deleteExpenseService` follows the same pragmatic disambiguation used for complex field names in this project.

### `BalanceRecomputer.recompute` with no remaining expenses

When the last expense in a group is deleted, `findAllExpensesWithParticipants(groupId)` returns an empty list. `BalanceCalculator.computeNetBalances([])` returns an empty map. `recompute` then:
1. `deleteBalanceSnapshotsForGroup(groupId)` — removes all snapshot rows
2. Iterates empty map — inserts nothing

Result: zero `balance_snapshots` rows for the group. This is correct — no expenses, no balances.

### No Flyway migration needed

Hard delete of an expense row + CASCADE cleanup requires no schema change. V5 already has the correct `ON DELETE CASCADE` on `expense_participants.expense_id`.

### Architecture compliance

- `controller → service → repository` only; SQL stays in `ExpenseRepository`
- `@Transactional` on `DeleteExpense.execute`
- `NamedParameterJdbcTemplate` with named params
- `DeleteExpense` is `@Service` — service-per-use-case pattern
- No JPA/Hibernate

### References

- [Source: `_bmad-output/planning-artifacts/epics.md` — Epic 3 Story 3.4]
- [Source: `_bmad-output/planning-artifacts/prd.md` — FR15]
- [Source: `_bmad-output/planning-artifacts/architecture.md` — `@Transactional`, service-per-use-case, 403-before-404, layering]
- [Source: `api/src/main/java/com/pagamepobre/api/expense/controller/ExpenseController.java`]
- [Source: `api/src/main/java/com/pagamepobre/api/expense/repository/ExpenseRepository.java`]
- [Source: `api/src/main/java/com/pagamepobre/api/expense/service/UpdateExpense.java` — 403-before-404 pattern, `@Transactional` structure to mirror]
- [Source: `api/src/main/java/com/pagamepobre/api/expense/service/BalanceRecomputer.java`]
- [Source: `api/src/main/resources/db/migration/V5__create_expenses.sql` — `ON DELETE CASCADE` on `expense_participants.expense_id`]
- [Source: `_bmad-output/implementation-artifacts/3-3-api-edit-expense-per-product-rules.md` — product rules, `findByIdInGroup`, authorization pattern]

## Dev Agent Record

### Agent Model Used

claude-sonnet-4-6 / deepseek-v4-pro

### Debug Log References

- Build warning: `UnusedVariable` for `found` in `DeleteExpense.execute` — suppressed with `@SuppressWarnings("unused")`. ErrorProne's `ReturnValueIgnored` check on `orElseThrow` required assignment to a variable; the variable is intentionally unused since only existence checking is needed.
- `findByIdInGroup` returns `Expense` which includes `updatedAt` column; the `findById` method (used elsewhere) does not include `updatedAt`. Both methods were left unchanged — the `findByIdInGroup` query maps `updated_at` correctly.

### Completion Notes List

- Added `deleteExpense(UUID expenseId)` method to `ExpenseRepository` — single `DELETE` statement, relies on DB-level `ON DELETE CASCADE` for `expense_participants`.
- Created `DeleteExpense` service class following `UpdateExpense` pattern: 403-before-404 authorization, `@Transactional` boundary, `balanceRecomputer.recompute` after deletion.
- Added `DELETE /{expenseId}` endpoint to `ExpenseController` with field named `deleteExpenseService` to avoid name collision.
- Documented DELETE endpoint in README API contract reference section.
- Created `ExpenseDeleteControllerTest` with 8 functional endpoint tests covering: 204 happy path (creator + non-creator), 403 non-member, 404 unknown expense + cross-group, 401 unauth, GET list exclusion, balance snapshots emptied.
- Full test suite: 131 tests pass, 0 failures, 0 errors, 0 skipped.

### File List

- `api/src/main/java/com/pagamepobre/api/expense/repository/ExpenseRepository.java` (modified)
- `api/src/main/java/com/pagamepobre/api/expense/service/DeleteExpense.java` (new)
- `api/src/main/java/com/pagamepobre/api/expense/controller/ExpenseController.java` (modified)
- `README.md` (modified)
- `api/src/test/java/com/pagamepobre/api/functional/expense/controller/ExpenseDeleteControllerTest.java` (new)
