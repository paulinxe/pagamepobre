# Story 3.5-api: Group expense total — API

Status: done

## Story

As an API service,
I want to include the sum of all expense amounts for a group in the paginated expense list response,
so that clients can display the aggregate total without a second HTTP call (FR16; backend for 3.5-web).

## Split note

- **This file** owns: `sumAmountCentsByGroupId` repository method, `ListExpensesResponse` DTO update, `ListExpenses` service update, test additions to `ExpenseListControllerTest`.
- **PWA** (display total below the expense list) lives in `3-5-web-group-expense-total.md`.
- **Order:** Ship **3.5-api** first — web depends on the `totalAmountCents` field being present in the response.
- **Depends on:** 3.1-api (expenses table, `ExpenseRepository`), 3.2-api (`ListExpenses` service, `ListExpensesResponse`, `ExpenseListControllerTest`).

## Implementation approach

**Do NOT create a new endpoint.** Extend the existing `GET /api/v1/groups/{groupId}/expenses` response by adding `totalAmountCents` to `ListExpensesResponse`. Rationale:
- Auth/membership check is already done in `ListExpenses.execute()`
- No extra HTTP round-trip for the client
- `totalAmountCents` is always the group-wide sum (not just the current page's items)

## Acceptance Criteria

1. **Given** an approved group member calls `GET /api/v1/groups/{groupId}/expenses`,
   **When** there are N expenses in the group,
   **Then** the response JSON includes `"totalAmountCents": <sum of all expenses' amountCents>` regardless of pagination (the sum covers ALL expenses, not just the current page's items).

2. **And** when the group has no expenses, `"totalAmountCents"` is `0` (never `null`).

3. **And** when paginating (using `cursor` or `pageSize`), `"totalAmountCents"` remains the group-wide sum on every page, not just the items returned on that page.

4. **And** existing fields (`items`, `nextCursor`) and all existing test cases still pass without change.

## Tasks / Subtasks

- [x] **Repository: `sumAmountCentsByGroupId`** (AC: #1, #2)
  - [x] Add to `ExpenseRepository.java`:
    ```java
    public long sumAmountCentsByGroupId(UUID groupId) {
        Long result = jdbc.queryForObject(
            "SELECT COALESCE(SUM(amount_cents), 0) FROM expenses WHERE group_id = :groupId",
            new MapSqlParameterSource("groupId", groupId),
            Long.class);
        return result != null ? result : 0L;
    }
    ```
  - [x] Use `COALESCE(..., 0)` so the query never returns `null` when the group has no expenses.
  - [x] Return type is `long` (not `int`) — SUM of integers in PostgreSQL returns `bigint`.

- [x] **DTO: add `totalAmountCents` to `ListExpensesResponse`** (AC: #1, #2)
  - [x] In `api/src/main/java/com/pagamepobre/api/expense/dto/ListExpensesResponse.java`, add the field:
    ```java
    public record ListExpensesResponse(
        List<ExpenseListItem> items,
        @JsonInclude(JsonInclude.Include.ALWAYS) @Nullable String nextCursor,
        long totalAmountCents
    ) {}
    ```
  - [x] Field is `long totalAmountCents` — no `@Nullable`, no `@JsonInclude` override; it serializes as a JSON number always.
  - [x] Adding a new record component is a **breaking change** for any code constructing `ListExpensesResponse` — the only constructor call site is in `ListExpenses.execute()` (see next task).

- [x] **Service: update `ListExpenses.execute()`** (AC: #1, #2, #3)
  - [x] In `api/src/main/java/com/pagamepobre/api/expense/service/ListExpenses.java`:
    - Call `expenseRepository.sumAmountCentsByGroupId(groupId)` after the member check and page fetch.
    - Pass the result as the third argument to `new ListExpensesResponse(items, nextCursor, totalAmountCents)`.
  - [x] The `sumAmountCentsByGroupId` call is NOT inside `@Transactional` — this is a read-only query and consistency at this level is not required.
  - [x] Place the call after `participantMap` is built, just before constructing the return value.

- [x] **Tests: add to `ExpenseListControllerTest`** (AC: #1, #2, #3, #4)
  - [x] Add these test methods to the existing `ExpenseListControllerTest.java` (do NOT create a new file):
    1. `total_amount_cents_is_zero_when_group_has_no_expenses` — empty group → `$.totalAmountCents` equals `0`
    2. `total_amount_cents_is_sum_of_all_expenses` — create 3 expenses (1000 + 2000 + 500 = 3500 cents) → `$.totalAmountCents` equals `3500`
    3. `total_amount_cents_covers_all_expenses_across_pages` — create 25 expenses at 100 cents each (total = 2500), fetch page 1 with `pageSize=3` → `$.totalAmountCents` equals `2500` (not `300`)
  - [x] All existing test cases must still pass (including `empty_group_returns_200_with_empty_items` — update any assertions that construct the full JSON shape if needed, but there are no such assertions in the existing test — the existing tests use `jsonPath` matchers that are field-additive).

## Dev Notes

### Why `long` for `totalAmountCents`

PostgreSQL's `SUM` of `integer` columns returns `bigint`. Mapping with `Long.class` in JDBC is correct. Using `long` (primitive) in the record avoids boxing overhead and prevents accidental `null` in the returned DTO.

### Constructor call site

The only place `ListExpensesResponse` is constructed is inside `ListExpenses.execute()`. No tests directly construct it; they use `jsonPath` assertions on the HTTP response. Adding the third parameter to the record constructor requires updating only `ListExpenses.execute()`.

### `COALESCE(SUM(amount_cents), 0)`

PostgreSQL's `SUM` returns `NULL` when there are no rows (not `0`). `COALESCE` converts that to `0`. The defensive `result != null ? result : 0L` guard in Java handles the hypothetical edge case where JDBC returns `null` despite `COALESCE`.

### No Flyway migration needed

This change is purely additive on the read path. No schema changes.

### Architecture compliance

- SQL lives in `ExpenseRepository` — no SQL in service.
- `ListExpenses` is `@Service` — no new service class needed; extend the existing one.
- `NamedParameterJdbcTemplate` with named params (`MapSqlParameterSource`).
- `controller → service → repository` layering preserved.

### References

- [Source: `_bmad-output/planning-artifacts/epics.md` — Epic 3 Story 3.5]
- [Source: `_bmad-output/planning-artifacts/prd.md` — FR16]
- [Source: `api/src/main/java/com/pagamepobre/api/expense/dto/ListExpensesResponse.java`]
- [Source: `api/src/main/java/com/pagamepobre/api/expense/service/ListExpenses.java`]
- [Source: `api/src/main/java/com/pagamepobre/api/expense/repository/ExpenseRepository.java`]
- [Source: `api/src/test/java/com/pagamepobre/api/functional/expense/controller/ExpenseListControllerTest.java`]
- [Source: `_bmad-output/implementation-artifacts/3-2-api-paginated-expense-list-for-a-group.md` — ListExpensesResponse shape, ListExpenses pattern]

## Dev Agent Record

### Agent Model Used

deepseek-v4-pro

### Debug Log References

### Completion Notes List

- Added `sumAmountCentsByGroupId(UUID groupId)` to `ExpenseRepository` using `COALESCE(SUM(...), 0)` for null-safe aggregation.
- Added `long totalAmountCents` to `ListExpensesResponse` record — always serialized as a JSON number.
- Updated `ListExpenses.execute()` to compute group-wide total after member check and page fetch.
- Added 3 tests: zero-sum for empty group, sum of 3 expenses, and cross-page total consistency (25 expenses, page of 3 → total 2500).
- Full test suite: 134 tests pass, 0 failures, 0 regressions.

### File List

- `api/src/main/java/com/pagamepobre/api/expense/repository/ExpenseRepository.java` — added `sumAmountCentsByGroupId` method
- `api/src/main/java/com/pagamepobre/api/expense/dto/ListExpensesResponse.java` — added `totalAmountCents` field
- `api/src/main/java/com/pagamepobre/api/expense/service/ListExpenses.java` — compute and pass `totalAmountCents`
- `api/src/test/java/com/pagamepobre/api/functional/expense/controller/ExpenseListControllerTest.java` — added 3 test methods
