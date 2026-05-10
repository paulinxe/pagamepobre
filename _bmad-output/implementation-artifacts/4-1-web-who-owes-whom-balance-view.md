# Story 4.1-web: Who-owes-whom balance view — PWA

Status: done

## Story

As a group member,
I want to open a dedicated balances screen that shows both net balances and concrete payment instructions (who pays whom how much),
so that I trust who should pay whom without doing any math myself (FR17; UX-DR11).

## Split note

- **This file** owns: `getGroupBalances` API function, `BalancesPage.tsx` (net balances + payment instructions), route `/groups/:id/balances`, updated `GroupHubPage.tsx` placeholder, and `es.json` locale additions.
- **Backend** (`GET /api/v1/groups/{groupId}/balances`) lives in `4-1-api-who-owes-whom-balance-view.md`.
- **Order:** Implement after **4-1-api** is `done` — the `getGroupBalances` API call depends on the stable response shape.
- **Depends on:** 4-1-api (stable `GET /api/v1/groups/{groupId}/balances` endpoint), 1-6-web (Tailwind tokens, Button component, project shell), 2-1-web (`GroupHubPage.tsx` structure with `whoOwesSection` placeholder).

## Acceptance Criteria

1. **Given** an approved group member navigates to `/groups/:id/balances`,
   **When** the API returns balance entries,
   **Then** a `BalancesPage` renders each entry as a row with `displayName` on the left and `netBalanceCents` formatted as a Spanish euro amount on the right, with `tabular-nums` digit alignment (UX-DR11).

2. **And** positive `netBalanceCents` (money owed to this person) renders in teal/green text; negative renders in destructive/amber text; zero renders in muted text — no color-only distinction (an explicit sign prefix `+` / `−` accompanies each non-zero amount).

3. **And** below the net balance list, a "Cómo saldar" section shows one row per required payment in the form "**{fromName}** → {amount} → **{toName}**", computed client-side by the greedy debt-simplification algorithm — showing the minimum transfers needed to settle the group.

4. **And** if the group is already balanced (no payment instructions produced — all `netBalanceCents === 0` or the entry list is empty), the "Cómo saldar" section is still shown but displays the Spanish string `es.balances.alreadySettled` instead of a payment list.

5. **And** while loading, 3 skeleton rows are shown instead of layout-breaking blank space.

6. **And** if the API call fails, a Spanish error message and a **Reintentar** button appear.

7. **And** if the group has no expenses (empty `entries` array), the page shows the Spanish empty-state string from `es.balances.empty` and no other sections.

8. **And** a back button in the sticky header returns the user to `/groups/:id` (the group hub).

9. **And** a **Balances** button is added to the sticky bottom action bar in `GroupHubPage.tsx` (after the "Ver miembros" button), navigating to `/groups/:id/balances`; the "Quién debe a quién" section and its "Próximamente" placeholder are removed from the main content area.

10. **And** `npm run build` passes with zero TypeScript errors.

11. **And** all new visible strings come from `web/src/locales/es.json` — no hardcoded Spanish in components.

## Tasks / Subtasks

- [x] **`api.ts`: add `getGroupBalances` and interfaces** (AC: #1, #2, #3)
  - [x] In `web/src/features/groups/api.ts`, add:
    ```typescript
    export interface BalanceEntry {
      userId: string
      displayName: string
      netBalanceCents: number
    }

    export interface GroupBalancesResponse {
      entries: BalanceEntry[]
    }

    export async function getGroupBalances(
      token: string,
      groupId: string,
    ): Promise<GroupBalancesResponse> {
      return request<GroupBalancesResponse>(
        `/api/v1/groups/${groupId}/balances`,
        { method: 'GET', token },
      )
    }
    ```
  - [x] `netBalanceCents` is `number` (never `undefined`); the API returns `0` for balanced users.
  - [x] No new npm dependencies — uses existing `request` helper from `../../lib/http`.

- [x] **`es.json`: add `balances` section** (AC: #3, #4, #7, #8, #9, #11)
  - [x] Add a top-level `"balances"` key to `web/src/locales/es.json`:
    ```json
    "balances": {
      "title": "Quién debe a quién",
      "back": "Volver al grupo",
      "empty": "Aún no hay balances. Añade gastos para ver quién debe a quién.",
      "loadError": "No se pudieron cargar los balances.",
      "retry": "Reintentar",
      "balancesButton": "Balances",
      "netBalancesSection": "Saldos",
      "howToSettleSection": "Cómo saldar",
      "alreadySettled": "El grupo está al día. No hay pagos pendientes.",
      "payTo": "a"
    }
    ```
  - [x] `balancesButton` is the label for the bottom-bar navigation button in `GroupHubPage`.
  - [x] `alreadySettled` is shown inside the "Cómo saldar" section when `instructions.length === 0` and there are entries loaded.
  - [x] `payTo` is the preposition "a" used in the payment row: "Bruno paga 20,00 € a Ana".

- [x] **`BalancesPage.tsx`: new page component** (AC: #1, #2, #3, #4, #5, #6, #7, #8, #10)
  - [x] Create `web/src/features/groups/BalancesPage.tsx`.
  - [x] Page structure mirrors `MemberRosterPage.tsx`: sticky header + scrollable `<main>` + no bottom bar.
  - [x] Use a `'loading' | 'loaded' | 'error'` discriminated state type (same pattern as `MemberRosterPage`).

  - [x] **Local helper: `formatAmountCents`** (AC: #1)
    ```typescript
    function formatAmountCents(cents: number): string {
      return new Intl.NumberFormat('es-ES', { style: 'currency', currency: 'EUR' }).format(cents / 100)
    }
    ```
    Do NOT extract to a shared util in this story — see Dev Notes.

  - [x] **Local helper: `amountClass` and `amountLabel`** (AC: #2)
    ```typescript
    function amountClass(cents: number): string {
      if (cents > 0) return 'text-teal-600'
      if (cents < 0) return 'text-destructive'
      return 'text-muted-foreground'
    }

    function amountLabel(cents: number): string {
      const formatted = formatAmountCents(Math.abs(cents))
      if (cents > 0) return `+${formatted}`
      if (cents < 0) return `−${formatted}`   // U+2212 minus sign, not hyphen
      return formatted
    }
    ```
    Pass `Math.abs(cents)` to `formatAmountCents` so `Intl` never emits its own sign.

  - [x] **Local type and helper: `computePaymentInstructions`** (AC: #3, #4)
    ```typescript
    interface PaymentInstruction {
      fromDisplayName: string
      toDisplayName: string
      amountCents: number
    }

    function computePaymentInstructions(entries: BalanceEntry[]): PaymentInstruction[] {
      // Creditors: netBalanceCents > 0 (are owed money)
      const creditors = entries
        .filter(e => e.netBalanceCents > 0)
        .map(e => ({ displayName: e.displayName, balance: e.netBalanceCents }))
        .sort((a, b) => b.balance - a.balance)

      // Debtors: netBalanceCents < 0 (owe money); store as positive for math
      const debtors = entries
        .filter(e => e.netBalanceCents < 0)
        .map(e => ({ displayName: e.displayName, balance: -e.netBalanceCents }))
        .sort((a, b) => b.balance - a.balance)

      const instructions: PaymentInstruction[] = []
      let ci = 0
      let di = 0

      while (ci < creditors.length && di < debtors.length) {
        const payment = Math.min(creditors[ci].balance, debtors[di].balance)
        instructions.push({
          fromDisplayName: debtors[di].displayName,
          toDisplayName: creditors[ci].displayName,
          amountCents: payment,
        })
        creditors[ci].balance -= payment
        debtors[di].balance -= payment
        if (creditors[ci].balance === 0) ci++
        if (debtors[di].balance === 0) di++
      }

      return instructions
    }
    ```
    This is a greedy O(n²) algorithm that pairs the biggest debtor with the biggest creditor at each step. For groups of < 10 people (NFR-SC1) it is instant and produces at most n−1 transactions.

  - [x] **Loading skeleton (AC: #5):**
    ```tsx
    {pageState === 'loading' && (
      <ul className="flex flex-col gap-2">
        {[1, 2, 3].map((i) => (
          <li key={i} className="flex items-center justify-between px-4 py-3 bg-card rounded-2xl border border-border">
            <div className="h-4 w-28 bg-muted rounded animate-pulse" />
            <div className="h-4 w-16 bg-muted rounded animate-pulse" />
          </li>
        ))}
      </ul>
    )}
    ```

  - [x] **Error state (AC: #6):** `<p role="alert" className="text-sm text-destructive">` + `<Button variant="outline" onClick={handleRetry}>` — same pattern as `MemberRosterPage`.

  - [x] **Empty state (AC: #7):** `<p className="text-sm text-muted-foreground text-center py-8">{t.empty}</p>` — shown when `pageState === 'loaded' && entries.length === 0`. When entries is empty, skip both sections below.

  - [x] **Loaded content: two sections** (AC: #1, #2, #3, #4):
    ```tsx
    {pageState === 'loaded' && entries.length > 0 && (
      <>
        {/* Section 1: Net balances */}
        <section aria-label={t.netBalancesSection} className="mb-6">
          <h2 className="text-xs font-semibold text-muted-foreground uppercase tracking-wider mb-3">
            {t.netBalancesSection}
          </h2>
          <ul className="flex flex-col gap-2">
            {entries.map((entry) => (
              <li
                key={entry.userId}
                className="flex items-center justify-between px-4 py-3 bg-card rounded-2xl border border-border"
              >
                <span className="text-sm font-medium text-foreground truncate mr-4">
                  {entry.displayName}
                </span>
                <span className={`text-sm font-semibold tabular-nums shrink-0 ${amountClass(entry.netBalanceCents)}`}>
                  {amountLabel(entry.netBalanceCents)}
                </span>
              </li>
            ))}
          </ul>
        </section>

        {/* Section 2: Payment instructions — always shown when entries are loaded */}
        <section aria-label={t.howToSettleSection}>
          <h2 className="text-xs font-semibold text-muted-foreground uppercase tracking-wider mb-3">
            {t.howToSettleSection}
          </h2>
          {instructions.length === 0 ? (
            <p className="text-sm text-muted-foreground">{t.alreadySettled}</p>
          ) : (
            <ul className="flex flex-col gap-2">
              {instructions.map((inst, idx) => (
                <li
                  key={idx}
                  className="flex items-center gap-2 px-4 py-3 bg-card rounded-2xl border border-border text-sm"
                >
                  <span className="font-medium text-foreground">{inst.fromDisplayName}</span>
                  <span className="text-muted-foreground">{t.payTo}</span>
                  <span className="font-semibold tabular-nums text-teal-600 shrink-0">
                    {formatAmountCents(inst.amountCents)}
                  </span>
                  <span className="text-muted-foreground">{t.payTo}</span>
                  <span className="font-medium text-foreground">{inst.toDisplayName}</span>
                </li>
              ))}
            </ul>
          )}
        </section>
      </>
    )}
    ```
    Note: `instructions` is derived by calling `computePaymentInstructions(entries)` once when the data loads; store it in state alongside `entries`.

  - [x] **State shape:**
    ```typescript
    const [pageState, setPageState] = useState<'loading' | 'loaded' | 'error'>('loading')
    const [entries, setEntries] = useState<BalanceEntry[]>([])
    const [instructions, setInstructions] = useState<PaymentInstruction[]>([])
    const [fetchKey, setFetchKey] = useState(0)
    ```
    On successful fetch:
    ```typescript
    setEntries(data.entries)
    setInstructions(computePaymentInstructions(data.entries))
    setPageState('loaded')
    ```

  - [x] **Sticky header (AC: #8):**
    ```tsx
    <header className="sticky top-0 w-full max-w-md bg-white border-b border-border z-10 pt-safe">
      <div className="h-16 flex items-center px-4 gap-2">
        <button
          onClick={() => navigate(`/groups/${groupId}`)}
          aria-label={t.back}
          className="p-1 -ml-1 text-foreground"
        >
          <ChevronLeft className="w-5 h-5" />
        </button>
        <h1 className="flex-1 text-center text-base text-lg font-semibold text-foreground pr-6">
          {t.title}
        </h1>
      </div>
    </header>
    ```
    Use `ChevronLeft` from `lucide-react` (already a project dependency). No "Compartir resumen" button — that is story 4-2.

- [x] **`routes.tsx`: add `/groups/:id/balances` route** (AC: #1)
  - [x] In `web/src/app/routes.tsx`, import `BalancesPage` and add:
    ```tsx
    import { BalancesPage } from '../features/groups/BalancesPage'
    ```
    ```tsx
    {/* Groups — balances view (Story 4.1) */}
    <Route
      path="/groups/:id/balances"
      element={
        isAuthenticated ? <BalancesPage /> : <Navigate to="/" replace />
      }
    />
    ```
    Place after `/groups/:id/members` and before the `*` fallback.

- [x] **`GroupHubPage.tsx`: add Balances button to bottom action bar and remove `whoOwesSection`** (AC: #9)
  - [x] **Remove** the entire `whoOwesSection` block from the main content (currently lines ~146–151):
    ```tsx
    // DELETE this entire block:
    <section aria-label={t.whoOwesSection} className="py-4 border-b border-border">
      <h2 className="text-xs font-semibold text-muted-foreground uppercase tracking-wider mb-3">
        {t.whoOwesSection}
      </h2>
      <p className="text-sm text-muted-foreground">{t.comingSoon}</p>
    </section>
    ```
  - [x] **Add** a "Balances" button to the sticky bottom action bar, after the existing "Ver miembros" `<Button>` and before the closing `</div>`:
    ```tsx
    <Button
      variant="outline"
      size="lg"
      className="w-full gap-2 justify-start px-4"
      onClick={() => navigate(`/groups/${id}/balances`)}
    >
      <Scale className="w-4 h-4 shrink-0" />
      {es.balances.balancesButton}
    </Button>
    ```
  - [x] Import `Scale` from `lucide-react` — add it to the existing import line:
    ```tsx
    import { ChevronLeft, Share2, Users, Scale } from 'lucide-react'
    ```
  - [ ] `es` and `navigate` are already in scope — no other new imports needed.
  - [x] Do **NOT** remove `t.comingSoon` from the locale — the "Compartir gastos" toast still uses it.
  - [x] Do **NOT** remove `t.whoOwesSection` from the locale — removing unused locale keys is out of scope for this story.

## Dev Notes

### `BalancesPage.tsx` follows `MemberRosterPage.tsx` structure

`MemberRosterPage.tsx` is the direct template: same sticky header layout, same `'loading' | 'loaded' | 'error'` discriminated state, same error+retry pattern with `fetchKey`, same `useParams`/`useNavigate`. Copy its skeleton before adding the balance-specific content.

### Algorithm: greedy debt simplification

The `computePaymentInstructions` function is a standard greedy algorithm: pair the biggest debtor with the biggest creditor, transfer `min(|debtor|, creditor)`, decrement both, advance whichever reaches zero. It runs in O(n²) on the number of non-zero members. For the target group size of ~10 people (NFR-SC1) this is instant.

The algorithm produces **at most n−1 transactions** for n members and typically fewer. It is not guaranteed to produce the global minimum across all possible pairings in every case (that is NP-hard), but for small groups the greedy result equals the minimum in practice.

**Important:** this runs entirely client-side from the net balance data the API already returns. No API change is needed.

### `computePaymentInstructions` mutates local copies, not the original entries

The function `.map(e => ({ ... }))` creates fresh objects before sorting and decrementing `.balance`. The original `BalanceEntry[]` array is never mutated.

### The `instructions` array uses array index as `key`

Payment instructions have no natural stable identifier. Using the array `idx` as `key` is acceptable here because:
- The list is derived from a pure function of `entries` and never reordered after render.
- React's reconciliation only needs to warn about missing keys, not guarantee DOM stability across rerenders.

If you find a lint warning about this, you may construct a synthetic key like `${inst.fromDisplayName}-${inst.toDisplayName}`.

### `payTo` locale key usage

The sentence structure is:  
`{fromName}` `[paga]` `{amount}` `a` `{toName}`  

The JSX renders `fromName`, then the amount, then `t.payTo` ("a"), then `toName`. The word "paga" (pays) is implicit in the visual arrow-like layout — the payment amount in teal between two names reads naturally as "X pays Y amount". If UX review requires the word "paga", add it as a separate locale key in this story.

### `tabular-nums` in Tailwind

Tailwind CSS v3 ships `tabular-nums` as a utility class (maps to `font-variant-numeric: tabular-nums`). Use it directly as a class name. Do not add inline styles.

### `teal-600` color token

Check `tailwind.config.ts` for the Direction 1 design token. If the theme extends Tailwind's default `teal` palette, `text-teal-600` will resolve correctly. If a custom alias is used (e.g., `text-brand-teal`), use that instead. If in doubt, `text-green-700` is a safe contrast-passing fallback.

### `formatAmountCents` duplication is intentional

`ExpenseListItem.tsx`, `GroupHubPage.tsx`, and now `BalancesPage.tsx` all define this locally. Per the 3-5-web story note: three call sites do not justify extracting a shared util. Keep it local.

### `Math.abs` before `Intl` formatting

`Intl.NumberFormat` with `style: 'currency'` in `es-ES` locale emits its own `−` for negative values. Pass `Math.abs(cents / 100)` to always get a positive formatted string, then prepend our own `+` or `−` prefix.

### `Scale` icon from lucide-react

`lucide-react` is already a project dependency (used for `ChevronLeft`, `Share2`, `Users`). `Scale` ships with it — no additional install needed.

### Do not touch the "Compartir gastos" button in `GroupHubPage`

The `<Share2>` button in the bottom bar shows `showToast(t.comingSoon)`. Story 4-2 owns it. Leave it unchanged.

### Architecture compliance

- Feature folder: `web/src/features/groups/` (no new `balances/` subfolder)
- No hardcoded hex — Tailwind tokens only
- Locale keys under new top-level `"balances"` object in `es.json`
- No `@radix-ui` imports needed
- No new npm dependencies

### References

- [Source: `_bmad-output/planning-artifacts/epics.md` — Epic 4 Story 4.1]
- [Source: `_bmad-output/planning-artifacts/prd.md` — FR17]
- [Source: `_bmad-output/planning-artifacts/ux-design-specification.md` — UX-DR11: BalancePanel tabular-nums; UX-DR13: primary action per view]
- [Source: `web/src/features/groups/MemberRosterPage.tsx` — page structure, loading/error/empty/retry patterns]
- [Source: `web/src/features/groups/GroupHubPage.tsx` — whoOwesSection placeholder (lines 146–152), `formatAmountCents` local helper (lines 17–19), `navigate`, `es` import]
- [Source: `web/src/features/groups/api.ts` — `request` helper, existing interface pattern]
- [Source: `web/src/app/routes.tsx` — route pattern for auth-gated pages]
- [Source: `web/src/locales/es.json` — existing locale structure]
- [Source: `_bmad-output/implementation-artifacts/3-5-web-group-expense-total.md` — `formatAmountCents` duplication note]
- [Source: `_bmad-output/implementation-artifacts/4-1-api-who-owes-whom-balance-view.md` — API response shape: `{ entries: [{ userId, displayName, netBalanceCents }] }`]

## Dev Agent Record

### Agent Model Used

deepseek-v4-pro

### Debug Log References

### Completion Notes List

- Implemented `getGroupBalances` API function with `BalanceEntry` and `GroupBalancesResponse` interfaces in `web/src/features/groups/api.ts`, targeting existing `request` helper from `../../lib/http`.
- Added `balances` locale section to `web/src/locales/es.json` with all 10 keys: title, back, empty, loadError, retry, balancesButton, netBalancesSection, howToSettleSection, alreadySettled, payTo.
- Created `web/src/features/groups/BalancesPage.tsx` following `MemberRosterPage.tsx` patterns: sticky header with back button (`ChevronLeft`), discriminated state (`'loading' | 'loaded' | 'error'`), `fetchKey`-based retry, loading skeleton (3 rows), error/empty/loaded states, two sections (net balances + payment instructions).
- Implemented `amountClass` and `amountLabel` helpers: positive balances use `text-accent` (project's teal design token, not Tailwind-palette `text-teal-600`), negative use `text-destructive`, zero uses `text-muted-foreground`, with explicit `+`/`−` sign prefix and `tabular-nums`.
- Implemented `computePaymentInstructions` greedy debt-simplification algorithm client-side: pairs biggest debtor with biggest creditor, produces at most n−1 transactions. Uses local copy objects to avoid mutating original entries.
- Payment instructions sentence structure renders `fromName` → amount → `a` → `toName` with `payTo` locale key.
- Added `/groups/:id/balances` route in `web/src/app/routes.tsx`, auth-gated (same pattern as other group routes).
- Added "Balances" button (with `Scale` icon from lucide-react) to `GroupHubPage.tsx` bottom action bar after "Ver miembros" button, navigating to `/groups/:id/balances`.
- Removed `whoOwesSection` placeholder (`"Quién debe a quién"` / `"Próximamente"`) from `GroupHubPage.tsx` main content.
- `npm run build` passes with zero TypeScript errors. All 137 backend endpoint tests pass (0 failures). Lint errors are pre-existing in untouched files.

### File List

- `web/src/features/groups/api.ts` — added `BalanceEntry`, `GroupBalancesResponse` interfaces and `getGroupBalances` function
- `web/src/locales/es.json` — added `"balances"` top-level key with 10 locale entries
- `web/src/features/groups/BalancesPage.tsx` — new page component (net balances + payment instructions)
- `web/src/app/routes.tsx` — added `BalancesPage` import and `/groups/:id/balances` route
- `web/src/features/groups/GroupHubPage.tsx` — removed `whoOwesSection` placeholder, added `Scale` import, added Balances bottom-bar button

## Change Log

- 2026-05-10: Implemented Balances page (Story 4.1-web) — API client, locale, page component, route, and GroupHubPage integration. Used `text-accent` design token instead of Tailwind-palette `text-teal-600` (project uses Tailwind v4 with custom colors only).
