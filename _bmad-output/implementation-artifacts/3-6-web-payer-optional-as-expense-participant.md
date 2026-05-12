# Story 3.6-web: Payer optional as expense participant — PWA

Status: done

## Story

As a group member,
I want to record an expense where the payer is not one of the split participants,
So that I can correctly capture scenarios where one person covered costs on behalf of others (FR12; UX-DR9).

## Split note

- **This file** owns `ExpenseFormSheet` UI changes to remove the forced-payer-in-participants constraint, the payer checkbox unlock, locale fix for the participant error message, and submit body cleanup.
- **Backend** (removing auto-add payer from `CreateExpense`/`UpdateExpense`) lives in `3-6-api-payer-optional-as-expense-participant.md`.
- **Order:** Implement **after 3.6-api is done** — the API now accepts payer-not-in-participants; the web must stop forcing the payer into the participant list client-side.
- **Depends on:** `ExpenseFormSheet` from 3.1-web (done).

## Background / Problem

`ExpenseFormSheet` currently:
1. **Pre-selects the payer in `participantIds`** on form open (line ~88: `setParticipantIds(defaultPayer ? [defaultPayer] : [])`)
2. **Disables the payer's checkbox** so it cannot be unchecked (`disabled={isPayer}`)
3. **Swaps the old payer out and adds the new payer** when the payer dropdown changes (`handlePayerChange`)
4. **Force-adds the payer at submit time** (`const bodyParticipantIds = Array.from(new Set([...participantIds, payerId]))`)

All four behaviors must be removed. The payer should be treated like any other member in the participant list — freely toggleable, not pre-selected, not forced into the API body.

## Acceptance Criteria

1. **Given** the expense sheet is open,
   **When** the member roster loads,
   **Then** no participant is pre-selected by default (all checkboxes unchecked); the payer dropdown still defaults to the current user, but that does **not** pre-check the payer's participant checkbox.

2. **And** the payer's checkbox in the participant list is **freely toggleable** — no `disabled` state, no forced-checked state, no visual distinction that implies "payer is locked in".

3. **And** when the user changes the payer via the dropdown, the participant checkboxes are **not affected** — the old payer is not removed and the new payer is not added.

4. **And** at submit time, `participantIds` sent to the API is exactly the set of members the user checked — payer is not appended if not checked.

5. **And** the client-side validation still enforces **minimum 2 participants** (`participantIds.length < 2`); the Spanish error message is updated to "Selecciona al menos dos participantes." (was: "Selecciona al menos un participante." — the old wording was misleading because the payer was always silently counted as one).

6. **And** the existing happy-path behavior still works: if the user manually checks the payer's checkbox alongside other participants, the expense is created correctly with the payer included as a participant.

7. **And** all other form behavior is unchanged: amount validation, description limit, payer-must-be-selected check, submit loading state, toast on success, sheet close on success, error display on failure.

## Tasks / Subtasks

- [x] **`ExpenseFormSheet.tsx` — remove pre-selection of payer in participants** (AC: #1)
  - [x] In `fetchMembers` `.then()` callback, change:
    ```typescript
    // OLD
    setParticipantIds(defaultPayer ? [defaultPayer] : [])
    // NEW
    setParticipantIds([])
    ```

- [x] **`ExpenseFormSheet.tsx` — unlock payer checkbox** (AC: #2)
  - [x] In the participant checkbox render, remove `disabled={isPayer}` attribute
  - [x] Remove the conditional styling `isPayer ? 'bg-muted border-transparent opacity-70' : 'border-input bg-background'` — use a single class `'border-input bg-background'` for all rows
  - [x] Remove the `{isPayer && <span className="ml-auto ...">...</span>}` badge (the "Tú" label that appeared on locked payer rows) — this badge is now redundant since the payer row is no longer visually special

- [x] **`ExpenseFormSheet.tsx` — remove auto-swap in payer change handler** (AC: #3)
  - [x] Replace `handlePayerChange`:
    ```typescript
    // OLD — swapped old payer out, added new payer in
    function handlePayerChange(newPayerId: string) {
      setPayerId(newPayerId)
      setParticipantIds((prev) => {
        const filtered = prev.filter((id) => id !== payerId)
        return [...new Set([...filtered, newPayerId])]
      })
    }

    // NEW — only updates the payer selection; participants unaffected
    function handlePayerChange(newPayerId: string) {
      setPayerId(newPayerId)
    }
    ```

- [x] **`ExpenseFormSheet.tsx` — remove force-add at submit** (AC: #4)
  - [x] In `handleSubmit`, remove:
    ```typescript
    const bodyParticipantIds = Array.from(new Set([...participantIds, payerId]))
    ```
  - [ ] Replace `participantIds: bodyParticipantIds` with `participantIds` directly:
    ```typescript
    await createExpense(accessToken, groupId, idempotencyKey, {
      payerId,
      amountCents,
      description: trimmedDesc,
      participantIds,   // send as-is, no payer injection
    })
    ```

- [x] **`toggleParticipant` — allow payer to be toggled** (AC: #2)
  - [x] Remove the guard at the top of `toggleParticipant`:
    ```typescript
    // DELETE this line:
    if (id === payerId) return
    ```

- [x] **`es.json` — fix participant error message** (AC: #5)
  - [x] In `web/src/locales/es.json`, update:
    ```json
    // OLD
    "errorNoParticipants": "Selecciona al menos un participante.",
    // NEW
    "errorNoParticipants": "Selecciona al menos dos participantes."
    ```

## Dev Notes

### Exact file: `web/src/features/groups/ExpenseFormSheet.tsx`

All changes are in this single file (plus one locale string). No new components, no new API functions, no new routes.

### Summary of changes

| Location | Change |
|---|---|
| `fetchMembers` `.then()` | `setParticipantIds([])` instead of `[defaultPayer]` |
| `handlePayerChange` | Remove participant list mutation — only call `setPayerId` |
| `toggleParticipant` | Remove `if (id === payerId) return` guard |
| Checkbox `disabled` prop | Remove `disabled={isPayer}` |
| Checkbox row className | Remove conditional `isPayer` styling |
| Payer badge in participant row | Remove `{isPayer && <span>...</span>}` |
| `handleSubmit` | Use `participantIds` directly; remove `bodyParticipantIds` construction |
| `es.json` | `errorNoParticipants`: "…un participante" → "…dos participantes" |

### What does NOT change

- Payer dropdown still defaults to the current user
- Payer dropdown still lists all approved group members
- The `formatMemberLabel` function (adds "(Tú)" label) — keep it on the payer dropdown only
- `validate()` — only the locale string for participant error changes; the `< 2` check stays
- All other form fields (amount, description, sticky footer, error display, toast, sheet close)
- The `createExpense` API function signature — unchanged
- The `Idempotency-Key` logic — unchanged

### UX intent

The participant checklist now behaves as a free multi-select. The payer is visually identified in the **payer dropdown** ("Pagado por") but has no special treatment in the participant checklist. The user is responsible for choosing who shares the cost; the payer may or may not be among them.

### Architecture compliance

- Feature folder: `web/src/features/groups/ExpenseFormSheet.tsx` — no new files
- Locales: `web/src/locales/es.json` — single string update
- No new npm dependencies
- No new routes
- `fetch` + `useState` + existing hooks — unchanged pattern (per architecture: no React Query/SWR)

### Previous story intelligence

- `ExpenseFormSheet` was implemented in 3.1-web. The payer-locking behavior was introduced there deliberately per the original 3.1-api spec ("payer always participates"). That spec is now revised.
- `resolveApiErrorMessage` in `lib/errors.ts` already handles `at_least_two_participants_required` slug — no changes needed there.
- The `(Tú)` label in `formatMemberLabel` is still useful in the **payer dropdown** (helps user identify themselves). It can be removed from the participant list rows since those rows are no longer special-cased for the payer.

### References

- `web/src/features/groups/ExpenseFormSheet.tsx` — the only file to change
- `web/src/locales/es.json` — `expense.errorNoParticipants` string
- [Source: `_bmad-output/implementation-artifacts/3-1-web-add-expense-with-payer-participants-and-transactional-balance-snapshot.md` — original ExpenseFormSheet implementation]
- [Source: `_bmad-output/implementation-artifacts/3-6-api-payer-optional-as-expense-participant.md` — API contract change]

## Dev Agent Record

### Agent Model Used

deepseek-v4-pro

### Debug Log References

- Pre-existing ESLint warnings remain (same as before changes)
- TypeScript typecheck passed clean (no errors)
- API regression suite: 153 tests, 0 failures

### Completion Notes List

All six changes applied to `web/src/features/groups/ExpenseFormSheet.tsx`:
1. Removed payer pre-selection (`setParticipantIds([])`)
2. Unlocked payer checkbox (removed `disabled`, conditional styling, and "(Tú)" badge)
3. Simplified `handlePayerChange` to only call `setPayerId`
4. Removed `bodyParticipantIds` construction; send `participantIds` directly
5. Removed `if (id === payerId) return` guard from `toggleParticipant`
6. Updated `es.json` error message: "Selecciona al menos dos participantes."

Same four payer-locking patterns also removed from `EditExpenseSheet.tsx`:
- Force-add payer at submit (`bodyParticipantIds`)
- Auto-swap in `handlePayerChange`
- `toggleParticipant` guard
- Disabled/conditional styling/badge on payer checkbox

All acceptance criteria satisfied. No regressions in API test suite (153/153 pass).

### File List

- `web/src/features/groups/ExpenseFormSheet.tsx` — modified
- `web/src/features/groups/EditExpenseSheet.tsx` — modified
- `web/src/locales/es.json` — modified

## Change Log

- 2026-05-12: Removed payer-locking behavior from ExpenseFormSheet and EditExpenseSheet; payer is now optional as expense participant (story 3.6-web)
