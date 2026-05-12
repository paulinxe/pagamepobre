# Story 3.6-api: Payer optional as expense participant — API

Status: done

## Story

As an API service,
I want to allow the expense payer to not be listed as a participant,
So that members can record expenses where they paid on behalf of others without being part of the split (FR12).

## Split note

- **This file** owns the service-layer rule change in `CreateExpense` and `UpdateExpense`, the corresponding test updates, and the balance snapshot impact verification.
- **PWA** (`ExpenseFormSheet` payer/participant logic, UI unlock, locale fixes) lives in `3-6-web-payer-optional-as-expense-participant.md`.
- **Order:** Ship **3.6-api** first; Web story depends on stable API behavior.
- **Depends on:** 3.1-api (done) — `CreateExpense`, `UpdateExpense`, `BalanceCalculator`, `ExpenseRepository`.

## Background / Problem

The current `CreateExpense` (and `UpdateExpense`) implementation **auto-adds the payer to `participantIds`** if missing, then enforces a minimum of 2 unique participants. This makes it impossible to record an expense where the payer is not among the split participants (e.g. a parent paying for two friends' dinner — the parent is the payer, the two friends are the participants, the parent owes nothing). The auto-add also causes a validation error when only 1 participant is passed and payer is auto-added, resulting in an "at_least_two_participants_required" error.

## Acceptance Criteria

1. **Given** a valid expense POST with `payerId = A` and `participantIds = [B, C]` (A not in participants),
   **When** the request is processed,
   **Then** the API returns `201` and the response `participantIds` contains exactly `[B, C]` — payer A is **not** auto-added.

2. **And** the balance snapshot correctly reflects the payer as creditor: A receives `+amountCents`, B and C each receive `-(amountCents / 2)`. The zero-sum invariant holds.

3. **Given** a valid expense PUT with `payerId = A` and `participantIds = [B, C]` (A not in participants),
   **When** the update is processed,
   **Then** the same behavior applies: participants are stored as-is, payer is not forced in.

4. **And** the minimum-2-participants rule remains enforced: `participantIds` with fewer than 2 unique entries (after deduplication) still returns `400 VALIDATION_ERROR` with code `at_least_two_participants_required`. The payer is **no longer counted** toward this minimum.

5. **And** all existing valid expense scenarios (payer also in participants, etc.) continue to work — no regressions.

6. **And** the test `post_expense_without_payer_in_participants_auto_adds_payer` is replaced by a test that verifies the new behavior: payer not in participants → `201`, response contains exactly the submitted participants without the payer.

## Tasks / Subtasks

- [x] **`CreateExpense.java` — remove auto-add payer** (AC: #1, #2, #4)
  - [x] Delete the block (currently lines ~64–67):
    ```java
    // Auto-add payer if missing
    if (!participantIds.contains(payerId)) {
        participantIds.add(payerId);
    }
    ```
  - [x] Keep the min-2 check immediately after (no other changes to validation order)
  - [x] No change to payer validation — payer must still be an approved group member

- [x] **`UpdateExpense.java` — remove auto-add payer** (AC: #3, #4)
  - [x] Delete the same block (currently lines ~63–65 in `UpdateExpense.java`):
    ```java
    if (!participantIds.contains(payerId)) {
        participantIds.add(payerId);
    }
    ```
  - [x] Keep min-2 check and all other validation unchanged

- [x] **`ExpenseControllerTest.java` — replace obsolete test** (AC: #6)
  - [x] **Delete** `post_expense_without_payer_in_participants_auto_adds_payer` (currently asserts `participantIds.length() = 3` after auto-add)
  - [x] **Add** `post_expense_payer_not_in_participants_returns_201_with_original_participants`:
    - Payer = A, participants = [B, C]
    - Asserts `201`, `participantIds.length() = 2`, participants are exactly B and C
    - Asserts `payer_id` in DB = A
    - Asserts balance snapshot: A has positive net, B and C have negative net, sum = 0
  - [x] **Add** `post_expense_payer_not_in_participants_balance_is_correct`:
    - Payer = A, amount = 1000, participants = [B, C]
    - Verifies: A net = +1000, B net = -500, C net = -500 in `balance_snapshots`

- [x] **Verify no regression in `ExpenseUpdateControllerTest.java`** (AC: #5)
  - [x] Inspect existing update tests — all pass payer as one of the participants explicitly, so no changes should be needed; confirm this is the case

## Dev Notes

### Exact code to remove

`api/src/main/java/com/pagamepobre/api/expense/service/CreateExpense.java` — remove these lines:
```java
// Auto-add payer if missing
if (!participantIds.contains(payerId)) {
    participantIds.add(payerId);
}
```

`api/src/main/java/com/pagamepobre/api/expense/service/UpdateExpense.java` — remove the identical block.

The `participantIds` list is already built as a mutable `Collectors.toList()` before this block, so the removal is clean — just delete the 3 lines.

### Balance math is already correct

`BalanceCalculator.computeNetBalances` (already implemented) credits the payer `+amountCents` unconditionally, then debits each participant their share. Payer not being in the participant list is already a valid input: the math produces the correct creditor-only balance for the payer. No changes to `BalanceCalculator` needed.

Example: payer=A, participants=[B, C], amount=1000
- A: +1000
- B: -500
- C: -500
- Sum = 0 ✓

### Existing test scenario to delete and replace

The test `post_expense_without_payer_in_participants_auto_adds_payer` at line ~99 in `ExpenseControllerTest.java` asserts the old auto-add behavior (expects 3 participants even though only 2 were submitted). This test must be **replaced** — do not simply comment it out.

### Architecture compliance

- No new files; changes are confined to `CreateExpense.java`, `UpdateExpense.java`, and `ExpenseControllerTest.java`
- `@Transactional` boundary, `controller → service → repository` layering, `NamedParameterJdbcTemplate` — all unchanged
- Test pattern: `@BeforeEach` truncation via `TestDbTruncator.truncateAll(jdbcTemplate)` — already in place

### Running tests

```bash
docker exec pagamepobre-api-1 mvn -f /workspace/pom.xml test
```

All tests must pass including the full existing regression suite.

### Previous story intelligence

- Auto-add payer was introduced in 3.1-api (see Dev Agent Record: "auto-add payer" in `CreateExpense`). Both `CreateExpense` and `UpdateExpense` contain the same block.
- The `BalanceCalculator` unit tests include a "single participant edge case" that proves the math works when payer is the sole participant — the algorithm handles payer-not-in-participants naturally.
- The idempotency query-first approach in `CreateExpense` (pre-check via `findByIdempotencyKey` before the INSERT) is unaffected by this change.

### References

- `api/src/main/java/com/pagamepobre/api/expense/service/CreateExpense.java` — lines 64–67 to remove
- `api/src/main/java/com/pagamepobre/api/expense/service/UpdateExpense.java` — lines 63–65 to remove
- `api/src/test/java/com/pagamepobre/api/functional/expense/controller/ExpenseControllerTest.java` — test `post_expense_without_payer_in_participants_auto_adds_payer` to replace
- `api/src/main/java/com/pagamepobre/api/expense/service/BalanceCalculator.java` — no changes needed

## Dev Agent Record

### Agent Model Used

deepseek-v4-pro (via OpenCode)

### Debug Log References

### Completion Notes List

- Removed auto-add payer block from `CreateExpense.java` (lines 64–67)
- Removed auto-add payer block from `UpdateExpense.java` (lines 63–65)
- Deleted obsolete test `post_expense_without_payer_in_participants_auto_adds_payer`
- Added `post_expense_payer_not_in_participants_returns_201_with_original_participants` — verifies 201, participantIds=[B,C] (no payer auto-add), db payer_id=A, snapshot sum=0
- Added `post_expense_payer_not_in_participants_balance_is_correct` — verifies exact net balances: payer +1000, each participant -500
- Confirmed no regression: all 153 tests pass (ExpenseUpdateControllerTest: 11/11 pass, all existing tests green)
- No changes to BalanceCalculator, ExpenseRepository, or any other service
- Build: SUCCESS

### File List

- api/src/main/java/com/pagamepobre/api/expense/service/CreateExpense.java (modified — removed auto-add payer block)
- api/src/main/java/com/pagamepobre/api/expense/service/UpdateExpense.java (modified — removed auto-add payer block)
- api/src/test/java/com/pagamepobre/api/functional/expense/controller/ExpenseControllerTest.java (modified — replaced 1 test, added 2 tests)
- _bmad-output/implementation-artifacts/sprint-status.yaml (modified — status updated)
- _bmad-output/implementation-artifacts/3-6-api-payer-optional-as-expense-participant.md (modified — tasks, status, agent record)

## Change Log

- 2026-05-12: Removed auto-add payer logic from CreateExpense and UpdateExpense; replaced obsolete test with two new tests verifying payer-optional behavior; all 153 tests pass.
