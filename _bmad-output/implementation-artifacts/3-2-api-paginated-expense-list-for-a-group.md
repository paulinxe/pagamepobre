# Story 3.2-api: Paginated expense list for a group — API

Status: done

## Story

As an API service,
I want to return a cursor-paginated list of expenses for a group with payer display names and participant IDs,
so that clients can display arbitrarily long expense histories without unbounded scans (FR13; NFR-SC2; NFR-P2).

## Split note

- **This file** owns `GET /api/v1/groups/{groupId}/expenses`, new DTOs (`ExpenseListItem`, `ListExpensesResponse`), `ListExpenses` service, new `ExpenseRepository` methods, README API documentation, and functional endpoint tests.
- **PWA** (infinite scroll expense list, `GroupHubPage` integration, locale keys) lives in `3-2-web-paginated-expense-list-for-a-group.md`.
- **Order:** Ship **3.2-api** first, then **3.2-web** (web depends on stable API contract).
- **Depends on:** 3.1-api — tables `expenses`, `expense_participants`; existing `ExpenseRepository`; `idx_expenses_group_id_created_at` index; `GroupRepository.isMember`; JWT auth filter.

## Acceptance Criteria

1. **Given** a valid Bearer token for an approved group member,
  **When** I `GET /api/v1/groups/{groupId}/expenses` with no query params,
   **Then** the API returns `200 OK` with:
   Items ordered by `created_at DESC`. Default page size is 20.
2. **And** `nextCursor` is a non-null opaque string when there are more items beyond the current page; it is `null` when the current page contains the last items.
3. **Given** a `cursor` query param (value from a previous `nextCursor`),
  **When** I `GET /api/v1/groups/{groupId}/expenses?cursor=<token>`,
   **Then** the API returns the next page of expenses older than the cursor position, in `created_at DESC` order.
4. **And** the `pageSize` query param (integer 1–50) overrides the default of 20. Values outside the range are silently clamped (minimum 1, maximum 50). Absent or non-integer values default to 20.
5. **And** when there are no expenses for the group, the API returns `200 OK` with `{ "items": [], "nextCursor": null }`.
6. **And** `GET .../expenses` returns `401 UNAUTHORIZED` when Bearer is missing or invalid.
7. **And** `GET .../expenses` returns `403 FORBIDDEN` (code `FORBIDDEN`) when the authenticated user is not an approved group member. Use 403-before-404 pattern: call `GroupRepository.isMember()` first.
8. **And** `payerDisplayName` is populated from `group_members.display_name` (joining on `user_id = payer_id AND group_id = groupId`). If the join finds no row, `payerDisplayName` is `null`.
9. **And** `participantIds` contains the UUID strings of all participants for each expense (from `expense_participants`).
10. **And** the endpoint is documented in README: path, query params (`pageSize`, `cursor`), `200` response shape, `401`, `403`.

## Tasks / Subtasks

- [x] **DTOs** (AC: #1, #2, #5)
  - [x] `dto/ExpenseListItem.java` (record):
    ```java
    String id
    String groupId
    String payerId
    @Nullable String payerDisplayName   // Jackson serializes null to JSON null
    int amountCents
    String description
    List<String> participantIds
    String createdAt
    ```
  - [x] `dto/ListExpensesResponse.java` (record):
    ```java
    List<ExpenseListItem> items
    @Nullable String nextCursor
    ```
- [x] **Repository: `findExpensesPage`** (AC: #1, #3, #8)
  - [x] Add to `ExpenseRepository.java`:
    ```java
    public List<ExpensePageRow> findExpensesPage(
        UUID groupId, int limit, @Nullable Instant cursorAt)
    ```
  - [x] SQL without cursor:
    ```sql
    SELECT e.id, e.group_id, e.payer_id, e.amount_cents, e.description, e.created_at,
           gm.display_name AS payer_display_name
    FROM expenses e
    LEFT JOIN group_members gm ON gm.user_id = e.payer_id AND gm.group_id = e.group_id
    WHERE e.group_id = :groupId
    ORDER BY e.created_at DESC
    LIMIT :limit
    ```
  - [x] SQL with cursor (keyset on `created_at`):
    ```sql
    SELECT e.id, e.group_id, e.payer_id, e.amount_cents, e.description, e.created_at,
           gm.display_name AS payer_display_name
    FROM expenses e
    LEFT JOIN group_members gm ON gm.user_id = e.payer_id AND gm.group_id = e.group_id
    WHERE e.group_id = :groupId
      AND e.created_at < :cursorAt
    ORDER BY e.created_at DESC
    LIMIT :limit
    ```
  - [x] Use `NamedParameterJdbcTemplate` with a `MapSqlParameterSource`; build the SQL string conditionally in Java based on whether `cursorAt` is present (two separate query strings, not string concatenation with user data)
  - [x] `ExpensePageRow` — public record inside `ExpenseRepository` (made public for cross-package access from service):
    ```java
    record ExpensePageRow(UUID id, UUID groupId, UUID payerId, @Nullable String payerDisplayName,
                          int amountCents, String description, Instant createdAt) {}
    ```
- [x] **Repository: `findParticipantsByExpenseIds`** (AC: #9)
  - [x] Add to `ExpenseRepository.java`:
    ```java
    public Map<UUID, List<UUID>> findParticipantsByExpenseIds(List<UUID> expenseIds)
    ```
  - [x] SQL: `SELECT expense_id, user_id FROM expense_participants WHERE expense_id IN (:expenseIds)`
  - [x] Return `Map<expenseId → List<participantUserId>>` (use `LinkedHashMap` to preserve insertion order; list per expense may be in any order)
  - [x] When `expenseIds` is empty, return an empty map (skip the SQL query)
- [x] **Service: `ListExpenses`** (AC: #1–#9)
  - [x] `service/ListExpenses.java` — `@Service`
  - [x] Constructor-inject `ExpenseRepository` and `GroupRepository`
  - [x] Method: `execute(UUID groupId, UUID authenticatedUserId, int pageSize, @Nullable String cursor) → ListExpensesResponse`
  - [x] **Authorization:** `groupRepository.isMember(groupId, authenticatedUserId)` → false → throw `ForbiddenException("forbidden")`
  - [x] **Cursor decode:** if `cursor != null` → `Base64.getUrlDecoder().decode(cursor)` → UTF-8 string → `Instant.parse(raw)`. Any parse exception → treat as no cursor (first page, no error thrown).
  - [x] Call `expenseRepository.findExpensesPage(groupId, pageSize + 1, cursorAt)`
  - [x] **Determine next page:** `rows.size() > pageSize` → there is a next page; truncate list to `pageSize`; encode next cursor from the last kept row's `createdAt`
  - [x] **Cursor encode:** `Base64.getUrlEncoder().withoutPadding().encodeToString(lastRow.createdAt().toString().getBytes(StandardCharsets.UTF_8))`
  - [x] **Batch-fetch participants:** if items list is non-empty → `expenseRepository.findParticipantsByExpenseIds(ids)`
  - [x] Map rows + participant map → `List<ExpenseListItem>` → `ListExpensesResponse`
- [x] **Controller: `GET /expenses`** (AC: #1, #4, #6, #7)
  - [x] Add `@GetMapping` to `ExpenseController.java` alongside the existing `@PostMapping`:
    ```java
    // TODO(story-6.2): rate limit — read-operation policy
    @GetMapping
    public ResponseEntity<ListExpensesResponse> list(
            @PathVariable UUID groupId,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String cursor,
            Authentication auth) {
        int clampedPageSize = Math.max(1, Math.min(50, pageSize));
        UUID authenticatedUserId = UUID.fromString(auth.getName());
        return ResponseEntity.ok(listExpenses.execute(groupId, authenticatedUserId, clampedPageSize, cursor));
    }
    ```
  - [x] Constructor-inject `ListExpenses listExpenses` alongside existing `CreateExpense`
- [x] **README** (AC: #10)
  - [x] Document `GET /api/v1/groups/{groupId}/expenses`:
    - Path param: `groupId` (UUID)
    - Query params: `pageSize` (integer 1–50, default 20), `cursor` (opaque string from previous `nextCursor`)
    - `200 ListExpensesResponse` — shape with `items[]` and `nextCursor`
    - `401 UNAUTHORIZED`, `403 FORBIDDEN`
- [x] **Functional endpoint tests** (AC: #1–#9)
  - [x] Test class: `src/test/java/com/pagamepobre/api/functional/expense/controller/ExpenseListControllerTest.java`
  - [x] Test setup: create group with 3 approved members (A, B, C); add member A as authenticated user
  - [x] `@BeforeEach` truncation order (FK-safe): `balance_snapshots`, `expense_participants`, `expenses`, `group_members`, `groups`, `users`
  - [x] Test cases:
    1. [x] `empty_group_returns_200_with_empty_items` — no expenses → `items: []`, `nextCursor: null`
    2. [x] `fewer_than_page_size_returns_all_no_cursor` — 3 expenses, default pageSize 20 → all 3 returned, `nextCursor: null`
    3. [x] `exactly_page_size_returns_all_no_cursor` — exactly 20 expenses → 20 returned, `nextCursor: null`
    4. [x] `more_than_page_size_returns_page_with_cursor` — 21 expenses, default pageSize 20 → 20 returned, `nextCursor` non-null
    5. [x] `cursor_returns_next_page` — 5 expenses, `pageSize=3` → first call returns 3 items + cursor; second call with cursor returns 2 items + no cursor
    6. [x] `full_sequential_pages_cover_all_items_exactly_once` — 7 expenses, `pageSize=3` → pages: [3, 3, 1] — iterate until `nextCursor: null`, assert all 7 expense IDs seen exactly once
    7. [x] `page_size_clamped_to_50` — `pageSize=100` → returns at most 50 items
    8. [x] `get_without_bearer_returns_401`
    9. [x] `get_by_non_member_returns_403`
    10. [x] `payer_display_name_matches_group_members_display_name` — verify `payerDisplayName` in response matches the payer's `display_name` in `group_members`
    11. [x] `participant_ids_match_expense_participants` — verify `participantIds` in response matches `expense_participants` rows

## Dev Notes

### Cursor design — keyset pagination on `created_at`

Keyset pagination on `created_at DESC` is sufficient for this app. Expenses are created one at a time by humans — exact microsecond timestamp collisions are not a real concern.

**Cursor encode:**

```java
String encodeNextCursor(Instant createdAt) {
    return Base64.getUrlEncoder().withoutPadding()
        .encodeToString(createdAt.toString().getBytes(StandardCharsets.UTF_8));
}
```

**Cursor decode (in service):**

```java
try {
    String raw = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
    Instant cursorAt = Instant.parse(raw);
    // use cursorAt
} catch (Exception e) {
    // malformed cursor → treat as first page
}
```

**Keyset SQL:**
`AND e.created_at < :cursorAt` efficiently uses `idx_expenses_group_id_created_at` (created in 3.1-api V5 migration). PostgreSQL compares `TIMESTAMPTZ` with `<` correctly.

**Next-page detection:**
Fetch `limit = pageSize + 1` rows. If `rows.size() > pageSize`, there is a next page — truncate to `pageSize` and encode the cursor from `rows.get(pageSize - 1)` (the last kept row). Otherwise, `nextCursor = null`.

### Participant batch-fetch

After fetching the expense page rows, collect `List<UUID> expenseIds` from them. If non-empty, call `findParticipantsByExpenseIds(expenseIds)` — one SQL query with `IN (:expenseIds)`. Group by `expense_id` in Java. This avoids N+1 queries.

### Architecture compliance

- `controller → service → repository` only; SQL stays in repository
- No `@Transactional` needed on `ListExpenses.execute` — read-only operation
- `NamedParameterJdbcTemplate` with named params throughout
- Java records for `ExpensePageRow` (package-private to `ExpenseRepository`)
- `ListExpenses` is a `@Service` class — service-per-use-case pattern (same as `CreateExpense`, `ListGroups`)
- 403-before-404 pattern: `isMember()` first
- No JPA/Hibernate

### Existing index reuse

`idx_expenses_group_id_created_at ON expenses(group_id, created_at DESC)` was created in V5 migration (3.1-api). No new Flyway migration needed for this story.

### Previous story intelligence

- `ExpenseRepository.java`: add `findExpensesPage` and `findParticipantsByExpenseIds` as new methods. Do **not** modify existing methods (`createExpense`, `findByIdempotencyKey`, `findAllExpensesWithParticipants`, etc.).
- `ExpenseController.java`: add `@GetMapping` method. Inject `ListExpenses` in the constructor alongside the existing `CreateExpense`.
- `GroupRepository.isMember(UUID groupId, UUID userId)`: established in 2.1-api, reused in 3.1-api. Same call pattern.
- `ForbiddenException`: throw with a slug string, e.g. `"forbidden"`.
- `group_members.display_name`: established in Epic 2. NOT NULL column — the LEFT JOIN returns NULL only if the payer is absent from `group_members` for this group (abnormal condition).
- Truncation order for `@BeforeEach`: follow `ExpenseControllerTest` exactly — `balance_snapshots → expense_participants → expenses → group_members → groups → users`.
- `GlobalExceptionHandler` already maps `ForbiddenException → 403 FORBIDDEN`. No new exception types needed.

### References

- [Source: `_bmad-output/planning-artifacts/epics.md` — Epic 3 Story 3.2]
- [Source: `_bmad-output/planning-artifacts/architecture.md` — Paginated list shape `{ items, nextCursor }`, query params `pageSize`/`cursor`, `NamedParameterJdbcTemplate`, service-per-use-case]
- [Source: `_bmad-output/planning-artifacts/prd.md` — FR13, NFR-SC2, NFR-P2]
- [Source: `_bmad-output/implementation-artifacts/3-1-api-add-expense-with-payer-participants-and-transactional-balance-snapshot.md` — V5 schema, ExpenseRepository, ExpenseController, idx_expenses_group_id_created_at]
- [Source: `api/src/main/java/com/pagamepobre/api/expense/controller/ExpenseController.java`]
- [Source: `api/src/main/java/com/pagamepobre/api/expense/repository/ExpenseRepository.java`]

## Dev Agent Record

### Agent Model Used

GLM-5.1

### Debug Log References

- Compilation failed on first attempt: `ExpensePageRow` was package-private but accessed from `service` package → made `public`
- `findParticipantsByExpenseIds` initially used `queryForList` which returns `Map<String, Object>` → changed to `jdbc.query` with `Object[]` RowMapper for proper UUID handling
- Jackson `default-property-inclusion: non_null` caused `nextCursor` to be omitted when null → added `@JsonInclude(JsonInclude.Include.ALWAYS)` on `nextCursor` field; also had to fix effectively-final lambda issue in service by extracting `participantMap` into a local variable with explicit `if/else` assignment

### Completion Notes List

- Implemented cursor-paginated `GET /api/v1/groups/{groupId}/expenses` endpoint with keyset pagination on `created_at DESC`
- `ExpenseListItem` DTO includes `payerDisplayName` (LEFT JOIN on `group_members`) and `participantIds` (batch-fetched from `expense_participants`)
- `pageSize` clamped to 1–50, default 20; malformed cursor treated as first page (graceful degradation)
- 403-before-404 pattern enforced via `GroupRepository.isMember()` check
- All 11 functional test cases pass; full regression suite (111 tests) passes with 0 failures

### File List

- `api/src/main/java/com/pagamepobre/api/expense/dto/ExpenseListItem.java` (new)
- `api/src/main/java/com/pagamepobre/api/expense/dto/ListExpensesResponse.java` (new)
- `api/src/main/java/com/pagamepobre/api/expense/repository/ExpenseRepository.java` (modified — added `findExpensesPage`, `findParticipantsByExpenseIds`, `ExpensePageRow` record)
- `api/src/main/java/com/pagamepobre/api/expense/service/ListExpenses.java` (new)
- `api/src/main/java/com/pagamepobre/api/expense/controller/ExpenseController.java` (modified — added `@GetMapping list()`, injected `ListExpenses`)
- `api/src/test/java/com/pagamepobre/api/functional/expense/controller/ExpenseListControllerTest.java` (new)
- `api/README.md` (modified — documented GET /expenses endpoint)

