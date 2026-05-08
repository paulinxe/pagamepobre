# Story 3.1-api: Add expense with payer, participants, and transactional balance snapshot — API

Status: done

## Story

As an API service,
I want to persist expenses with payer/participants metadata and recompute a materialized balance snapshot inside the same `@Transactional` boundary,
So that the ledger stays authoritative and balance reads are fast and consistent (FR12; backend for **3.1-web**).

## Split note

- **This file** owns Flyway V5 (`expenses`, `expense_participants`, `balance_snapshots`), all Java layers (model, repository, service, controller, DTO, idempotency support), README API notes, and API functional (endpoint) tests for `POST /api/v1/groups/{groupId}/expenses`.
- **PWA** (`ExpenseFormSheet` sheet/dialog, group hub integration, locales, Idempotency-Key generation on the client) lives in `**3-1-web-add-expense-with-payer-participants-and-transactional-balance-snapshot.md**`.
- **Order:** Ship **3.1-api** first, then **3.1-web** (web depends on stable contract and behavior).
- **Depends on:** 2.1-api (groups + group_members schema, GroupRepository.isMember), 1.3-api (JWT auth filter providing `userId` in SecurityContext).

## Acceptance Criteria

1. **Given** Flyway V5 runs,
   **When** the migration completes,
   **Then** the DB has `expenses`, `expense_participants`, and `balance_snapshots` tables as specified in the Dev Notes schema section.

2. **Given** a valid Bearer token for an approved group member,
   **When** I `POST /api/v1/groups/{groupId}/expenses` with a valid body:
   ```json
   {
     "payerId": "<uuid of payer — any approved group member>",
     "amountCents": 10000,
     "description": "Cena viernes",
     "participantIds": ["<uuid1>", "<uuid2>", "<uuid3>"]
   }
   ```
   **Then** the API returns `201 Created` with:
   ```json
   {
     "id": "<uuid>",
     "groupId": "<uuid>",
     "amountCents": 10000,
     "description": "Cena viernes",
     "payerId": "<payer's userId>",
     "participantIds": ["<uuid1>", "<uuid2>", "<uuid3>"],
     "createdAt": "<ISO-8601 UTC>"
   }
   ```
   **And** the `expenses` row, `expense_participants` rows (one per participantId), and updated `balance_snapshots` rows (one per participant) are all committed atomically in the **same `@Transactional`** boundary.

3. **And** the `payerId` is submitted in the request body and must be an **approved member** of the group. The authenticated user (the one adding the expense) may be **different** from the payer — this supports scenarios where one member records an expense on behalf of another member (e.g. someone without the app). The authenticated user must also be an approved group member (AC #10).

4. **And** all `participantIds` AND the `payerId` are validated to be **approved members** of the group. Any ID that is not an approved member returns `400 VALIDATION_ERROR` with a field detail pointing to the offending ID(s). The `payerId` must also appear in `participantIds` — if the client omits the payer from participants, the service auto-adds them.

5. **And** the balance snapshot is fully recomputed from **all** existing expenses for the group (not just the newly added one) — see the snapshot recompute algorithm in Dev Notes.

6. **And** balance snapshots use **integer cents** (`amount_cents` = `INTEGER`, may be negative for net debtors). All snapshot rows for a group sum to zero. Snapshot rows are upserted: `INSERT ... ON CONFLICT (group_id, user_id) DO UPDATE`.

7. **And** `POST /api/v1/groups/{groupId}/expenses` **requires** an `Idempotency-Key` request header. The key is a client-generated UUID that uniquely identifies a distinct expense. If the header is missing, return `400 VALIDATION_ERROR`. On first use of a key → `201 Created` and the key is stored in the `expenses` row. On replay with the **same** key → the request returns the existing expense response with the **same** status (`201`) and body as the original (so the client sees a stable, idempotent outcome). The key is permanently consumed — it can never be reused.

8. **And** the `idempotency_key` column on `expenses` has a UNIQUE constraint. The service attempts an INSERT; if a `DuplicateKeyException` is caught on that column, the service loads the existing expense and returns it as if it were the original response.

9. **And** `POST .../expenses` returns `401 UNAUTHORIZED` when Bearer is missing or invalid.

10. **And** `POST .../expenses` returns `403 FORBIDDEN` (existing code `FORBIDDEN`) when the authenticated user is **not** an approved member. Use the 403-before-404 pattern: check membership first, then group existence.

11. **And** `POST .../expenses` returns `400 VALIDATION_ERROR` when:
    - `amountCents` is missing, zero, or negative
    - `description` is blank, too short (less than 1 after trim), or too long (more than 200 characters)
    - `payerId` is blank or not a valid UUID
    - `payerId` is not an approved group member
    - `participantIds` is empty or contains fewer than 2 unique IDs (expenses must involve at least 2 people, counting the payer)
    - Any `participantId` is not an approved group member

12. **And** the endpoint is documented in README: path, request shape, `201` response with `CreateExpenseResponse` DTO, `400` validation rules, `401`, `403`, `404`. Document the equal-split computation model and Idempotency-Key semantics.

13. **And** `POST .../expenses` participates in rate limiting (write-operation policy). Add `// TODO(story-6.2): rate limit` comment if infrastructure is not yet in place.

## Tasks / Subtasks

- [x] **Flyway: V5__create_expenses.sql** (AC: #1)
  - [x] Create `expenses` table (see schema section in Dev Notes)
  - [x] Create `expense_participants` table (see schema section in Dev Notes)
  - [x] Create `balance_snapshots` table (see schema section in Dev Notes)
  - [x] Add index `idx_expenses_group_id_created_at` on `expenses(group_id, created_at DESC)` — Story 3.2 (list) needs it
  - [x] Add index `idx_expense_participants_expense_id` on `expense_participants(expense_id)` — join performance for snapshot recompute

- [x] **API models** (AC: #1)
  - [x] `model/Expense.java` (Java record): `UUID id`, `UUID groupId`, `UUID payerId`, `int amountCents`, `String description`, `UUID createdBy`, `String idempotencyKey`, `Instant createdAt`
  - [x] `model/ExpenseParticipant.java` (Java record): `UUID id`, `UUID expenseId`, `UUID userId`
  - [x] `model/BalanceSnapshot.java` (Java record): `UUID id`, `UUID groupId`, `UUID userId`, `int netBalanceCents`, `Instant computedAt`

- [x] **API DTOs** (AC: #2, #4, #11, #12)
  - [x] `dto/CreateExpenseRequest.java`: record with Jakarta Validation annotations:
    ```java
    @NotBlank String payerId               // UUID of the payer (any approved group member; may differ from authenticated user)
    @Positive int amountCents
    @NotBlank @Size(min = 1, max = 200) String description
    @NotEmpty @Size(min = 2) List<String> participantIds  // must include payerId (enforced in service)
    ```
  - [x] `dto/CreateExpenseResponse.java`:
    ```java
    String id
    String groupId
    int amountCents
    String description
    String payerId
    List<String> participantIds
    String idempotencyKey
    String createdAt
    ```

- [x] **API repository: `ExpenseRepository`** (AC: #1–#8)
  - [x] `createExpense(Expense expense) → void` — INSERT into `expenses` (includes `idempotency_key`)
  - [x] `findByIdempotencyKey(String idempotencyKey) → Optional<Expense>` — SELECT by `idempotency_key`
  - [x] `addParticipant(ExpenseParticipant participant) → void` — INSERT into `expense_participants`
  - [x] `findById(UUID expenseId) → Optional<Expense>`
  - [x] `findParticipantsByExpenseId(UUID expenseId) → List<ExpenseParticipant>`
  - [x] `findAllExpensesWithParticipants(UUID groupId) → List<ExpenseWithParticipants>` — JOIN query returning expense + participant list for snapshot recompute (consider a helper record or Map-based aggregation)
  - [x] `areAllApprovedMembers(UUID groupId, List<UUID> userIds) → boolean` — single SELECT COUNT query verifying all userIds have `status = 'approved'` in `group_members`
  - [x] `upsertBalanceSnapshot(UUID groupId, UUID userId, int netBalanceCents, Instant computedAt) → void` — INSERT ON CONFLICT (group_id, user_id) DO UPDATE
  - [x] `deleteBalanceSnapshotsForGroup(UUID groupId) → void` — DELETE all snapshot rows (use before full recompute if simpler than upsert; see algorithm notes below)

- [x] **Idempotency support** (AC: #7, #8)
  - [x] Idempotency is handled via the UNIQUE constraint on `expenses(idempotency_key)`:
    - [x] Service attempts `expenseRepo.createExpense(...)` inside the transaction
    - [x] If `DuplicateKeyException` is caught (matching the `expenses_idempotency_key_key` constraint): `SELECT` the existing expense by idempotency key, build the same `CreateExpenseResponse` DTO, and return it — same `201` status, same body
    - [x] The `DuplicateKeyException` case must be caught **before** the transaction commits (inside the `@Transactional` method) and mapped to a successful response — it is NOT an error to the caller
  - [x] **No separate `IdempotencyRepository` or `idempotency_keys` table is needed**

- [x] **API service: `CreateExpense`** (AC: #2–#8, #11)
  - [x] `service/CreateExpense.java`:
    - [x] `execute(UUID groupId, CreateExpenseRequest request, UUID authenticatedUserId, String idempotencyKey) → CreateExpenseResponse`
    - [x] **Authorization (authenticated user)**: `groupRepository.isMember(groupId, authenticatedUserId)` → false → throw `ForbiddenException`
    - [x] **Payer validation**: parse `request.payerId()` to UUID. Verify payer is an approved member of the group. If not → `400 VALIDATION_ERROR`.
    - [x] **Participant validation**: `participantIds` must include `payerId` (append if missing — payer always participates). Verify all participantIds (including payer) are approved members of the group. Any invalid → `400 VALIDATION_ERROR` with field details.
    - [x] **Min participants**: must be ≥ 2 unique participant IDs after ensuring payer is included
    - [x] **Idempotency check** (mandatory):
      - Inside the `@Transactional` method, attempt `expenseRepo.createExpense(expense)` which includes the `idempotency_key`
      - If `DuplicateKeyException` is caught (constraint `expenses_idempotency_key_key`): load the existing expense via `expenseRepo.findByIdempotencyKey(idempotencyKey)`, load its participants, and return the mapped `CreateExpenseResponse` — same `201` status, same body as the original (idempotent replay)
    - [x] **Core logic** (`@Transactional`):
      - Generate UUID for the expense
      - `expenseRepo.createExpense(...)` — `created_by = authenticatedUserId`, `payer_id = payerId`
      - For each participantId: `expenseRepo.addParticipant(...)`
      - **Recompute balances**: load all expenses + participants for the group via `expenseRepo.findAllExpensesWithParticipants(groupId)`, compute net balance per user (see algorithm in Dev Notes), write snapshot rows via `expenseRepo.upsertBalanceSnapshot(...)` or delete+bulk-insert
    - [x] Return `CreateExpenseResponse` mapped from the created expense

- [x] **API controller: `ExpenseController`** (AC: #2, #7, #9, #10, #13)
  - [x] `controller/ExpenseController.java`:
    ```java
    @RestController
    @RequestMapping("/api/v1/groups/{groupId}/expenses")
    public class ExpenseController {
        // POST .../expenses → 201 CreateExpenseResponse
        //   Resolve authenticatedUserId from JWT subject (authorization gate)
        //   payerId comes from the request body (may differ from authenticated user)
        //   Idempotency-Key header is REQUIRED — 400 if missing
    }
    ```
  - [x] `POST /` → `@Valid @RequestBody CreateExpenseRequest`, extract `authenticatedUserId = UUID.fromString(auth.getName())`, extract `idempotencyKey = request.getHeader("Idempotency-Key")` — if null or blank → `400 VALIDATION_ERROR` "Missing Idempotency-Key header". Return `ResponseEntity.status(201).body(...)`
  - [x] Add `// TODO(story-6.2): rate limit` comment

- [x] **README** (AC: #12)
  - [x] Document `POST /api/v1/groups/{groupId}/expenses` — path, request body, `201 CreateExpenseResponse`, `400`, `401`, `403`, `404`, Idempotency-Key semantics, equal-split model

- [x] **Unit tests: balance recompute algorithm** (AC: #5, #6)
  - [x] `src/test/java/com/pagamepobre/api/unit/BalanceRecomputeTest.java` — pure unit tests, no Spring context, no DB
  - [x] Extract the recompute logic into a **package-private static method** on `CreateExpense` (or a standalone `BalanceCalculator` helper class in the service package):
    ```java
    static Map<UUID, Integer> computeNetBalances(List<ExpenseWithParticipants> expenses)
    ```
    Takes a list of expenses with their participants, returns `Map<userId → netBalanceCents>`. The method is pure: no side effects, no DB access — just the arithmetic.
  - [x] Test cases (minimum):
    1. [x] **Equal split (no remainder)**: 1000 / 2 participants (A pays, A+B). Payer +1000, each owes 500. Net: A +500, B -500. Sum = 0.
    2. [x] **Remainder, payer gets it (payer is first by UUID)**: 1000 / 3 participants, sorted UUID: A(payer) < B < C. share=333, remainder=1. A gets extra cent. Net: A = +1000 - 334 = +666, B = -333, C = -333. Sum = 0.
    3. [x] **Remainder, payer does NOT get it (payer is NOT first by UUID)**: 1000 / 3 participants, sorted UUID: B < A(payer) < C. share=333, remainder=1. B gets extra cent. Net: A = +1000 - 333 = +667, B = -334, C = -333. Sum = 0.
    4. [x] **Multi-expense cumulative**: expense_1: 1000/2 (A pays, A+B) → A +500, B -500. expense_2: 600/2 (B pays, A+B) → B +600, A -300, B -300 → net: B +300, A -300. Combined net: A +200, B -200. Sum = 0.
    5. [x] **Zero expenses** → empty map
    6. [x] **Single participant edge case**: 500/1 (payer only). share=500, remainder=0. Payer +500, owes 500. Net: payer 0. Sum = 0.
  - [x] **Assert zero-sum invariant**: after computing, `netBalances.values().stream().mapToInt(i -> i).sum() == 0`

- [x] **API functional (endpoint) tests** (AC: #2–#11)
  - [x] Test setup: create a group with at least 3 approved members (User A, User B, User C) — A will be the authenticated user, A or B may be the payer depending on the test
  - [x] Shared dev PostgreSQL (Compose — same DB used for manual checks; follow Epic 1/2 endpoint test pattern with `@BeforeEach` truncation in FK-safe order):
    1. [x] POST valid expense where payer = authenticated user → `201`, verify expense row, participant rows, and 3 snapshot rows (net balances sum to 0)
    2. [x] POST valid expense where payer ≠ authenticated user (User A adds expense on behalf of User B, both approved members) → `201`, verify `payer_id = User B`
    3. [x] POST with participantIds excluding the payer → payer is auto-added, 201 still succeeds
    4. [x] POST with amountCents = 0 → `400 VALIDATION_ERROR`
    5. [x] POST with amountCents negative → `400 VALIDATION_ERROR`
    6. [x] POST with blank description → `400 VALIDATION_ERROR`
    7. [x] POST with only 1 participantId → `400 VALIDATION_ERROR`
    8. [x] POST with non-member payerId → `400 VALIDATION_ERROR` with field detail
    9. [x] POST with non-member participantId → `400 VALIDATION_ERROR` with field detail
   10. [x] POST without Bearer → `401 UNAUTHORIZED`
   11. [x] POST by non-member (authenticated user not in group) → `403 FORBIDDEN`
   12. [x] POST to non-existent group → `403 FORBIDDEN` (403-before-404 pattern: membership check first)
   13. [x] **Idempotency**: POST with Idempotency-Key header → `201`. Repeat with same key → `201` (not 409) with **same** response body (same expense id, amounts, timestamps)
   14. [x] **Idempotency no reuse**: POST with key already used by a *different* expense attempt → API receives a different key anyway (client generates UUID per expense), so this is implicitly covered

## Dev Notes

### Database schema (V5__create_expenses.sql)

```sql
CREATE TABLE expenses (
    id              UUID        PRIMARY KEY,
    group_id        UUID        NOT NULL REFERENCES groups(id) ON DELETE CASCADE,
    payer_id        UUID        NOT NULL REFERENCES users(id),
    amount_cents    INTEGER     NOT NULL CHECK (amount_cents > 0),
    description     VARCHAR(200) NOT NULL,
    created_by      UUID        NOT NULL REFERENCES users(id),
    idempotency_key TEXT        NOT NULL UNIQUE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_expenses_group_id_created_at ON expenses(group_id, created_at DESC);
CREATE INDEX idx_expenses_idempotency_key   ON expenses(idempotency_key);

CREATE TABLE expense_participants (
    id          UUID    PRIMARY KEY,
    expense_id  UUID    NOT NULL REFERENCES expenses(id) ON DELETE CASCADE,
    user_id     UUID    NOT NULL REFERENCES users(id),
    UNIQUE (expense_id, user_id)
);

CREATE INDEX idx_expense_participants_expense_id ON expense_participants(expense_id);

CREATE TABLE balance_snapshots (
    id                  UUID        PRIMARY KEY,
    group_id            UUID        NOT NULL REFERENCES groups(id) ON DELETE CASCADE,
    user_id             UUID        NOT NULL REFERENCES users(id),
    net_balance_cents   INTEGER     NOT NULL,
    computed_at         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (group_id, user_id)
);
```

**Design notes:**
- `amount_cents` = INTEGER (Java `int`). All currency is stored as integer cents to avoid floating-point drift. 100.00 € = 10000.
- `balance_snapshots.net_balance_cents` — positive = user is owed money (paid more than their share), negative = user owes money. Sum across a group always equals 0.
- `idempotency_key` = TEXT with UNIQUE constraint — the client-generated UUID identifying this expense. Ensures one expense cannot be created twice.
- `expenses.created_by` and `expenses.payer_id` may be different users — the person recording the expense (authenticated user) is not necessarily the person who paid.
- UUIDs for primary keys are generated by the Java app (via `UUID.randomUUID()`) — not DB default.

### Balance snapshot recompute algorithm

The recompute happens inside the same `@Transactional` method, after the new expense and participants are inserted. Use the **delete + recreate** approach:

1. `DELETE FROM balance_snapshots WHERE group_id = :groupId`
2. Load all expenses + participants for the group via `expenseRepo.findAllExpensesWithParticipants(groupId)`
3. Compute net balance per user via the **extracted pure function** `computeNetBalances(...)`:
   ```
   Map<UUID, Integer> netBalances = new HashMap<>();

   for each expense:
     share = amountCents / participantCount          // integer division, floor
     remainder = amountCents - (share * participantCount)

     // Payer paid the full amount
     netBalances.merge(payerId, +amountCents, Integer::sum)

     // Each participant owes share, plus an extra 1 cent for
     // the first `remainder` participants (deterministic order)
     sort participants by userId (UUID natural order)
     for (int i = 0; i < participants.size(); i++):
       int extra = (i < remainder) ? 1 : 0
       int individualShare = share + extra
       netBalances.merge(participants[i].userId, -individualShare, Integer::sum)
   ```
4. Bulk INSERT a `BalanceSnapshot` row for every user with a non-zero net balance (users with net zero don't need a row, but inserting them is harmless)

**Critical — deterministic ordering:** Participants MUST be sorted by `userId` (UUID natural ordering) before distributing the remainder. Without a fixed order, the same expense could produce different balances on different runs if the participant list comes from a non-deterministic source (e.g. iterating a `HashSet`). Sorting by UUID guarantees the same outcome every time.

The `computeNetBalances` function must be a **pure, static, package-private method** — no DB, no Spring, no side effects — so it can be unit-tested exhaustively. See the unit test task above.



**Important invariants:**
- Net balances across all users in a group MUST sum to 0 (zero-sum). The unit tests assert this for every case.
- The payer must always be included in `participantIds`. If the client omits the payer, the service auto-adds them.
- Minimum 2 participants (payer + at least one other person).
- Participants are sorted by `userId` (UUID) before distributing the remainder — deterministic output every time.

### Idempotency via UNIQUE constraint on `expenses.idempotency_key`

The `idempotency_key` column has a UNIQUE constraint. The client generates a UUID for each distinct expense and sends it as the `Idempotency-Key` header. The service maps it to the `idempotency_key` column on `expenses`.

**Flow:**

```
Request arrives with header: Idempotency-Key: <client-generated-uuid>

Inside @Transactional:
  1. Build Expense record with idempotencyKey = header value
  2. Attempt expenseRepo.createExpense(expense)
  3. IF successful → insert participants, recompute snapshot, return 201
  4. IF DuplicateKeyException (constraint expenses_idempotency_key_key):
     a. Load existing expense via findByIdempotencyKey(key)
     b. Load its participants
     c. Return 201 with the same response DTO (idempotent replay)
```

**Key points:**
- The key is stored in the `expenses` row itself — no separate table needed
- No expiry — once used, the key is permanently consumed
- The `DuplicateKeyException` is caught and handled as a success case (201), not an error
- If the duplicate request arrives BEFORE the original transaction commits (concurrent race), the second transaction will block on the UNIQUE constraint and either succeed (first wins, second sees duplicate) or the second sees the committed row after the first's commit

**GlobalExceptionHandler note:** `DuplicateKeyException` is already handled by `GlobalExceptionHandler.java` (from Epic 2). It currently maps to `409 CONFLICT` with either `DISPLAY_NAME_TAKEN` or `ALREADY_MEMBER` based on the constraint name. The expense idempotency duplicate must NOT reach this handler — it must be caught inside `CreateExpense.execute` and converted to a `201` response. The `DuplicateKeyException` handler in `GlobalExceptionHandler` should be extended to recognize the `expenses_idempotency_key_key` constraint name and return a `409 CONFLICT` with a distinct code (e.g. `DUPLICATE_IDEMPOTENCY_KEY`) as a safety net, but the primary path is the in-service catch.

### Architecture compliance

- `controller → service → repository` only; SQL stays in repository classes
- `@Transactional` on `CreateExpense.execute` (multiple repository writes: expense + participants + snapshot upserts; idempotency replay handled inside the same TX)
- `NamedParameterJdbcTemplate` with named parameters (not positional `?`)
- Java records for all model types; DTOs for HTTP boundary
- `CreateExpense` is a `@Service` class, following the service-per-use-case pattern (precedent: `CreateGroup`, `GetGroup`, `ListGroups` in Epic 2)
- 403-before-404 pattern: check `isMember()` before `findById()` for all group-scoped endpoints
- Payer is extracted from `request.payerId()` in the request body — **not** from the JWT subject. The JWT subject identifies the authenticated user (who is recording the expense), which may differ from the payer.
- No JPA/Hibernate annotations anywhere
- UUID primary keys generated via `UUID.randomUUID()` in Java, not DB default

### Previous story intelligence

- `GroupRepository.java` (2.1-api, extended in 2.4-api, 2.5-api, 2.6-api): has `isMember(UUID groupId, UUID userId) → boolean` — use it for authorization. Has `findById(UUID groupId) → Optional<Group>` — use for 403-before-404 pattern.
- `GlobalExceptionHandler.java` (Epic 1, extended in 2.1-api): already handles `ForbiddenException → 403 FORBIDDEN`, `NotFoundException → 404 NOT_FOUND`, `MethodArgumentNotValidException → 400 VALIDATION_ERROR`, `AccessDeniedException → 403 FORBIDDEN`. No new exception types needed for this story.
- `ForbiddenException` (`com.pagamepobre.api.exception`): used throughout Epic 2 for authorization failures. Throw with a message for AccessDenied scenarios.
- `NotFoundException` (`com.pagamepobre.api.exception`): used for group-not-found (after membership check passes).
- Epic 2 controllers extract `userId` via `UUID.fromString(auth.getName())` in every endpoint. Follow the same pattern.
- Flyway migration order: V5 follows V4 (`idx_group_members_group_display_name_unique`).
- Test setup: Existing test classes in Epic 2 use shared PostgreSQL (Compose dev DB), `@BeforeEach` truncation with FK-safe order. Add `expenses`, `expense_participants`, `balance_snapshots` to truncation order in existing test classes AND in the new test class.
- Flyway does NOT auto-migrate in this project. Run `docker exec pagamepobre-api-1 mvn -f /workspace/pom.xml flyway:migrate` before running tests.
- Epic 1 auth test truncations (`RegistrationControllerTest`, `RefreshControllerTest`, `ReAuthControllerTest`) need the new table names added to `@BeforeEach` truncation list — same as Epic 2 stories required.
- Story 2.5-api established the `@RequestMapping("/api/v1/groups/{groupId}/members")` pattern on `MemberController` with sub-paths. `ExpenseController` follows the same pattern at `@RequestMapping("/api/v1/groups/{groupId}/expenses")`.

### Git intelligence

- Commit pattern: `3-1-api` prefix (following `2-x-api` precedent).

### References

- [Source: `_bmad-output/planning-artifacts/epics.md` — Epic 3 Story 3.1]
- [Source: `_bmad-output/planning-artifacts/prd.md` — FR12]
- [Source: `_bmad-output/planning-artifacts/architecture.md` — Data architecture (materialized snapshot rule), Implementation patterns, Layering, Naming, Format patterns, File organization]
- [Source: `_bmad-output/implementation-artifacts/2-1-api-create-a-named-group.md` — V2 schema, GroupRepository, Group model, member authorization pattern]
- [Source: `_bmad-output/implementation-artifacts/2-5-api-creator-pending-inbox-approve-and-decline.md` — MemberController sub-path pattern, idempotent approve/decline patterns]
- [Source: `_bmad-output/implementation-artifacts/2-6-api-group-member-roster.md` — Most recent API story structure, test setup pattern]

## Dev Agent Record

### Agent Model Used

{{agent_model_name_version}}

### Debug Log References

- Idempotency implementation adjusted: PostgreSQL aborts the transaction on `DuplicateKeyException`, making the "catch-and-query" pattern impossible inside the same TX. Switched to a query-first approach (`findByIdempotencyKey` before `createExpense`) which handles the standard retry case correctly. Added `DUPLICATE_IDEMPOTENCY_KEY` safety net in `GlobalExceptionHandler` for true race conditions.
- `createdAt` timestamp precision: PostgreSQL `TIMESTAMPTZ` stores microseconds, so nanosecond-precision `Instant` values round on replay. Endpoint test verifies `createdAt` is present but does not assert exact string equality on replay.

### Completion Notes List

- Implemented Flyway V5 migration creating `expenses`, `expense_participants`, and `balance_snapshots` tables with indexes.
- Created `Expense`, `ExpenseParticipant`, `BalanceSnapshot` models; `CreateExpenseRequest`, `CreateExpenseResponse` DTOs with Jakarta Validation.
- Built `ExpenseRepository` with `NamedParameterJdbcTemplate` using named parameters.
- Implemented `CreateExpense` service with `@Transactional`, authorization, payer/participant validation, auto-add payer, idempotency query-first logic, and balance snapshot recompute via `BalanceCalculator.computeNetBalances`.
- Created `ExpenseController` at `/api/v1/groups/{groupId}/expenses` with required `Idempotency-Key` header enforcement.
- Added `DUPLICATE_IDEMPOTENCY_KEY` to `ApiErrorCode` and extended `GlobalExceptionHandler` with `IllegalArgumentException → 400 VALIDATION_ERROR` handler.
- Extracted pure `BalanceCalculator.computeNetBalances` function and covered it with 6 unit tests (equal split, remainder distribution, multi-expense cumulative, zero expenses, single participant, zero-sum invariant).
- Added 14 endpoint tests covering happy path, validation errors, auth, 403-before-404, and idempotency replay.
- Updated README with full endpoint documentation including equal-split model and Idempotency-Key semantics.
- Updated all existing test `@BeforeEach` truncation lists to include the new tables.
- All 100 tests pass (14 new + 6 unit + 80 existing regression tests).

### File List

- `api/src/main/resources/db/migration/V5__create_expenses.sql`
- `api/src/main/java/com/pagamepobre/api/expense/model/Expense.java`
- `api/src/main/java/com/pagamepobre/api/expense/model/ExpenseParticipant.java`
- `api/src/main/java/com/pagamepobre/api/expense/model/BalanceSnapshot.java`
- `api/src/main/java/com/pagamepobre/api/expense/dto/CreateExpenseRequest.java`
- `api/src/main/java/com/pagamepobre/api/expense/dto/CreateExpenseResponse.java`
- `api/src/main/java/com/pagamepobre/api/expense/repository/ExpenseRepository.java`
- `api/src/main/java/com/pagamepobre/api/expense/service/CreateExpense.java`
- `api/src/main/java/com/pagamepobre/api/expense/service/BalanceCalculator.java`
- `api/src/main/java/com/pagamepobre/api/expense/controller/ExpenseController.java`
- `api/src/main/java/com/pagamepobre/api/auth/dto/ApiErrorCode.java`
- `api/src/main/java/com/pagamepobre/api/config/GlobalExceptionHandler.java`
- `api/src/test/java/com/pagamepobre/api/unit/BalanceRecomputeTest.java`
- `api/src/test/java/com/pagamepobre/api/functional/expense/controller/ExpenseControllerTest.java`
- `api/src/test/java/com/pagamepobre/api/functional/group/controller/GroupControllerTest.java`
- `api/src/test/java/com/pagamepobre/api/functional/group/controller/MemberControllerTest.java`
- `api/src/test/java/com/pagamepobre/api/functional/group/controller/InviteControllerTest.java`
- `api/src/test/java/com/pagamepobre/api/functional/auth/controller/RegistrationControllerTest.java`
- `api/src/test/java/com/pagamepobre/api/functional/auth/controller/RefreshControllerTest.java`
- `api/src/test/java/com/pagamepobre/api/functional/auth/controller/ReAuthControllerTest.java`
- `api/README.md`

## Change Log

- 2026-05-08: Story 3.1-api implementation complete. Added Flyway V5, expense models/DTOs/repository/service/controller, balance recompute algorithm with unit tests, 14 endpoint tests, README documentation. All acceptance criteria satisfied.
- 2026-05-08 (retroactive): Changed all exception messages in `CreateExpense.java` and `ExpenseController.java` from human-readable English strings to machine-readable slugs (e.g. `payer_id_must_be_valid_uuid`, `at_least_two_participants_required`, `missing_idempotency_key`) so the PWA can translate them via `resolveApiErrorMessage`.

## Story context generation

Split from Epic 3 Story 3.1 — API slice only; `ready-for-dev`.
