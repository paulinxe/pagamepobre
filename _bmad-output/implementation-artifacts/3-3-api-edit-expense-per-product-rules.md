# Story 3.3-api: Edit expense per product rules — API

Status: done

## Story

As an API service,
I want to allow any approved group member to update an expense's amount, description, payer, and participants, recompute the balance snapshot in the same transaction, and record when the update happened,
so that the group ledger stays authoritative after corrections and clients can tell whether an expense has been edited (FR14; backend for 3.3-web).

## Split note

- **This file** owns: Flyway V6 (`updated_at` column on `expenses`), `Expense` model update, all RowMapper sites, `updateExpenseFields` signature update, new `UpdateExpenseRequest`/`UpdateExpenseResponse` DTOs, `UpdateExpense` service, three new `ExpenseRepository` methods, `updated_at` in `ExpenseListItem` + `ExpensePageRow` + `findExpensesPage` + `ListExpenses`, `updated_at` in `CreateExpenseResponse` (modification to existing DTO from 3.1-api), README update, and functional endpoint tests.
- **PWA** (edit button on every expense row, `EditExpenseSheet`, `updateExpense` API call, TypeScript interface updates) lives in `3-3-web-edit-expense-per-product-rules.md`.
- **Order:** Ship **3.3-api** first — web depends on the stable `PUT` endpoint and the `updatedAt` fields in responses.
- **Depends on:** 3.1-api (`ExpenseRepository`, `BalanceCalculator`, `Expense` model, `CreateExpenseResponse`, `CreateExpense`, expense schema V5), 3.2-api (`ExpenseListItem` DTO, `ExpensePageRow`, `findExpensesPage`, `ListExpenses`).

## Product rules (single source of truth for API + UI copy)

- **Who may edit:** Any approved group member. No creator restriction — all members have equal rights.
- **Time limit:** None.
- **Editable fields:** `amountCents`, `description`, `payerId`, `participantIds`.
- `**updated_at`:** `NULL` on creation; set to the current timestamp on every successful update.

## Acceptance Criteria

1. **Given** Flyway V6 runs,
  **When** the migration completes,
   **Then** `expenses` has a new nullable `updated_at TIMESTAMPTZ` column; all existing rows have `updated_at = NULL`.
2. **Given** a valid Bearer for an approved group member,
  **When** I `PUT /api/v1/groups/{groupId}/expenses/{expenseId}` with a valid body,
   **Then** the API returns `200 OK` with `UpdateExpenseResponse`, the `expenses` row is updated (including `updated_at = <timestamp>`), `expense_participants` rows are replaced, and `balance_snapshots` are recomputed — all in one `@Transactional` boundary.
3. **And** `UpdateExpenseResponse` shape:
  ```json
   { "id": "…", "groupId": "…", "amountCents": 12000, "description": "…",
     "payerId": "…", "participantIds": ["…"], "createdAt": "…", "updatedAt": "…" }
  ```
4. **And** all create-time validation rules apply: `amountCents > 0`, `description` 1–200 chars after trim, `payerId` valid UUID and approved member, all `participantIds` valid UUIDs and approved members, payer auto-added if absent, minimum 2 unique participants.
5. **And** `PUT .../expenses/{expenseId}` returns `403 FORBIDDEN` (code `FORBIDDEN`, message `caller_not_group_member`) when the authenticated user is not an approved group member (403-before-404 pattern).
6. **And** `PUT .../expenses/{expenseId}` returns `404 NOT_FOUND` (code `NOT_FOUND`, message `expense_not_found`) when no expense with `expenseId` exists in `groupId` — checked after membership is confirmed.
7. **And** `PUT .../expenses/{expenseId}` returns `401 UNAUTHORIZED` when Bearer is missing or invalid.
8. **And** `PUT .../expenses/{expenseId}` returns `400 VALIDATION_ERROR` for any invalid request body field.
9. **And** `GET /api/v1/groups/{groupId}/expenses` (list endpoint) now includes `updatedAt` in each `ExpenseListItem`: the value is a non-null ISO-8601 timestamp string for edited expenses, or `null` for expenses that have never been updated.
10. **And** `POST /api/v1/groups/{groupId}/expenses` (create endpoint) response now includes `"updatedAt": null` — the field is present but null because a newly created expense has never been updated.
11. **And** the endpoint is documented in README (path, request shape, response shape including `updatedAt`, all error codes, the edit-permission rule).

## Tasks / Subtasks

- [x] **Flyway: V6__add_updated_at_to_expenses.sql** (AC: #1)
  - [x] Single statement:
    ```sql
    ALTER TABLE expenses ADD COLUMN updated_at TIMESTAMPTZ NULL;
    ```
  - [x] After applying, run: `docker exec pagamepobre-api-1 mvn -f /workspace/pom.xml flyway:migrate`
- [x] **Model: update `Expense`** (AC: #1, #2)
  - Add `@Nullable Instant updatedAt` as the **last** field in `model/Expense.java`:
    ```java
    public record Expense(
        UUID id, UUID groupId, UUID payerId, int amountCents,
        String description, UUID createdBy, String idempotencyKey,
        Instant createdAt, @Nullable Instant updatedAt
    ) {}
    ```
  - Java records require all constructor args. Update every `new Expense(...)` call site by appending `, null` — **no SQL changes needed** for these, just the constructor call:
    - `**ExpenseRepository.findByIdempotencyKey`** RowMapper — append `, null` as last arg. No change to the SELECT query.
    - `**ExpenseRepository.findById**` RowMapper — append `, null` as last arg. No change to the SELECT query.
    - `**CreateExpense.execute**` — append `, null` as last arg:
      ```java
      Expense expense = new Expense(expenseId, groupId, payerId,
          request.amountCents(), request.description().trim(),
          authenticatedUserId, idempotencyKey, now, null);
      ```
  - The new `findByIdInGroup` method (see below) **does** select `updated_at` from the DB and maps it properly, since `UpdateExpense` loads the full expense before writing.
- [x] **Repository: three new methods** (AC: #2, #4, #6)
  - `updateExpenseFields(UUID expenseId, UUID payerId, int amountCents, String description, Instant updatedAt) → void`:
    ```sql
    UPDATE expenses
    SET payer_id = :payerId, amount_cents = :amountCents,
        description = :description, updated_at = :updatedAt
    WHERE id = :expenseId
    ```
    Pass `Timestamp.from(updatedAt)` for the `:updatedAt` param.
  - `deleteParticipantsForExpense(UUID expenseId) → void`:
    ```sql
    DELETE FROM expense_participants WHERE expense_id = :expenseId
    ```
  - `findByIdInGroup(UUID expenseId, UUID groupId) → Optional<Expense>`:
    ```sql
    SELECT id, group_id, payer_id, amount_cents, description, created_by, idempotency_key, created_at, updated_at
    FROM expenses WHERE id = :expenseId AND group_id = :groupId
    ```
    RowMapper: same as `findById`, add `rs.getTimestamp("updated_at") != null ? rs.getTimestamp("updated_at").toInstant() : null` as last arg.
- [x] **Repository: extend `findExpensesPage` and `ExpensePageRow`** (AC: #9)
  - Add `@Nullable Instant updatedAt` as the last component of `ExpensePageRow`:
    ```java
    public record ExpensePageRow(UUID id, UUID groupId, UUID payerId,
                                  @Nullable String payerDisplayName,
                                  int amountCents, String description,
                                  Instant createdAt, @Nullable Instant updatedAt) {}
    ```
  - Update **both** SQL strings in `findExpensesPage` to add `e.updated_at`:
    ```sql
    SELECT e.id, e.group_id, e.payer_id, e.amount_cents, e.description, e.created_at,
           gm.display_name AS payer_display_name, e.updated_at
    FROM expenses e ...
    ```
  - Update **both** RowMapper lambdas to pass `rs.getTimestamp("updated_at") != null ? rs.getTimestamp("updated_at").toInstant() : null` as last arg.
- [x] **DTO: update `ExpenseListItem`** (AC: #9)
- [x] **Service: `ListExpenses` update** (AC: #9)
- [x] **DTO: update `CreateExpenseResponse`** (AC: #10)
- [x] **DTO: `UpdateExpenseResponse`** (AC: #3)
- [x] **DTO: `UpdateExpenseRequest`** (AC: #4, #8)
- [x] **Service: `UpdateExpense`** (AC: #2–#8)
- [x] **Controller: `PUT /{expenseId}`** (AC: #2, #7)
- [x] **README** (AC: #11)
- [x] **Functional endpoint tests** (AC: #1–#10)
  - Test class: `src/test/java/com/pagamepobre/api/functional/expense/controller/ExpenseUpdateControllerTest.java`
  - Test setup: group with 3 approved members A (expense creator), B, C; A creates one expense
  - `@BeforeEach` truncation (FK-safe): `balance_snapshots`, `expense_participants`, `expenses`, `group_members`, `groups`, `users`
  - Test cases:
    1. `creator_can_update_own_expense_returns_200` — A updates their expense; assert `200`, `updatedAt` non-null in response, `expenses.updated_at` set in DB, participants replaced, balances recomputed (sum = 0)
    2. `non_creator_approved_member_can_update_expense_returns_200` — B updates A's expense → `200`; confirms no creator restriction
    3. `updated_at_is_null_on_newly_created_expense` — create expense, then `GET .../expenses`; assert `updatedAt` is `null` in the list item
    4. `updated_at_is_set_after_update` — create expense, update it, then `GET .../expenses`; assert `updatedAt` is non-null and `updatedAt > createdAt`
    5. `non_member_cannot_edit_returns_403` — user not in group → `403`, message `caller_not_group_member`
    6. `unknown_expense_returns_404` — valid member, non-existent `expenseId` → `404`, message `expense_not_found`
    7. `expense_from_different_group_returns_404` — member of group A uses `expenseId` from group B → `404`
    8. `invalid_amount_cents_returns_400` — `amountCents = 0`
    9. `invalid_payer_not_member_returns_400`
    10. `invalid_participant_not_member_returns_400`
    11. `put_without_bearer_returns_401`
    12. `create_expense_response_includes_null_updated_at` — `POST .../expenses` → `201`; assert `updatedAt` is absent or null in response (Jackson should serialize `null` for `@Nullable`)

## Dev Notes

### Authorization order

```
1. isMember(groupId, authenticatedUserId)  → false → 403 caller_not_group_member
2. findByIdInGroup(expenseId, groupId)      → empty → 404 expense_not_found
3. validate payer / participants            → invalid → 400 VALIDATION_ERROR
4. @Transactional write (updateExpenseFields sets updated_at)
```

### Why `findByIdInGroup` and not `findById`

`findById(UUID expenseId)` does not filter by `groupId`. A member of group A who knows a UUID from group B could call `PUT /groups/groupA/expenses/<groupB-expense-id>`, pass Step 1 (they're in group A), load the wrong expense, and trigger a balance recompute on group A — corrupting both ledgers. `findByIdInGroup` closes this by requiring the expense to belong to the group in the URL.

### Nullable RowMapper pattern for `updated_at`

Only two places read `updated_at` from the ResultSet — `findByIdInGroup` (new method) and `findExpensesPage` (both SQL variants). Use the ternary:

```java
rs.getTimestamp("updated_at") != null ? rs.getTimestamp("updated_at").toInstant() : null
```

`findById` and `findByIdempotencyKey` do **not** need `updated_at` in their SELECT — their RowMappers simply pass `null` as the last constructor arg.

### `updated_at` in `@Transactional` context

`updatedAt = Instant.now()` is captured once at the start of the write block and reused for both `updateExpenseFields(... updatedAt)` and, if needed, the response. This ensures the DB column and the response DTO contain the same value.

### `CreateExpenseResponse` modification (existing file from 3.1-api)

`CreateExpenseResponse` is an existing record. Adding `@Nullable String updatedAt` as the last field changes its constructor. There is exactly **one** instantiation site: `CreateExpense.toResponse(Expense expense, List<ExpenseParticipant> participants)`. Pass `null` as the last argument — a newly created expense has never been updated.

The Jackson serialization will include `"updatedAt": null` in the response body by default. If the project has `default-property-inclusion: non_null` set globally (it does — this was the bug noted in the 3.2-api dev agent record for `nextCursor`), add `@JsonInclude(JsonInclude.Include.ALWAYS)` on the `updatedAt` field in `CreateExpenseResponse` and `ExpenseListItem` so null is serialized explicitly. Check `UpdateExpenseResponse` too — its `updatedAt` is always non-null so no annotation needed there.

### Balance recompute — copy, don't call `CreateExpense`

The recompute in `CreateExpense` is a private method. Copy the four-step pattern into `UpdateExpense`. Do NOT introduce a service-to-service dependency. `BalanceCalculator.computeNetBalances` is package-visible.

### Reusable existing methods in `ExpenseRepository`

Do NOT rewrite — just call:

- `areAllApprovedMembers(UUID groupId, List<UUID> userIds)`
- `addParticipant(ExpenseParticipant participant)`
- `deleteBalanceSnapshotsForGroup(UUID groupId)`
- `insertBalanceSnapshot(UUID groupId, UUID userId, int netBalanceCents, Instant computedAt)`

### Architecture compliance

- `controller → service → repository` only; SQL stays in `ExpenseRepository`
- `@Transactional` on `UpdateExpense.execute`
- `NamedParameterJdbcTemplate` with named params; pass `Timestamp.from(instant)` for timestamp params
- `UpdateExpense` is `@Service` — service-per-use-case pattern
- No JPA/Hibernate; UUID PKs via `UUID.randomUUID()`

### References

- [Source: `_bmad-output/planning-artifacts/epics.md` — Epic 3 Story 3.3]
- [Source: `_bmad-output/planning-artifacts/prd.md` — FR14]
- [Source: `_bmad-output/planning-artifacts/architecture.md` — Data flow expense write, `@Transactional`, service-per-use-case, 403-before-404, Flyway migrations]
- [Source: `api/src/main/java/com/pagamepobre/api/expense/controller/ExpenseController.java`]
- [Source: `api/src/main/java/com/pagamepobre/api/expense/repository/ExpenseRepository.java`]
- [Source: `api/src/main/java/com/pagamepobre/api/expense/service/CreateExpense.java`]
- [Source: `api/src/main/java/com/pagamepobre/api/expense/service/ListExpenses.java`]
- [Source: `api/src/main/java/com/pagamepobre/api/expense/model/Expense.java`]
- [Source: `api/src/main/java/com/pagamepobre/api/expense/dto/CreateExpenseResponse.java`]
- [Source: `api/src/main/java/com/pagamepobre/api/expense/dto/ExpenseListItem.java`]
- [Source: `_bmad-output/implementation-artifacts/3-1-api-add-expense-with-payer-participants-and-transactional-balance-snapshot.md` — V5 schema, CreateExpense, CreateExpenseResponse, Jackson non_null config note]
- [Source: `_bmad-output/implementation-artifacts/3-2-api-paginated-expense-list-for-a-group.md` — ExpensePageRow, findExpensesPage, ListExpenses mapping, @JsonInclude fix]

## Dev Agent Record

### Agent Model Used

deepseek-v4-pro

### Debug Log References

### Completion Notes List

- Flyway V6 migration applied: `ALTER TABLE expenses ADD COLUMN updated_at TIMESTAMPTZ NULL`
- Expense model updated with `@Nullable Instant updatedAt` as last field
- All `new Expense(...)` call sites updated: `findByIdempotencyKey`, `findById`, `CreateExpense.execute` append `null`
- `findByIdInGroup` added with proper `updated_at` SELECT and RowMapper
- `ExpensePageRow` extended; both SQL variants in `findExpensesPage` now select `e.updated_at`
- `updateExpenseFields` and `deleteParticipantsForExpense` methods added
- `CreateExpenseResponse` and `ExpenseListItem` updated with `@Nullable String updatedAt` + `@JsonInclude(JsonInclude.Include.ALWAYS)`
- `UpdateExpenseRequest` and `UpdateExpenseResponse` DTOs created
- `UpdateExpense` service implemented with full validation (403-before-404 pattern), `@Transactional` write including participant replacement and balance recompute
- `ListExpenses` lambda updated to pass `updatedAt`
- `CreateExpense.toResponse` passes `null` for `updatedAt`
- `ExpenseController` now has `PUT /{expenseId}` endpoint with `UpdateExpense` injection
- README updated: POST response includes `"updatedAt": null`, list response includes `updatedAt`, full PUT endpoint docs added
- 12 functional endpoint tests in `ExpenseUpdateControllerTest.java` all passing
- Full test suite: 123 tests, 0 failures, 0 regressions

### File List

- `api/src/main/resources/db/migration/V6__add_updated_at_to_expenses.sql` (new)
- `api/src/main/java/com/pagamepobre/api/expense/model/Expense.java` (modified)
- `api/src/main/java/com/pagamepobre/api/expense/repository/ExpenseRepository.java` (modified)
- `api/src/main/java/com/pagamepobre/api/expense/dto/CreateExpenseResponse.java` (modified)
- `api/src/main/java/com/pagamepobre/api/expense/dto/ExpenseListItem.java` (modified)
- `api/src/main/java/com/pagamepobre/api/expense/dto/UpdateExpenseRequest.java` (new)
- `api/src/main/java/com/pagamepobre/api/expense/dto/UpdateExpenseResponse.java` (new)
- `api/src/main/java/com/pagamepobre/api/expense/service/UpdateExpense.java` (new)
- `api/src/main/java/com/pagamepobre/api/expense/service/ListExpenses.java` (modified)
- `api/src/main/java/com/pagamepobre/api/expense/service/CreateExpense.java` (modified)
- `api/src/main/java/com/pagamepobre/api/expense/controller/ExpenseController.java` (modified)
- `api/README.md` (modified)
- `api/src/test/java/com/pagamepobre/api/functional/expense/controller/ExpenseUpdateControllerTest.java` (new)

### Change Log

- 2026-05-09: Implemented expense edit API (story 3-3-api). Added `updated_at` column, PUT endpoint, `UpdateExpense` service with full validation and balance recompute, `updatedAt` field in all relevant DTOs and responses, 12 functional endpoint tests.

