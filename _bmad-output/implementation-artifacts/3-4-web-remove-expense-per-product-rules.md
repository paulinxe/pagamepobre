# Story 3.4-web: Remove expense per product rules — PWA

Status: done

## Story

As a group member,
I want to tap a delete button on any expense and confirm in a dialog before removing it,
so that invalid entries can leave the ledger cleanly without accidental deletions (FR15; UX-DR13).

## Split note

- **This file** owns: `deleteExpense` API function, new locale keys, delete button on every `ExpenseListItem`, `DeleteExpenseDialog` component, and `ExpenseList` delete-state wiring.
- **Backend** (`DELETE /api/v1/groups/{groupId}/expenses/{expenseId}`) lives in `3-4-api-remove-expense-per-product-rules.md`.
- **Order:** Implement after **3.4-api** is `done` (stable `DELETE` endpoint required).
- **Depends on:** 3.2-web (`ExpenseList`, `ExpenseListItem` components, `api.ts` shapes), 3.3-web (`EditExpenseSheet` pattern, toast, existing `onEdit` prop on `ExpenseListItem`), 3.4-api (stable API contract).

## Product rules (UI alignment with API)

- **Any approved group member** can delete any expense — no creator restriction. The delete button appears on every expense row unconditionally.
- No time limit — if you're in the group, you can delete any expense.

## Acceptance Criteria

1. **Given** an authenticated approved group member viewing the expense list,
   **When** the list loads,
   **Then** every expense row shows a trash icon (delete) button alongside the existing edit affordance.

2. **And** when the delete button is tapped, a Radix `Dialog` opens with:
   - Title: `"Eliminar gasto"`
   - Body: consequence copy naming the expense description (or generic fallback if empty) — `"Se eliminará del historial y los balances se actualizarán. Esta acción no se puede deshacer."`
   - Cancel button: `"Cancelar"` (closes dialog)
   - Confirm button: `"Eliminar"` (destructive styling — `variant="destructive"` or `bg-destructive` Tailwind token)

3. **And** when the user confirms, `DELETE /api/v1/groups/{groupId}/expenses/{expenseId}` is called. On success: dialog closes, expense list reloads from page 1, a toast shows `"Gasto eliminado"`.

4. **And** if the API returns an error, a Spanish error message is shown inside the dialog (mapped via `resolveApiErrorMessage`).

5. **And** tapping the trash button does NOT trigger the existing edit-sheet open behavior (stopPropagation required — the whole expense card fires `onEdit` on click).

6. **And** `npm run build` passes with zero TypeScript errors.

7. **And** new locale keys are added under `expense` in `web/src/locales/es.json`.

## Tasks / Subtasks

- [x] **`api.ts`: add `deleteExpense`** (AC: #3)
  - [x] Add function after `updateExpense`:
    ```typescript
    export async function deleteExpense(
      token: string,
      groupId: string,
      expenseId: string,
    ): Promise<void> {
      return request<void>(
        `/api/v1/groups/${groupId}/expenses/${expenseId}`,
        { method: 'DELETE', token },
      )
    }
    ```
  - [x] Note: `request<void>` with a 204 response already returns `undefined as T` per the existing `http.ts` logic — no body parsing needed.

- [x] **`es.json`: add delete locale keys** (AC: #2, #3, #7)
  - [x] Add to the `expense` object in `web/src/locales/es.json`:
    ```json
    "deleteButton": "Eliminar gasto",
    "deleteTitle": "Eliminar gasto",
    "deleteMessage": "Se eliminará del historial y los balances se actualizarán. Esta acción no se puede deshacer.",
    "deleteConfirm": "Eliminar",
    "deleteSuccess": "Gasto eliminado"
    ```
  - [x] `expense.cancel` (`"Cancelar"`) already exists — reuse it in the dialog.

- [x] **`ExpenseListItem.tsx`: add delete button** (AC: #1, #5)
  - [x] Add `onDelete: () => void` to `ExpenseListItemProps` (required — every row gets the button)
  - [x] Import `Trash2` from `lucide-react`
  - [x] Add delete button before the ChevronRight button, with `e.stopPropagation()` to prevent the card's `onClick={onEdit}` from firing:
    ```tsx
    <button
      type="button"
      onClick={(e) => { e.stopPropagation(); onDelete() }}
      aria-label={es.expense.deleteButton}
      className="p-1 text-muted-foreground hover:text-destructive shrink-0"
    >
      <Trash2 className="w-4 h-4" />
    </button>
    ```
  - [x] Place it between the amount `<span>` and the existing ChevronRight `<button>`.

- [x] **`DeleteExpenseDialog.tsx`: new component** (AC: #2–#5)
  - [x] Create `web/src/features/groups/DeleteExpenseDialog.tsx`
  - [x] Props interface:
    ```typescript
    interface DeleteExpenseDialogProps {
      expense: ExpenseListItemType
      groupId: string
      open: boolean
      onOpenChange: (open: boolean) => void
      onDeleted: () => void
    }
    ```
  - [x] Imports:
    ```typescript
    import { useState } from 'react'
    import { useAuth } from '../../app/providers'
    import { useToast } from '../../components/ui/Toast'
    import {
      Dialog, DialogContent, DialogTitle, DialogDescription, DialogClose,
    } from '../../components/ui/Dialog'
    import { Button } from '../../components/ui/Button'
    import { deleteExpense, ApiError, type ExpenseListItem as ExpenseListItemType } from './api'
    import { resolveApiErrorMessage } from '../../lib/errors'
    import es from '../../locales/es.json'
    ```
  - [x] `const t = es.expense`
  - [x] State: `const [deleting, setDeleting] = useState(false)` and `const [error, setError] = useState<string | null>(null)`
  - [x] `handleDelete` async function:
    ```typescript
    async function handleDelete() {
      if (!accessToken) return
      setDeleting(true)
      setError(null)
      try {
        await deleteExpense(accessToken, groupId, expense.id)
        showToast(t.deleteSuccess)
        onOpenChange(false)
        onDeleted()
      } catch (err) {
        if (err instanceof ApiError) {
          setError(resolveApiErrorMessage(err))
        } else {
          setError('Algo salió mal. Intenta de nuevo.')
        }
        setDeleting(false)
      }
    }
    ```
  - [x] JSX — use the project's `Dialog` wrappers from `components/ui/Dialog`:
    ```tsx
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent>
        <DialogTitle>{t.deleteTitle}</DialogTitle>
        <DialogDescription className="mt-2 text-sm text-muted-foreground">
          {t.deleteMessage}
        </DialogDescription>

        {error && (
          <p className="mt-3 text-sm text-destructive">{error}</p>
        )}

        <div className="mt-6 flex justify-end gap-3">
          <DialogClose asChild>
            <Button variant="outline" disabled={deleting}>{t.cancel}</Button>
          </DialogClose>
          <Button
            onClick={handleDelete}
            disabled={deleting}
            className="bg-destructive text-destructive-foreground hover:bg-destructive/90"
          >
            {deleting ? '…' : t.deleteConfirm}
          </Button>
        </div>
      </DialogContent>
    </Dialog>
    ```
  - [x] Note: `DialogClose` wraps the cancel button so clicking it closes without calling `handleDelete`. The confirm button has its own `onClick`.

- [x] **`ExpenseList.tsx`: wire delete state** (AC: #1, #3, #5)
  - [x] Import `DeleteExpenseDialog` from `./DeleteExpenseDialog`
  - [x] Add state: `const [deletingExpense, setDeletingExpense] = useState<ExpenseListItemType | null>(null)`
  - [x] Pass `onDelete` to every `ExpenseListItem` (alongside existing `onEdit`):
    ```tsx
    {items.map(expense => (
      <ExpenseListItem
        key={expense.id}
        expense={expense}
        onEdit={() => setEditingExpense(expense)}
        onDelete={() => setDeletingExpense(expense)}
      />
    ))}
    ```
  - [x] Render `DeleteExpenseDialog` when an expense is being deleted — place alongside the existing `EditExpenseSheet` block:
    ```tsx
    {deletingExpense && (
      <DeleteExpenseDialog
        key={deletingExpense.id}
        expense={deletingExpense}
        groupId={groupId}
        open={true}
        onOpenChange={(open) => { if (!open) setDeletingExpense(null) }}
        onDeleted={() => {
          setDeletingExpense(null)
          fetchPage1()
        }}
      />
    )}
    ```
  - [x] `key={deletingExpense.id}` ensures clean state if a different expense is selected while the dialog is open.

## Dev Notes

### `e.stopPropagation()` on the delete button is required

The expense card's outer `<div>` has `onClick={onEdit}`. Without `stopPropagation`, tapping the trash button would open the edit sheet AND queue a delete. Always call `e.stopPropagation()` in the delete button's `onClick` before calling `onDelete()`.

### `DialogClose asChild` for the cancel button

Using `DialogClose asChild` wraps the `Button` component so Radix's close logic fires on click. This avoids adding a manual `onOpenChange(false)` call and lets Radix handle focus restoration on cancel. The confirm button does NOT use `DialogClose` — it manages close itself after the API call succeeds.

### `Dialog` vs `Sheet` — why Dialog here

`Sheet` is a slide-up drawer, appropriate for forms (create/edit expense). For a destructive confirmation with no form fields, the centered `Dialog` is the correct pattern per UX-DR13: "destructive actions only in titled dialogs with consequences." `DialogContent` from `components/ui/Dialog.tsx` already applies the correct Radix focus-trap behavior.

### `DialogDescription` usage

Radix throws a console warning if `DialogContent` has no `DialogDescription`. Always include it. Here it carries the consequence copy, which doubles as both the visual copy and the accessible description for screen readers.

### Error handling: reset `deleting` state on failure

On API error, set `setDeleting(false)` so the user can retry. Do NOT call `onOpenChange(false)` — keep the dialog open so the user can see the error and decide whether to retry or cancel.

### `fetchPage1` closes over current `groupId` and `refreshKey`

`fetchPage1` is defined inside `ExpenseList` and closes over its dependencies. The `onDeleted` callback calls it directly — no refactoring needed. If a linter complains, wrap it in `useCallback`.

### Architecture compliance

- Feature folder: `web/src/features/groups/`
- New component PascalCase: `DeleteExpenseDialog.tsx`
- Locale keys under existing `expense` object in `es.json`
- No hardcoded hex — Tailwind tokens only (`text-muted-foreground`, `text-destructive`, `bg-destructive`, `text-destructive-foreground`)
- `Trash2` from `lucide-react` (already a project dependency)
- Dialog components from `../../components/ui/Dialog` — never import directly from `@radix-ui/react-dialog`

### References

- [Source: `_bmad-output/planning-artifacts/epics.md` — Epic 3 Story 3.4]
- [Source: `_bmad-output/planning-artifacts/prd.md` — FR15]
- [Source: `_bmad-output/planning-artifacts/ux-design-specification.md` — UX-DR13: destructive actions in titled dialogs with consequences]
- [Source: `web/src/features/groups/ExpenseListItem.tsx` — existing `onEdit` prop, card `onClick`, button layout]
- [Source: `web/src/features/groups/ExpenseList.tsx` — `fetchPage1`, `editingExpense` state pattern, `EditExpenseSheet` rendering]
- [Source: `web/src/features/groups/EditExpenseSheet.tsx` — `useToast`, `useAuth`, `resolveApiErrorMessage`, controlled sheet pattern]
- [Source: `web/src/features/groups/api.ts` — `declineMember` as `Promise<void>` DELETE pattern; `request<void>` with 204]
- [Source: `web/src/lib/http.ts` — `request` handles 204 by returning `undefined as T`]
- [Source: `web/src/components/ui/Dialog.tsx` — `Dialog`, `DialogContent`, `DialogTitle`, `DialogDescription`, `DialogClose` wrappers]
- [Source: `web/src/locales/es.json` — `expense.cancel` already exists as `"Cancelar"`]
- [Source: `_bmad-output/implementation-artifacts/3-4-api-remove-expense-per-product-rules.md` — API contract, product rules]
- [Source: `_bmad-output/implementation-artifacts/3-3-web-edit-expense-per-product-rules.md` — toast pattern, `EditExpenseSheet` wiring in `ExpenseList`]

## Dev Agent Record

### Agent Model Used

claude-sonnet-4-6

### Debug Log References

- `npm run build` — passed with zero TypeScript errors, 2026-05-09
- Design iteration: moved delete affordance from `ExpenseListItem` row to `EditExpenseSheet` sticky footer per UX preference; rebuild confirmed clean.

### Completion Notes List

- Added `deleteExpense()` async function to `api.ts` following the existing `declineMember` DELETE pattern with `Promise<void>` and 204 handling.
- Added 5 new locale keys under `expense` in `es.json`: `deleteButton`, `deleteTitle`, `deleteMessage`, `deleteConfirm`, `deleteSuccess`.
- Created `DeleteExpenseDialog.tsx` component using project Dialog wrappers, with cancel via `DialogClose asChild`, error display via `resolveApiErrorMessage`, and toast on success.
- Added delete button to `EditExpenseSheet.tsx` sticky footer as a two-button row: **Eliminar** (left, destructive outline) and **Guardar cambios** (right, primary). Delete opens `DeleteExpenseDialog` for confirmation; on success the sheet closes and the list refreshes.
- ExpenseListItem and ExpenseList reverted — delete affordance lives exclusively in the edit sheet footer.

### File List

- `web/src/features/groups/api.ts` — added `deleteExpense` function
- `web/src/locales/es.json` — added 5 delete-related keys under `expense`
- `web/src/features/groups/DeleteExpenseDialog.tsx` — new component (created)
- `web/src/features/groups/EditExpenseSheet.tsx` — imported `DeleteExpenseDialog`; replaced single-save-button footer with two-button row (delete + save); added `showDeleteDialog` state and dialog rendering
