# Story 3.2-web: Paginated expense list for a group — PWA (infinite scroll)

Status: done

## Story

As a group member,
I want to see the group's expense history as an infinite-scroll list in the group hub,
so that I can review past expenses on mobile without waiting for an unbounded load (FR13; UX-DR10; NFR-P2 spirit).

## Split note

- **This file** owns the `ExpenseList` component with infinite scroll, `getExpenses` API function, `GroupHubPage` integration, and locale additions.
- **Backend** (`GET /api/v1/groups/{groupId}/expenses`, cursor pagination, `ListExpensesResponse` DTO) lives in `3-2-api-paginated-expense-list-for-a-group.md`.
- **Order:** Implement against **3.2-api** `done` (stable API contract required).
- **Depends on:** 3.1-web (`GroupHubPage` current structure, `ExpenseFormSheet.onCreated` callback), 3.2-api.

## Acceptance Criteria

1. **Given** an authenticated approved group member on the group hub (`/groups/:groupId`),
   **When** the page loads,
   **Then** the "Gastos" section shows the first page of expenses (up to 20) ordered newest-first, replacing the current `{t.comingSoon}` placeholder text.

2. **And** each expense row shows:
   - Description text (or `"(sin descripción)"` if blank)
   - Amount formatted as euros with Spanish decimal formatting (e.g. `100,00 €`)
   - Payer name as `"Pagó <payerDisplayName>"` (or omitted when `payerDisplayName` is null)
   - Participant count (e.g. `"3 participantes"`)
   - Date in Spanish short format (e.g. `"8 may."`)

3. **And** while the first page is loading, 3 skeleton rows (animated `bg-muted` placeholders) are shown, consistent with loading patterns elsewhere in the codebase.

4. **Given** the user scrolls to the bottom of the expense list,
   **When** a sentinel element enters the viewport and `nextCursor` is available,
   **Then** the next page is fetched via `IntersectionObserver` and its items are appended to the list. A `"Cargando más…"` indicator is shown while the fetch is in progress.

5. **And** when all pages have been loaded (`nextCursor` is null after any page), no further fetches are triggered and no load-more indicator is shown.

6. **And** when there are no expenses for the group, the section shows: `"Aún no hay gastos."`.

7. **And** when the initial page load fails, the section shows `"No se pudieron cargar los gastos."` with a `"Reintentar"` button that retries the first page.

8. **And** when a subsequent page fetch fails, a brief error message appears below the loaded items; the already-loaded items remain visible.

9. **And** when a new expense is created via `ExpenseFormSheet`,
   **When** the `onCreated` callback fires,
   **Then** the expense list resets and reloads from page 1, so the newly created expense appears at the top.

10. **And** new locale keys are added under `expenseList` in `web/src/locales/es.json`.

11. **And** `npm run build` passes with zero TypeScript errors.

## Tasks / Subtasks

- [x] **Web: API function `getExpenses`** (AC: #1, #4)
  - [x] Add to `web/src/features/groups/api.ts`:
    ```typescript
    export interface ExpenseListItem {
      id: string;
      groupId: string;
      payerId: string;
      payerDisplayName: string | null;
      amountCents: number;
      description: string;
      participantIds: string[];
      createdAt: string;
    }

    export interface ListExpensesResponse {
      items: ExpenseListItem[];
      nextCursor: string | null;
    }

    export async function getExpenses(
      token: string,
      groupId: string,
      cursor?: string | null,
      pageSize?: number,
    ): Promise<ListExpensesResponse> {
      const params = new URLSearchParams()
      if (cursor) params.set('cursor', cursor)
      if (pageSize) params.set('pageSize', String(pageSize))
      const qs = params.toString() ? `?${params.toString()}` : ''
      return request<ListExpensesResponse>(`/api/v1/groups/${groupId}/expenses${qs}`, {
        method: 'GET',
        token,
      })
    }
    ```

- [x] **Web: `ExpenseListItem` component** (AC: #2)
  - [x] Create `web/src/features/groups/ExpenseListItem.tsx`
  - [x] Props: `{ expense: ExpenseListItem }`
  - [x] Renders a single expense row:
    ```tsx
    export function ExpenseListItem({ expense }: ExpenseListItemProps) {
      return (
        <div className="flex items-start gap-3 py-3 border-b border-border last:border-0">
          <div className="flex-1 min-w-0">
            <p className="text-sm font-medium text-foreground truncate">
              {expense.description || t.noDescription}
            </p>
            <p className="text-xs text-muted-foreground mt-0.5">
              {expense.payerDisplayName ? `Pagó ${expense.payerDisplayName}` : ''}
              {' · '}{expense.participantIds.length} participantes
              {' · '}{formatDate(expense.createdAt)}
            </p>
          </div>
          <span className="text-sm font-semibold text-foreground shrink-0">
            {formatAmountCents(expense.amountCents)}
          </span>
        </div>
      )
    }
    ```
  - [x] **Helper functions** (file-private, above the component):
    ```typescript
    function formatAmountCents(cents: number): string {
      return (cents / 100).toLocaleString('es', {
        minimumFractionDigits: 2,
        maximumFractionDigits: 2,
      }) + ' €'
    }

    function formatDate(iso: string): string {
      return new Date(iso).toLocaleDateString('es', { day: 'numeric', month: 'short' })
    }
    ```

- [x] **Web: `ExpenseList` component** (AC: #1–#9)
  - [x] Create `web/src/features/groups/ExpenseList.tsx`
  - [x] Props: `{ groupId: string; refreshKey: number }`
  - [x] Access `token` from `useAuth()` internally
  - [x] Imports `ExpenseListItem` from `./ExpenseListItem`
  - [x] State:
    - `items: ExpenseListItem[]` — accumulated items across all loaded pages
    - `nextCursor: string | null` — cursor for next page; `null` when end reached
    - `loading: boolean` — true during initial/reset fetch
    - `loadingMore: boolean` — true during subsequent page fetches
    - `error: string | null` — error from initial load
    - `loadMoreError: string | null` — error from a subsequent page fetch
  - [x] On mount and whenever `refreshKey` changes: reset all state to initial, fetch page 1 via `getExpenses(token, groupId)`
  - [x] **IntersectionObserver sentinel:**
    ```typescript
    const sentinelRef = useRef<HTMLDivElement>(null)
    useEffect(() => {
      const el = sentinelRef.current
      if (!el || !nextCursor || loadingMore) return
      const observer = new IntersectionObserver(([entry]) => {
        if (entry.isIntersecting) loadMore()
      }, { rootMargin: '100px' })
      observer.observe(el)
      return () => observer.disconnect()
    }, [nextCursor, loadingMore])
    ```
    `rootMargin: '100px'` triggers the fetch before the user hits the very bottom.
  - [x] **`loadMore` function:**
    ```typescript
    const loadMore = async () => {
      if (!nextCursor || loadingMore) return
      setLoadingMore(true)
      setLoadMoreError(null)
      try {
        const res = await getExpenses(token!, groupId, nextCursor)
        setItems(prev => [...prev, ...res.items])
        setNextCursor(res.nextCursor)
      } catch (err) {
        setLoadMoreError(resolveApiErrorMessage(err as ApiError))
      } finally {
        setLoadingMore(false)
      }
    }
    ```
  - [x] **Skeleton rows** (while `loading`):
    ```tsx
    {Array.from({ length: 3 }).map((_, i) => (
      <div key={i} className="h-14 rounded bg-muted animate-pulse mb-2" />
    ))}
    ```
  - [x] **Initial error state:**
    ```tsx
    <div className="py-4 text-center">
      <p className="text-sm text-destructive mb-2">{t.errorLoading}</p>
      <button onClick={retry} className="text-sm text-primary underline">{t.retry}</button>
    </div>
    ```
  - [x] **Empty state:**
    ```tsx
    <p className="text-sm text-muted-foreground py-2">{t.empty}</p>
    ```
  - [x] **Expense rows:** delegates to `ExpenseListItem`:
    ```tsx
    {items.map(expense => (
      <ExpenseListItem key={expense.id} expense={expense} />
    ))}
    ```
  - [x] **Sentinel + load-more indicator:**
    ```tsx
    {nextCursor && <div ref={sentinelRef} className="h-1" />}
    {loadingMore && <p className="text-xs text-muted-foreground text-center py-2">{t.loadingMore}</p>}
    {loadMoreError && <p className="text-xs text-destructive text-center py-2">{loadMoreError}</p>}
    ```

- [x] **Web: update `GroupHubPage`** (AC: #1, #9)
  - [x] Add `expenseListKey` state: `const [expenseListKey, setExpenseListKey] = useState(0)`
  - [x] Import `ExpenseList` from `./ExpenseList`
  - [x] Replace the placeholder in the expenses section (line ~136 of current file):
    ```tsx
    // Before:
    <p className="text-sm text-muted-foreground">{t.comingSoon}</p>
    // After:
    <ExpenseList groupId={id!} refreshKey={expenseListKey} />
    ```
  - [x] Update `ExpenseFormSheet.onCreated` callback:
    ```tsx
    onCreated={() => {
      setExpenseListKey(k => k + 1)
      showToast(es.expense.success)
    }}
    ```

- [x] **Web: locales** (AC: #10)
  - [x] Add to `web/src/locales/es.json` (as a top-level sibling of `groups` and `expense`):
    ```json
    "expenseList": {
      "empty": "Aún no hay gastos.",
      "errorLoading": "No se pudieron cargar los gastos.",
      "retry": "Reintentar",
      "loadingMore": "Cargando más…",
      "noDescription": "(sin descripción)"
    }
    ```

## Dev Notes

### No new npm dependencies

`IntersectionObserver` is browser-native, available in all modern mobile browsers. No `react-query`, `swr`, or virtualization libraries — plain `useState` + `useEffect` per architecture.

### IntersectionObserver — sentinel pattern

The sentinel `div` has `h-1` (1px tall). When it enters the viewport (with 100px root margin), `loadMore()` fires. Disconnect the observer each render and re-attach only when `nextCursor` is truthy and `loadingMore` is false. This prevents concurrent page fetches.

### refreshKey pattern — list reset on expense created

`GroupHubPage` holds `expenseListKey: number`. When `onCreated` fires (expense successfully created), it increments `expenseListKey`. `ExpenseList`'s `useEffect` has `refreshKey` as a dependency → resets state to `items = [], nextCursor = null, loading = true` and re-fetches page 1. The new expense appears at the top because the API sorts by `created_at DESC`.

### Amount formatting

```typescript
// 10050 cents → "100,50 €" (Spanish locale: comma as decimal separator)
(cents / 100).toLocaleString('es', { minimumFractionDigits: 2, maximumFractionDigits: 2 }) + ' €'
```

### Page scroll — no nested scroll container

`GroupHubPage`'s `<main>` element has `pb-48` and the sticky bottom bar is fixed. The expense list must scroll with the page, not inside a nested container. Do NOT wrap `ExpenseList` in a `ScrollArea` or `overflow-y-scroll` div — nested scrolling is bad UX on mobile. The `IntersectionObserver` fires when the sentinel enters the browser viewport.

### Architecture compliance

- Feature folder: `web/src/features/groups/ExpenseList.tsx` and `ExpenseListItem.tsx`
- `getExpenses` added to the existing `web/src/features/groups/api.ts`
- Locales: `expenseList` added to `web/src/locales/es.json` — no i18next
- No `react-query`, `swr`, or external scroll libraries — plain hooks
- No new npm packages
- Spanish-only visible strings from `locales/`
- `useAuth()` accessed inside `ExpenseList` directly (same pattern as `ExpenseFormSheet`)

### Previous story intelligence

- **`GroupHubPage.tsx`** (3.1-web, current): expenses section at line ~132–137 shows `{t.comingSoon}`. The `ExpenseFormSheet` `onCreated` currently calls only `showToast(es.expense.success)` — update it to also increment `expenseListKey`.
- **`useAuth()`** provides `accessToken` (used as `token!` — same nullable handling pattern as `ExpenseFormSheet`).
- **`resolveApiErrorMessage`** and **`ApiError`** from `web/src/lib/errors.ts` and `api.ts` — use for error display.
- **Row-separate pattern**: follow the same pattern as `GroupList` / `GroupListItem` — `ExpenseList` is the container (infinite scroll, state management, skeletons, error states) and `ExpenseListItem` is the presentational row component. This keeps the list logic isolated from the row markup and makes the row reusable if a future story needs it elsewhere.
- **Skeleton pattern**: previous web stories use `animate-pulse` on `bg-muted` divs; keep the same class names.
- **`es.json` locale structure**: manual object, top-level keys are feature namespaces. Add `expenseList` as a new top-level key alongside `expense` and `groups`.
- **`request<T>` in `http.ts`**: the `method: 'GET'` path does not send a body; the `token` is set as the Bearer header. This is already handled by the `request<T>` implementation from 3.1-web.

### UX references

- **UX-DR10**: "expense list with pull-to-refresh; skeleton/spinner for blocking work > ~200 ms; `QueuedExpenseRow`..." — This story covers the core infinite-scroll list with skeletons. Pull-to-refresh (platform gesture) and offline `QueuedExpenseRow` are deferred to Epic 6 / Story 6.1. The `refreshKey`-based reset covers the primary refresh case (expense just added).
- **UX-DR15**: Accessible markup — expense rows are read-only; no interactive focus needed beyond the retry button (which is a `<button>`).
- **UX-DR16**: Mobile-first; the list sits in the page scroll, not a nested scroll container.

### References

- [Source: `_bmad-output/planning-artifacts/epics.md` — Epic 3 Story 3.2]
- [Source: `_bmad-output/planning-artifacts/prd.md` — FR13, NFR-SC2, NFR-P2]
- [Source: `_bmad-output/planning-artifacts/ux-design-specification.md` — UX-DR10, UX-DR15, UX-DR16, Component Strategy]
- [Source: `_bmad-output/planning-artifacts/architecture.md` — `{ items, nextCursor }` list shape, camelCase query params, no react-query, plain useState+useEffect, no nested scroll]
- [Source: `_bmad-output/implementation-artifacts/3-2-api-paginated-expense-list-for-a-group.md` — API contract: `GET /groups/{groupId}/expenses`, `ExpenseListItem`, `ListExpensesResponse`]
- [Source: `_bmad-output/implementation-artifacts/3-1-web-add-expense-with-payer-participants-and-transactional-balance-snapshot.md` — `GroupHubPage` structure, `ExpenseFormSheet.onCreated`, `useAuth`, locale pattern]
- [Source: `web/src/features/groups/GroupHubPage.tsx` — current expenses section placeholder (line ~132–137), `ExpenseFormSheet` integration]
- [Source: `web/src/features/groups/api.ts` — `request<T>` usage pattern, existing API functions]

## Dev Agent Record

### Agent Model Used

{{agent_model_name_version}}

### Debug Log References

### Completion Notes List

- Implemented `getExpenses` API function with cursor-based pagination in `api.ts`
- Created `ExpenseListItem` presentational component with `formatAmountCents` (euros with Spanish locale) and `formatDate` (Spanish short format) helpers
- Created `ExpenseList` container component with infinite scroll via `IntersectionObserver` + sentinel pattern, skeleton loading (3 rows, `animate-pulse bg-muted`), initial error state with retry button, empty state, and load-more error display
- Updated `GroupHubPage` to integrate `ExpenseList` with `expenseListKey` refresh pattern — incrementing on expense creation resets and reloads from page 1
- Added `expenseList` locale key to `es.json` with all required Spanish strings
- Built and tested: zero TypeScript errors, all 111 backend tests pass

### File List

- `web/src/features/groups/api.ts` — added `ExpenseListItem`, `ListExpensesResponse` types and `getExpenses` function
- `web/src/features/groups/ExpenseListItem.tsx` — new presentational component for a single expense row
- `web/src/features/groups/ExpenseList.tsx` — new infinite-scroll list component with skeletons, error/empty states, IntersectionObserver pagination
- `web/src/features/groups/GroupHubPage.tsx` — imported ExpenseList, added expenseListKey state, replaced comingSoon placeholder, updated onCreated callback
- `web/src/locales/es.json` — added `expenseList` top-level key with Spanish locale strings

## Change Log

- Initial implementation of web paginated expense list (2026-05-09)
