# Story 3.3-web: Edit expense per product rules — PWA

Status: done

## Story

As a group member,
I want to tap an edit button on any expense and correct its details,
so that ledger mistakes don't require deleting history when a correction is sufficient (FR14; UX-DR9).

## Split note

- **This file** owns: `updateExpense` API function, new locale keys, edit button on every `ExpenseListItem`, `EditExpenseSheet` component, and `ExpenseList` edit-state wiring.
- **Backend** (`PUT /api/v1/groups/{groupId}/expenses/{expenseId}`) lives in `3-3-api-edit-expense-per-product-rules.md`.
- **Order:** Implement after **3.3-api** is `done` (stable `PUT` endpoint required).
- **Depends on:** 3.2-web (`ExpenseList`, `ExpenseListItem` components, `api.ts` shapes), 3.1-web (`ExpenseFormSheet` — reference for form patterns), 3.3-api (stable API contract).

## Product rules (UI alignment with API)

- **Any approved group member** can edit any expense — no creator restriction. The edit button appears on every expense row unconditionally.
- No time limit — if you're in the group, you can edit any expense.

## Acceptance Criteria

1. **Given** an authenticated approved group member viewing the expense list,
   **When** the list loads,
   **Then** every expense row shows a pencil/edit icon button.

2. **And** when the edit button is tapped, a bottom sheet opens pre-filled with the expense's current amount (as a decimal string), payer, description, and participants.

3. **And** the sheet title is `"Editar gasto"` and the submit button text is `"Guardar cambios"`.

4. **And** when the user saves valid changes, `PUT /api/v1/groups/{groupId}/expenses/{expenseId}` is called (no `Idempotency-Key` header). On success: sheet closes, expense list reloads from page 1, a toast shows `"Gasto actualizado"`.

5. **And** the form validates the same rules as create: amount > 0, description ≤ 200 chars, payer selected, ≥ 2 participants. Validation errors are shown inline in Spanish.

6. **And** if the API returns an error, `resolveApiErrorMessage` maps it to a Spanish string shown inside the sheet.

7. **And** `npm run build` passes with zero TypeScript errors.

8. **And** new locale keys are added under `expense` in `web/src/locales/es.json`.

## Tasks / Subtasks

- [x] **`api.ts`: add `updatedAt` to existing interfaces and add `updateExpense`** (AC: #4)
  - [x] Add `updatedAt: string | null` to the existing `ExpenseListItem` interface (after `createdAt`):
    ```typescript
    export interface ExpenseListItem {
      id: string
      groupId: string
      payerId: string
      payerDisplayName: string | null
      amountCents: number
      description: string
      participantIds: string[]
      createdAt: string
      updatedAt: string | null    // ADD THIS
    }
    ```
  - [x] Add `updatedAt: string | null` to the existing `CreateExpenseResponse` interface (after `createdAt`):
    ```typescript
    export interface CreateExpenseResponse {
      id: string
      groupId: string
      amountCents: number
      description: string
      payerId: string
      participantIds: string[]
      createdAt: string
      updatedAt: string | null    // ADD THIS — null on creation
    }
    ```
  - [x] Add `UpdateExpenseResponse` interface (`updatedAt` is always a string — non-null after an update):
    ```typescript
    export interface UpdateExpenseResponse {
      id: string
      groupId: string
      amountCents: number
      description: string
      payerId: string
      participantIds: string[]
      createdAt: string
      updatedAt: string
    }
    ```
  - [x] Add `updateExpense` function (no `Idempotency-Key` header):
    ```typescript
    export async function updateExpense(
      token: string,
      groupId: string,
      expenseId: string,
      body: { payerId: string; amountCents: number; description: string; participantIds: string[] },
    ): Promise<UpdateExpenseResponse> {
      return request<UpdateExpenseResponse>(
        `/api/v1/groups/${groupId}/expenses/${expenseId}`,
        { method: 'PUT', token, body },
      )
    }
    ```

- [x] **`es.json`: add edit locale keys** (AC: #3, #4, #8)
  - [x] Add to the `expense` object in `web/src/locales/es.json`:
    ```json
    "editTitle": "Editar gasto",
    "editSubmit": "Guardar cambios",
    "editSuccess": "Gasto actualizado",
    "editButton": "Editar gasto"
    ```

- [x] **`ExpenseListItem.tsx`: add edit button** (AC: #1, #2)
  - [x] Add `onEdit: () => void` to `ExpenseListItemProps` (required — every row gets the button)
  - [x] Import `Pencil` from `lucide-react`
  - [x] In `ExpenseListItem.tsx`, reference `es.expense.editButton` for the `aria-label` (import `es` from locales, already available via the `t` const or a direct import)
  - [x] Render the button after the amount span:
    ```tsx
    <button
      type="button"
      onClick={onEdit}
      aria-label={es.expense.editButton}
      className="p-1 text-muted-foreground hover:text-foreground shrink-0"
    >
      <Pencil className="w-4 h-4" />
    </button>
    ```

- [x] **`EditExpenseSheet.tsx`: new controlled component** (AC: #2–#6)
  - [x] Create `web/src/features/groups/EditExpenseSheet.tsx`
  - [x] Props interface:
    ```typescript
    interface EditExpenseSheetProps {
      expense: ExpenseListItemType
      groupId: string
      open: boolean
      onOpenChange: (open: boolean) => void
      onUpdated: () => void
    }
    ```
  - [x] Imports: `useEffect, useState, useCallback` from react; `useAuth`, `useToast`; `Sheet, SheetContent, SheetTitle, SheetClose` from ui; `Button, Input, Label` from ui; `getGroupMembers, updateExpense, type RosterMember, ApiError` from `./api`; `resolveApiErrorMessage` from errors; `es` from locales. Import `type ExpenseListItem as ExpenseListItemType` from `./api`.
  - [x] `const t = es.expense`
  - [x] Initial form state from `expense` prop — set once via `useState` initializers:
    ```typescript
    const [payerId, setPayerId] = useState(expense.payerId)
    const [amount, setAmount] = useState(String(expense.amountCents / 100))
    const [participantIds, setParticipantIds] = useState<string[]>(expense.participantIds)
    const [description, setDescription] = useState(expense.description)
    ```
  - [x] Member loading state: `members: RosterMember[]`, `loadingMembers: boolean`, `membersError: string | null` — same pattern as `ExpenseFormSheet`
  - [x] Submit state: `submitting`, `submitError`, `amountError`, `payerError`, `participantsError`, `descriptionError` — same as `ExpenseFormSheet`
  - [x] `fetchMembers`: calls `getGroupMembers(accessToken, groupId)`, sets `members`. Does **not** reset `payerId` or `participantIds` — those are pre-filled from `expense`.
  - [x] `useEffect([open])`: when `open` becomes `true`, call `fetchMembers()` and clear submit/field errors. When `open` is `false`, no action.
  - [x] `validate()`, `handlePayerChange(newPayerId)`, `toggleParticipant(id)` — copy from `ExpenseFormSheet` verbatim (same logic).
  - [x] `handleSubmit()`:
    ```typescript
    async function handleSubmit() {
      setSubmitError(null)
      if (!validate()) return
      if (!accessToken) return
      setSubmitting(true)
      const amountCents = parseAmount(amount)!
      const bodyParticipantIds = Array.from(new Set([...participantIds, payerId]))
      try {
        await updateExpense(accessToken, groupId, expense.id, {
          payerId,
          amountCents,
          description: description.trim(),
          participantIds: bodyParticipantIds,
        })
        showToast(t.editSuccess)
        onOpenChange(false)
        onUpdated()
      } catch (err) {
        if (err instanceof ApiError) {
          setSubmitError(resolveApiErrorMessage(err))
        } else {
          setSubmitError('Algo salió mal. Intenta de nuevo.')
        }
        setSubmitting(false)
      }
    }
    ```
    No `crypto.randomUUID()` — `updateExpense` does not send `Idempotency-Key`.
  - [x] JSX: `<Sheet open={open} onOpenChange={onOpenChange}>` with **no** `SheetTrigger` — this is a controlled sheet.
  - [x] Form layout: identical to `ExpenseFormSheet` — amount field, payer select, participants checkboxes, description field, submit error, sticky footer. Use `t.editTitle`, `t.editSubmit`, `t.cancel`.
  - [x] Copy `parseAmount` from `ExpenseFormSheet` verbatim (or extract to a shared utility — but only if one already exists; otherwise just duplicate it).
  - [x] Copy `formatMemberLabel` from `ExpenseFormSheet` verbatim.

- [x] **`ExpenseList.tsx`: wire edit state** (AC: #1, #2, #4)
  - [x] Import `EditExpenseSheet` from `./EditExpenseSheet`
  - [x] Import `type ExpenseListItem as ExpenseListItemType` from `./api` (already imported as the type for `items`)
  - [x] Add state: `const [editingExpense, setEditingExpense] = useState<ExpenseListItemType | null>(null)`
  - [x] Pass `onEdit` to every `ExpenseListItem`:
    ```tsx
    {items.map(expense => (
      <ExpenseListItem
        key={expense.id}
        expense={expense}
        onEdit={() => setEditingExpense(expense)}
      />
    ))}
    ```
  - [x] Render `EditExpenseSheet` when an expense is being edited:
    ```tsx
    {editingExpense && (
      <EditExpenseSheet
        key={editingExpense.id}
        expense={editingExpense}
        groupId={groupId}
        open={true}
        onOpenChange={(open) => { if (!open) setEditingExpense(null) }}
        onUpdated={() => {
          setEditingExpense(null)
          fetchPage1()
        }}
      />
    )}
    ```
    Place this after the items list, before the sentinel div.
    `key={editingExpense.id}` ensures the component remounts (resetting form state) when a different expense is selected.

## Dev Notes

### `fetchPage1` in `ExpenseList`

`fetchPage1` is an `async function` defined inside `ExpenseList`. The `onUpdated` handler closes over it — no refactor needed. If the linter warns about missing deps on a `useCallback`, wrap it: `useCallback(async () => { ... }, [groupId, refreshKey, token])`.

### Pre-filling amount

`String(expense.amountCents / 100)` produces `"10"` for 1000 cents and `"10.5"` for 1050 cents. This is compatible with `parseAmount`'s `replace(',', '.') → parseFloat → round` logic.

### No `SheetTrigger` in `EditExpenseSheet`

`EditExpenseSheet` is fully controlled — it is only rendered when `editingExpense !== null`, and `open` is always `true` at that point. Closing happens via `onOpenChange(false)` triggered by user swipe-down, Escape key, or the `Cancelar` button (which is a `SheetClose`).

### `key={editingExpense.id}` ensures clean form state

Without `key`, editing expense A then tapping edit on expense B would show A's stale form values (React reuses the component instance). The `key` prop forces a remount, re-running `useState` initializers from the new `expense` prop.

### Architecture compliance

- Feature folder: `web/src/features/groups/`
- New component PascalCase: `EditExpenseSheet.tsx`
- Locale keys under existing `expense` object in `es.json`
- No hard-coded hex — Tailwind tokens only (`text-muted-foreground`, `text-foreground`, etc.)
- `Pencil` from `lucide-react` (already a project dependency)

### References

- [Source: `_bmad-output/planning-artifacts/epics.md` — Epic 3 Story 3.3]
- [Source: `_bmad-output/planning-artifacts/prd.md` — FR14]
- [Source: `_bmad-output/planning-artifacts/ux-design-specification.md` — `ExpenseFormSheet` patterns, Sheet/Drawer for create/edit on mobile, sticky footer, form patterns]
- [Source: `web/src/features/groups/ExpenseFormSheet.tsx` — form structure, `parseAmount`, `formatMemberLabel`, `validate`, `handlePayerChange`, `toggleParticipant`, member loading pattern]
- [Source: `web/src/features/groups/ExpenseList.tsx` — `fetchPage1`, state management, `IntersectionObserver`]
- [Source: `web/src/features/groups/ExpenseListItem.tsx` — row layout]
- [Source: `web/src/features/groups/api.ts` — `ExpenseListItem` interface, `createExpense` pattern, `request` helper]
- [Source: `web/src/lib/errors.ts` — `resolveApiErrorMessage`]
- [Source: `web/src/locales/es.json` — `expense` and `expenseList` keys]
- [Source: `_bmad-output/implementation-artifacts/3-3-api-edit-expense-per-product-rules.md` — product rules, API contract]

## Dev Agent Record

### Agent Model Used

deepseek-v4-pro

### Debug Log References

### Completion Notes List

- Added `updatedAt: string | null` to `ExpenseListItem` and `CreateExpenseResponse` interfaces in `api.ts`
- Added `UpdateExpenseResponse` interface (non-null `updatedAt`) in `api.ts`
- Added `updateExpense()` function in `api.ts` (PUT, no Idempotency-Key)
- Added 4 new locale keys to `es.json` under `expense`: `editTitle`, `editSubmit`, `editSuccess`, `editButton`
- Added `Pencil` icon edit button to every `ExpenseListItem` with `aria-label` from locales
- Created `EditExpenseSheet.tsx` — a fully controlled bottom sheet following `ExpenseFormSheet` patterns (validation, member loading, payer/participant toggles, error handling, sticky footer)
- Wired `ExpenseList.tsx` with `editingExpense` state, `onEdit` handler, and `EditExpenseSheet` rendering with `key` prop for clean remounts
- `npm run build` passes with zero TypeScript errors
- All 123 existing API tests pass (no regressions)

### File List

- `web/src/features/groups/api.ts` (modified)
- `web/src/locales/es.json` (modified)
- `web/src/features/groups/ExpenseListItem.tsx` (modified)
- `web/src/features/groups/EditExpenseSheet.tsx` (new)
- `web/src/features/groups/ExpenseList.tsx` (modified)

## Change Log

- 2026-05-09: Implemented edit expense UI — `updateExpense` API function, edit button on every expense row, `EditExpenseSheet` controlled component, locale keys, and `ExpenseList` wiring. Build and test suite pass.
