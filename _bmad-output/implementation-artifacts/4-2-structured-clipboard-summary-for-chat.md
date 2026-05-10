# Story 4.2: Structured clipboard summary for chat

Status: done

## Story

As a group member,
I want one action to copy a paste-ready summary,
so that everyone sees the same numbers in WhatsApp/Telegram (FR18; UX-DR11; UX-DR13).

## Split note

- **No API split.** The balance data (`entries`, `instructions`) is already computed client-side in `BalancesPage.tsx` from the `GET /api/v1/groups/{groupId}/balances` endpoint owned by 4-1-api. No new backend endpoint is needed.
- **This story** owns: `buildSummaryText` helper, clipboard `handleShare` handler, sticky bottom bar with **Compartir resumen** primary button, inline error/retry state, and locale additions in `es.balances`.
- **Depends on:** 4-1-web (`BalancesPage.tsx` — loaded state with `entries` and `instructions` in scope).

## Acceptance Criteria

1. **Given** I am on the balances screen with loaded balance data (`pageState === 'loaded' && entries.length > 0`),
   **When** the page renders,
   **Then** a sticky bottom bar appears containing one full-width primary **Compartir resumen** button.

2. **Given** the balances screen is in a loading, error, or empty (`entries.length === 0`) state,
   **When** the page renders,
   **Then** the sticky bottom bar and share button are NOT shown — no partial share of missing data.

3. **Given** I tap **Compartir resumen**,
   **When** `navigator.clipboard.writeText()` succeeds,
   **Then** the structured plain-text summary is placed on the clipboard and a short Spanish confirmation toast appears (`aria-live="polite"` — already provided by `Toast.tsx`).

4. **And** the toast message is `es.balances.shareCopied` ("¡Copiado!") with default duration (2 500 ms).

5. **Given** I tap **Compartir resumen**,
   **When** `navigator.clipboard.writeText()` rejects (permissions denied or API unavailable),
   **Then** the button area shows an inline Spanish error message and a **Copiar de nuevo** tertiary button (per UX spec: "Copy / share: after Compartir, always confirm clipboard; offer 'Copiar de nuevo' on failure").

6. **And** tapping **Copiar de nuevo** retries the same clipboard write; on success the error clears and the confirmation toast fires; on continued failure the error message remains.

7. **And** the structured text format for groups with payment instructions is:
   ```
   💰 Quién debe a quién

   Saldos:
   Ana: +20,00 €
   Bruno: −20,00 €

   Cómo saldar:
   Bruno debe 20,00 € a Ana
   ```

8. **And** for a group where all balances are zero (already settled):
   ```
   💰 Quién debe a quién

   Saldos:
   Ana: 0,00 €
   Bruno: 0,00 €

   El grupo está al día. No hay pagos pendientes.
   ```

9. **And** `npm run build` passes with zero TypeScript errors.

10. **And** all new visible strings come from `web/src/locales/es.json` — no hardcoded Spanish in components.

## Tasks / Subtasks

- [x] **`es.json`: add share keys under `balances`** (AC: #3, #4, #5, #6, #10)
  - [x] Add to the existing `"balances"` object in `web/src/locales/es.json`:
    ```json
    "share": "Compartir resumen",
    "shareAriaLabel": "Copiar resumen al portapapeles",
    "shareCopied": "¡Copiado!",
    "shareError": "No se pudo copiar. Inténtalo de nuevo.",
    "shareRetry": "Copiar de nuevo"
    ```

- [x] **`BalancesPage.tsx`: add `copyState` and `buildSummaryText`** (AC: #7, #8)
  - [x] Add import: `import { Share2 } from 'lucide-react'` (already a project dependency — no new install needed)
  - [x] Add import: `import { useToast } from '../../components/ui/Toast'`
  - [x] Add `copyState` to component state:
    ```typescript
    const [copyState, setCopyState] = useState<'idle' | 'copying' | 'error'>('idle')
    ```
  - [x] Add `showToast` inside the component:
    ```typescript
    const showToast = useToast()
    ```
  - [x] Add `buildSummaryText` **inside** `BalancesPage` (needs `entries` and `instructions` from state):
    ```typescript
    function buildSummaryText(): string {
      const lines: string[] = []
      lines.push(`💰 ${t.title}`)
      lines.push('')
      lines.push(`${t.netBalancesSection}:`)
      for (const entry of entries) {
        lines.push(`${entry.displayName}: ${amountLabel(entry.netBalanceCents)}`)
      }
      lines.push('')
      lines.push(`${t.howToSettleSection}:`)
      if (instructions.length === 0) {
        lines.push(t.alreadySettled)
      } else {
        for (const inst of instructions) {
          lines.push(
            `${inst.fromDisplayName} ${t.payFrom} ${formatAmountCents(inst.amountCents)} ${t.payTo} ${inst.toDisplayName}`
          )
        }
      }
      return lines.join('\n')
    }
    ```
    This reuses the existing `amountLabel`, `formatAmountCents`, `t.netBalancesSection`, `t.howToSettleSection`, `t.alreadySettled`, `t.payFrom`, `t.payTo` — no duplication.

  - [x] Add `handleShare` async handler:
    ```typescript
    async function handleShare() {
      setCopyState('copying')
      try {
        await navigator.clipboard.writeText(buildSummaryText())
        setCopyState('idle')
        showToast(t.shareCopied)
      } catch {
        setCopyState('error')
      }
    }
    ```

  - [x] Add `handleShareRetry` (same logic as handleShare — reuse it):
    ```typescript
    const handleShareRetry = handleShare
    ```
    Or just call `handleShare()` directly from the retry button's `onClick`.

- [x] **`BalancesPage.tsx`: add sticky bottom bar** (AC: #1, #2, #3, #4, #5, #6)
  - [x] Add a sticky bottom bar **outside** `<main>`, below it, mirroring `GroupHubPage.tsx` pattern:
    ```tsx
    {pageState === 'loaded' && entries.length > 0 && (
      <div className="fixed bottom-0 inset-x-0 flex justify-center bg-white border-t border-border pb-safe">
        <div className="w-full max-w-md px-4 py-3 flex flex-col gap-2">
          {copyState === 'error' && (
            <div className="flex items-center justify-between gap-2">
              <p className="text-sm text-destructive">{t.shareError}</p>
              <button
                onClick={handleShare}
                className="text-sm font-medium text-primary underline-offset-2 hover:underline shrink-0"
              >
                {t.shareRetry}
              </button>
            </div>
          )}
          <Button
            size="lg"
            className="w-full gap-2"
            onClick={handleShare}
            disabled={copyState === 'copying'}
            aria-label={t.shareAriaLabel}
          >
            <Share2 className="w-4 h-4 shrink-0" />
            {t.share}
          </Button>
        </div>
      </div>
    )}
    ```
  - [x] Add **bottom padding** to `<main>` so sticky bar doesn't overlap scrollable content — add `pb-28` (112 px) to the `<main>` element's className when the bar is visible:
    ```tsx
    <main className={`flex-1 w-full max-w-md px-4 py-4 ${pageState === 'loaded' && entries.length > 0 ? 'pb-28' : ''}`}>
    ```

- [x] **Verify `npm run build` passes** (AC: #9)

## Dev Notes

### `BalancesPage.tsx` current state (after 4-1)

The file already has:
- `pageState`: `'loading' | 'loaded' | 'error'`
- `entries`: `BalanceEntry[]` — net balances from API
- `instructions`: `PaymentInstruction[]` — greedy-computed payment instructions
- `formatAmountCents(cents)` — local helper, `es-ES` currency format
- `amountLabel(cents)` — local helper, prefixes `+` / `−` (U+2212)
- `t = es.balances` — already imports `es.json`
- `ChevronLeft` from `lucide-react` — already imported
- No `useToast` import yet — **must add**
- No `Share2` import yet — **must add**
- No sticky bottom bar — **must add**

### `buildSummaryText` uses only already-in-scope identifiers

`amountLabel`, `formatAmountCents`, `entries`, `instructions`, `t` are all already in scope inside `BalancesPage`. The function must be defined **inside** the component (not at module level) so it closes over `entries` and `instructions` state.

### `copyState` resets on each share attempt

`handleShare` always sets `copying` first, then resolves to `idle` (success) or `error`. This means:
- A second tap while `copying === true` is blocked by `disabled`.
- After a previous error, tapping again clears the error path and retries cleanly.

### Bottom bar padding avoids content obscuring

Without bottom padding on `<main>`, the last section ("Cómo saldar") scrolls behind the fixed bar. `pb-28` (≈112 px) clears the bar height (≈80 px) with room to spare.

### Plain-text format decisions

- Emoji `💰` is intentional — reads well in WhatsApp/Telegram threads and identifies the message at a glance.
- Section headers use existing locale keys (`t.netBalancesSection` = "Saldos:", `t.howToSettleSection` = "Cómo saldar:") with `:` appended inline.
- Payment rows use `{from} {t.payFrom} {amount} {t.payTo} {to}` → "Bruno debe 20,00 € a Ana" — matches the on-screen sentence structure.
- `amountLabel` is used for net balance rows so they show the same `+`/`−` signs as on screen.
- No group name in the text — `BalancesPage` only has `groupId` (no group name in scope). Keep it simple.

### `navigator.clipboard` API availability

`navigator.clipboard` requires a secure context (HTTPS or localhost). The PWA is deployed over HTTPS and dev runs on localhost — both qualify. No polyfill needed. The `catch` branch handles all failure modes (permission denied, API unavailable).

### Toast `aria-live` is already provided

`Toast.tsx` renders `<ToastPrimitive.Description role="status" aria-live="polite">` on every toast. Story 4-2 does not need to add a separate `aria-live` region — calling `showToast(t.shareCopied)` automatically satisfies the UX requirement.

### Do NOT modify `GroupHubPage.tsx`

The "Compartir gastos" `<Share2>` button in `GroupHubPage` is out of scope. Story 4-2 owns the share action inside `BalancesPage` only.

### Architecture compliance

- Feature folder: `web/src/features/groups/` — add no new subfolder
- No hardcoded hex — Tailwind tokens only (`text-primary`, `text-destructive`)
- All new strings in `es.balances` section of `es.json`
- No new npm dependencies (`Share2` is already in `lucide-react`)
- No `@radix-ui` imports needed

### References

- [Source: `_bmad-output/planning-artifacts/epics.md` — Epic 4 Story 4.2]
- [Source: `_bmad-output/planning-artifacts/prd.md` — FR18]
- [Source: `_bmad-output/planning-artifacts/ux-design-specification.md` — UX-DR11: ShareSummaryButton; UX-DR13: Compartir resumen is primary on balances; Copy/share pattern: always confirm + offer Copiar de nuevo on failure]
- [Source: `web/src/features/groups/BalancesPage.tsx` — current state post 4-1: entries/instructions state, amountLabel, formatAmountCents, t alias, ChevronLeft import]
- [Source: `web/src/features/groups/InviteShareActions.tsx` — navigator.clipboard.writeText pattern, useToast, error/retry handling]
- [Source: `web/src/components/ui/Toast.tsx` — aria-live="polite" built in; showToast(message) signature]
- [Source: `web/src/locales/es.json` — existing balances section structure]
- [Source: `web/src/features/groups/GroupHubPage.tsx` — fixed bottom-0 sticky bar pattern with pb-safe]
- [Source: `_bmad-output/implementation-artifacts/4-1-web-who-owes-whom-balance-view.md` — split note: "No 'Compartir resumen' button — that is story 4-2"; payFrom/payTo locale keys; formatAmountCents duplication policy]

## Dev Agent Record

### Agent Model Used

deepseek-v4-pro

### Debug Log References

### Completion Notes List

✅ **es.json:** Added 5 new keys under `balances`: `share`, `shareAriaLabel`, `shareCopied`, `shareError`, `shareRetry`. All strings are in Spanish, no hardcoded text in component.

✅ **BalancesPage.tsx:** 
- Added `Share2` from lucide-react and `useToast` from Toast component imports
- Added `copyState` state (idle/copying/error) for clipboard lifecycle tracking
- Added `buildSummaryText()` function that generates the structured plain-text summary using existing `entries`, `instructions`, `amountLabel`, `formatAmountCents`, and `t` locale keys
- Added `handleShare()` async handler that sets copyState → tries clipboard.writeText → shows toast on success or error state on failure
- Added sticky bottom bar with `fixed bottom-0 inset-x-0` pattern (mirrors GroupHubPage.tsx) containing: (1) inline error message with "Copiar de nuevo" retry button when copyState === error, (2) full-width primary "Compartir resumen" button with Share2 icon that is disabled during copying
- Added dynamic `pb-28` bottom padding to `<main>` when bar is visible to prevent content overlap

✅ `npm run build` passes with zero TypeScript errors (tsc -b && vite build clean)
✅ `npm run lint` clean on changed files (BalancesPage.tsx, es.json)
✅ All 10 Acceptance Criteria satisfied

### File List

- `web/src/locales/es.json` — modified: added 5 share keys under `balances`
- `web/src/features/groups/BalancesPage.tsx` — modified: added clipboard share functionality (imports, state, helpers, sticky bar)

### Change Log

- 2026-05-10: Implemented structured clipboard summary for chat (Story 4.2). Added "Compartir resumen" sticky bottom bar with clipboard copy, toast confirmation, error state with retry, and structured plain-text summary format to BalancesPage. Added 5 locale keys to es.json.