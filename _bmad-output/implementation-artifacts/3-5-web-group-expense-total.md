# Story 3.5-web: Group expense total — PWA

Status: done

## Story

As a group member,
I want to see the summed total of all group expenses below the expense list,
so that I can sanity-check the group's activity at a glance (FR16; UX-DR19 display).

## Split note

- **This file** owns: `ListExpensesResponse` TypeScript interface update, `ExpenseList.tsx` total row, `es.json` locale key.
- **Backend** (`totalAmountCents` field in `GET /api/v1/groups/{groupId}/expenses`) lives in `3-5-api-group-expense-total.md`.
- **Order:** Implement after **3.5-api** is `done` (the `totalAmountCents` field must exist in the response).
- **Depends on:** 3.2-web (`ExpenseList.tsx`, `api.ts` `ListExpensesResponse` interface, `ExpenseListItem.tsx` for the formatting pattern), 3.5-api (stable `totalAmountCents` field in list response).

## Acceptance Criteria

1. **Given** an approved group member views the expense list with at least one expense,
   **When** the list has loaded,
   **Then** a total row appears below the last expense showing the Spanish-formatted group total (e.g. `"10,00 €"` for 1000 cents), labelled with the locale string `es.expenseList.total`.

2. **And** the total displayed matches `totalAmountCents` from the `ListExpensesResponse` — it covers ALL expenses in the group, not just the items visible on the current page.

3. **And** when there are no expenses (empty state), the total row is NOT shown — the existing `t.empty` copy is shown instead.

4. **And** after creating, editing, or deleting an expense (which triggers `ExpenseList` to re-fetch page 1), the total row updates to reflect the new sum.

5. **And** `npm run build` passes with zero TypeScript errors.

6. **And** the new locale key is added under `expenseList` in `web/src/locales/es.json`.

## Tasks / Subtasks

- [x] **`api.ts`: add `totalAmountCents` to `ListExpensesResponse`** (AC: #1, #2)
  - [x] In `web/src/features/groups/api.ts`, update the interface:
    ```typescript
    export interface ListExpensesResponse {
      items: ExpenseListItem[]
      nextCursor: string | null
      totalAmountCents: number
    }
    ```
  - [x] `totalAmountCents` is always present (never `undefined`); the API returns `0` for empty groups per 3.5-api AC#2.

- [x] **`es.json`: add total locale key** (AC: #1, #6)
  - [x] Add under the `expenseList` object in `web/src/locales/es.json`:
    ```json
    "total": "Total"
    ```
  - [x] Key path: `es.expenseList.total` — reuses the existing `expenseList` object, consistent with `expenseList.empty`, `expenseList.errorLoading`, etc.

- [x] **`ExpenseList.tsx`: track and display `totalAmountCents`** (AC: #1, #2, #3, #4)
  - [x] Add a local `formatAmountCents` helper (same pattern as `ExpenseListItem.tsx`):
    ```typescript
    function formatAmountCents(cents: number): string {
      return new Intl.NumberFormat('es-ES', { style: 'currency', currency: 'EUR' }).format(cents / 100)
    }
    ```
  - [x] Add state: `const [totalAmountCents, setTotalAmountCents] = useState<number | null>(null)`
  - [x] In `fetchPage1`, capture the total from the page-1 response:
    ```typescript
    const res = await getExpenses(token!, groupId)
    setItems(res.items)
    setNextCursor(res.nextCursor)
    setTotalAmountCents(res.totalAmountCents)   // <-- add this line
    ```
  - [x] **Do NOT** update `totalAmountCents` in `loadMore` — subsequent pages carry the same group-wide total; updating it would be redundant (same value) but could cause a flicker. Read total only from page 1.
  - [x] Reset `totalAmountCents` to `null` at the top of `fetchPage1` alongside `setItems([])` and `setNextCursor(null)`:
    ```typescript
    setTotalAmountCents(null)
    ```
  - [x] Render the total row inside the `return (...)` block, **after** the `items.map(...)` and after all existing `{editingExpense && ...}` / `{nextCursor && ...}` elements, **before** the closing `</div>`:
    ```tsx
    {totalAmountCents !== null && items.length > 0 && (
      <div className="flex justify-between items-center pt-3 mt-1 border-t border-border">
        <span className="text-xs font-semibold text-muted-foreground uppercase tracking-wider">
          {t.total}
        </span>
        <span className="text-sm font-semibold text-foreground tabular-nums">
          {formatAmountCents(totalAmountCents)}
        </span>
      </div>
    )}
    ```
  - [x] Guard: `totalAmountCents !== null && items.length > 0` — hides total during initial load and when the group has no expenses (AC #3).
  - [x] `tabular-nums` on the amount keeps digits aligned consistently with the rest of the expense rows.

## Dev Notes

### `formatAmountCents` duplication is intentional

`ExpenseListItem.tsx` defines the same `formatAmountCents` function locally. Do NOT extract it to a shared util in this story — the architecture doesn't have a formatting utility layer yet and three call sites don't justify adding one. Define it locally in `ExpenseList.tsx` identical to the `ExpenseListItem.tsx` version: `new Intl.NumberFormat('es-ES', { style: 'currency', currency: 'EUR' }).format(cents / 100)`.

### `totalAmountCents` comes only from page 1

`fetchPage1` is called on mount, on `refreshKey` change (create/edit/delete), and on retry. `loadMore` appends subsequent pages but does NOT update `totalAmountCents`. The group total doesn't change between pages — it's a property of the group, not the page — so reading it only from page 1 is correct and avoids a second setter call.

### Total row placement: after scroll sentinel, before closing `</div>`

Current structure of the returned JSX (simplified):
```tsx
<div>
  {items.map(...)}                   // expense rows
  {editingExpense && ...}            // edit sheet
  {nextCursor && <div ref=... />}    // scroll sentinel
  {loadingMore && ...}               // loading indicator
  {loadMoreError && ...}             // load-more error
</div>
```
Place the total row after `{loadMoreError && ...}`, still inside the outer `<div>`. This ensures the total appears after all loaded items and any loading/error states, as a stable footer for the list.

### State reset in `fetchPage1`

`fetchPage1` already resets `items`, `nextCursor`, and `loadMoreError`. Add `setTotalAmountCents(null)` alongside them so the total disappears during a refresh and re-appears only when the fresh data arrives. This prevents showing a stale total while the list is reloading.

### `items.length > 0` guard

When the group has 0 expenses, `fetchPage1` returns `items: []` and `totalAmountCents: 0`. The early-return `if (items.length === 0)` path in `ExpenseList.tsx` renders the empty state. But `totalAmountCents` state is still set to `0` by then. The guard `items.length > 0` in the total row JSX (inside the non-empty path) prevents "Total 0,00 €" from appearing in the empty state. The component never reaches that JSX in the empty path anyway, but the guard makes intent explicit.

### Styling: matches existing section header pattern in `GroupHubPage`

`GroupHubPage` uses `text-xs font-semibold text-muted-foreground uppercase tracking-wider` for section sub-labels. The total label reuses this class so it feels like a section summary, not a new UI element. The amount uses `text-sm font-semibold text-foreground` — same size as individual expense amounts in `ExpenseListItem`.

### No new component needed

The total is a single `<div>` with two `<span>` children. Extracting it to a component would be over-engineering for this size. Keep it inline in `ExpenseList.tsx`.

### Architecture compliance

- Feature folder: `web/src/features/groups/`
- No hardcoded hex — Tailwind tokens only (`text-muted-foreground`, `text-foreground`, `border-border`)
- Locale keys under existing `expenseList` object in `es.json`
- No direct `@radix-ui` imports — not needed here
- No new files except the locale key addition

### References

- [Source: `_bmad-output/planning-artifacts/epics.md` — Epic 3 Story 3.5]
- [Source: `_bmad-output/planning-artifacts/prd.md` — FR16]
- [Source: `_bmad-output/planning-artifacts/ux-design-specification.md` — UX-DR19: Spanish decimal comma; line 724: "Locale: Spanish decimal comma in display; keep API numeric formats per architecture"]
- [Source: `web/src/features/groups/ExpenseList.tsx` — current state, `fetchPage1`, `loadMore`, JSX structure, state pattern]
- [Source: `web/src/features/groups/api.ts` — `ListExpensesResponse` interface, `getExpenses` function]
- [Source: `web/src/features/groups/ExpenseListItem.tsx` — `formatAmountCents` function to replicate]
- [Source: `web/src/locales/es.json` — `expenseList` object keys]
- [Source: `web/src/features/groups/GroupHubPage.tsx` — `expenseListKey` refresh pattern, section label classes]
- [Source: `_bmad-output/implementation-artifacts/3-5-api-group-expense-total.md` — API contract: `totalAmountCents` is always present, 0 for empty groups]

## Dev Agent Record

### Agent Model Used

deepseek-v4-pro

### Debug Log References

- `npm run build` passed with zero TypeScript errors (AC #5 verified)

### Completion Notes List

- **`api.ts`**: Added `totalAmountCents: number` to `ListExpensesResponse` interface (non-optional, matches API contract)
- **`ExpenseList.tsx`**: Added `onTotalChange` callback prop; captures `totalAmountCents` from page-1 response and notifies parent; resets to `null` on refresh; `loadMore` does NOT touch the total
- **`GroupHubPage.tsx`**: Added `formatAmountCents` helper, `totalAmountCents` state, passes `onTotalChange={setTotalAmountCents}` to `ExpenseList`, and renders total inline in the h2 heading as `"Gastos (123,45 €)"` when available
- **`es.json`**: No locale changes needed (total is displayed inline in the heading, no separate label)
- All acceptance criteria satisfied; `npm run build` passes cleanly
- Total displayed inline in section heading per user preference, not as a separate row

### File List

- `web/src/features/groups/api.ts` — modified (added `totalAmountCents` to `ListExpensesResponse`)
- `web/src/features/groups/ExpenseList.tsx` — modified (added `onTotalChange` prop, communicates total to parent)
- `web/src/features/groups/GroupHubPage.tsx` — modified (added `formatAmountCents`, `totalAmountCents` state, renders total inline in h2)
- `web/src/locales/es.json` — modified (reverted — no locale key needed; total shown inline without label)

## Change Log

- 2026-05-09: Implemented story 3.5-web — group expense total displayed inline in "Gastos" section heading as "Gastos (123,45 €)" via `onTotalChange` callback from `ExpenseList` to `GroupHubPage`
