# Story 5.3: Client behavior when a group vanishes

Status: done

## Story

As a user,
I want a clear experience if a group expired or was purged,
so that I am not stuck on broken screens (FR20).

## Context

Story 5-1 implemented group lifetime persistence: every group now carries an `ends_at` column and the `GroupPurgeJob` hard-deletes expired groups (and all their children via CASCADE) on a scheduled hourly cron. Once a group is purged, `GET /api/v1/groups/{id}` returns 404. This story makes the web client handle that 404 gracefully and proactively foreshadow expiry to users before it happens.

### What 5-1 added to the API

- `GroupResponse` now includes `endsAt` (ISO-8601 string) alongside `createdAt`
- Web `GroupResponse` interface in `api.ts` does **not** include `endsAt` yet — that's this story's task

### Current 404 behavior (before this story)

| Page | On 404/403 | Problem |
|------|-----------|---------|
| `GroupHubPage` | `navigate('/', { replace: true, state: { error: t.notFound } })` | Works but shows only a small red banner on home; no dedicated explanatory screen |
| `BalancesPage` | `navigate('/groups/${groupId}', { replace: true })` → GroupHubPage 404 → home | Two redirects, final experience is still just a red banner |
| `MemberRosterPage` | Same as BalancesPage | Same two-redirect chain |
| `PendingListPage` | No 404 handling — falls to generic error with `Reintentar` button | **Infinite retry loop** |

## Acceptance Criteria

1. **Given** I navigate to any group page (`/groups/:id`, `/groups/:id/balances`, `/groups/:id/members`, `/groups/:id/pending`) for a group that has been purged,
   **When** the API returns 404 (or 403),
   **Then** a full-screen Spanish explanatory screen is shown with a single "Volver al inicio" button; pressing it navigates to `/` with `replace: true`; pressing it does not create an infinite loop.

2. **Given** `PendingListPage` encounters a 404 or 403 on `getPendingMembers()`,
   **When** the error is received,
   **Then** the page navigates to `/groups/${groupId}` (replace) — which shows the vanished screen — instead of rendering a generic retry button.

3. **Given** I open the home group list,
   **When** groups are loaded and `endsAt` is present,
   **Then** each list item shows "Expira el {date}" as a subtitle below the group name; items expiring within 7 days show the date in `text-amber-600`; others in `text-muted-foreground`.

4. **Given** I am on the group hub page and the group has an `endsAt`,
   **When** the group loads successfully,
   **Then** the header shows a small "Expira el {date}" line below the group name; same amber-vs-muted color rule applies.

5. **Given** the group hub page receives a 404 or 403,
   **When** the API call fails,
   **Then** the page renders the `GroupVanishedScreen` component inline (no `navigate()` call); `GroupVanishedScreen` fills the full screen, shows the expiry message, and provides a "Volver al inicio" button that calls `navigate('/', { replace: true })`.

## Tasks / Subtasks

### Task 1 — Update `GroupResponse` interface (AC: #3, #4)

File: `web/src/features/groups/api.ts`

Add `endsAt` to the interface (optional for compatibility with any in-flight cached data):

```typescript
export interface GroupResponse {
  id: string
  name: string
  createdAt: string
  endsAt?: string       // ISO-8601; absent only for very old cached responses
  creatorId?: string
}
```

No other changes to this file.

---

### Task 2 — Add locale strings (AC: #1, #3, #4)

File: `web/src/locales/es.json`

Inside `"groups"."hub"`, add after `"errorLoading"`:

```json
"endsAt": "Expira el {date}",
"vanishedTitle": "Grupo no disponible",
"vanishedMessage": "Este grupo expiró y fue eliminado. Todos los gastos y balances ya no están disponibles.",
"backToHome": "Volver al inicio"
```

The `hub` block becomes:
```json
"hub": {
  "back": "Inicio",
  "membersSection": "Miembros",
  "inviteSection": "Invitar amigos",
  "expensesSection": "Gastos",
  "whoOwesSection": "Quién debe a quién",
  "shareExpenses": "Compartir gastos",
  "addExpense": "Añadir gasto",
  "verQr": "Ver QR",
  "comingSoon": "Próximamente",
  "notFound": "Este grupo no existe o no tienes acceso.",
  "errorLoading": "No se pudo cargar el grupo.",
  "endsAt": "Expira el {date}",
  "vanishedTitle": "Grupo no disponible",
  "vanishedMessage": "Este grupo expiró y fue eliminado. Todos los gastos y balances ya no están disponibles.",
  "backToHome": "Volver al inicio"
}
```

---

### Task 3 — Create `GroupVanishedScreen` component (AC: #1, #5)

New file: `web/src/features/groups/GroupVanishedScreen.tsx`

Full-screen component. No back arrow (pressing back from this screen goes to wherever the user came from in the history stack, which is fine since `replace: true` is used on all navigations that land here). One CTA: "Volver al inicio".

```tsx
import { useNavigate } from 'react-router-dom'
import { Button } from '../../components/ui/Button'
import es from '../../locales/es.json'

const t = es.groups.hub

export function GroupVanishedScreen() {
  const navigate = useNavigate()
  return (
    <div className="min-h-screen bg-background flex flex-col items-center justify-center px-4">
      <div className="w-full max-w-md text-center space-y-4">
        <h1 className="text-lg font-semibold text-foreground">{t.vanishedTitle}</h1>
        <p className="text-sm text-muted-foreground">{t.vanishedMessage}</p>
        <Button
          size="lg"
          className="w-full mt-4"
          onClick={() => navigate('/', { replace: true })}
        >
          {t.backToHome}
        </Button>
      </div>
    </div>
  )
}
```

---

### Task 4 — Update `GroupHubPage` (AC: #1, #4, #5)

File: `web/src/features/groups/GroupHubPage.tsx`

**4a. Add import:**
```tsx
import { GroupVanishedScreen } from './GroupVanishedScreen'
```

**4b. Add `notFound` state variable** (alongside existing state declarations):
```tsx
const [notFound, setNotFound] = useState(false)
```

**4c. Change the 404/403 branch in the fetch effect** — replace navigate with `setNotFound(true)`:

Old:
```tsx
if (err.status === 403 || err.status === 404) {
  navigate('/', { replace: true, state: { error: t.notFound } })
  return
}
```

New:
```tsx
if (err.status === 403 || err.status === 404) {
  setNotFound(true)
  return
}
```

**4d. Add render guard** — add before the loading/error guards:
```tsx
if (notFound) {
  return <GroupVanishedScreen />
}
```

Place it right before the `if (loading)` block (line ~93), so the order is:
1. `if (notFound)` → return `<GroupVanishedScreen />`
2. `if (loading)` → return loading spinner
3. `if (error)` → return error state
4. `if (!group)` → return null
5. Normal render

**4e. Show `endsAt` in the header** — inside the `<header>` block, after the `<h1>` that shows `{group.name}`, add:

```tsx
{group.endsAt && (
  <p className={`text-xs text-center pb-1 ${isExpiringSoon(group.endsAt) ? 'text-amber-600' : 'text-muted-foreground'}`}>
    {t.endsAt.replace('{date}', formatEndsAt(group.endsAt))}
  </p>
)}
```

**4f. Add helpers** — add before the `GroupHubPage` function declaration:

```tsx
function formatEndsAt(iso: string): string {
  return new Date(iso).toLocaleDateString('es', {
    day: 'numeric',
    month: 'long',
    year: 'numeric',
  })
}

function isExpiringSoon(iso: string): boolean {
  const msLeft = new Date(iso).getTime() - Date.now()
  return msLeft > 0 && msLeft < 7 * 24 * 60 * 60 * 1000
}
```

**Complete updated header section** (for clarity — the area between `<header>` tags):
```tsx
<header className="sticky top-0 w-full max-w-md bg-white border-b border-border z-10 pt-safe">
  <div className="h-16 flex items-center px-4 gap-2">
    <button
      onClick={() => navigate('/')}
      aria-label={t.back}
      className="p-1 -ml-1 text-foreground"
    >
      <ChevronLeft className="w-5 h-5" />
    </button>
    <div className="flex-1 flex flex-col items-center pr-6">
      <h1 className="text-base text-lg font-semibold text-foreground">
        {group.name}
      </h1>
      {group.endsAt && (
        <p className={`text-xs ${isExpiringSoon(group.endsAt) ? 'text-amber-600' : 'text-muted-foreground'}`}>
          {t.endsAt.replace('{date}', formatEndsAt(group.endsAt))}
        </p>
      )}
    </div>
  </div>
</header>
```

**Note on `navigate` import:** `useNavigate` is already imported in `GroupHubPage`. No need to pass `navigate` into `GroupVanishedScreen`; the component calls `useNavigate()` internally.

---

### Task 5 — Update `GroupListItem` (AC: #3)

File: `web/src/features/groups/GroupListItem.tsx`

**5a. Add helpers** (reuse same logic pattern as GroupHubPage — do NOT import from GroupHubPage; keep file-local):

```tsx
function formatEndsAt(iso: string): string {
  return new Date(iso).toLocaleDateString('es', {
    day: 'numeric',
    month: 'long',
    year: 'numeric',
  })
}

function isExpiringsoon(iso: string): boolean {
  const msLeft = new Date(iso).getTime() - Date.now()
  return msLeft > 0 && msLeft < 7 * 24 * 60 * 60 * 1000
}
```

**5b. Add locale import:**
```tsx
import es from '../../locales/es.json'
```

**5c. Update the subtitle** — replace the `{createdAt}` span with the expiry date (when available):

Old:
```tsx
<span className="text-xs text-muted-foreground mt-0.5">{createdAt}</span>
```

New:
```tsx
{group.endsAt ? (
  <span className={`text-xs mt-0.5 ${isExpiringoon(group.endsAt) ? 'text-amber-600' : 'text-muted-foreground'}`}>
    {es.groups.hub.endsAt.replace('{date}', formatEndsAt(group.endsAt))}
  </span>
) : (
  <span className="text-xs text-muted-foreground mt-0.5">{createdAt}</span>
)}
```

Note: `createdAt` is already computed at line 11 of GroupListItem. Keep it — it's the fallback.

---

### Task 6 — Fix `PendingListPage` 404 handling (AC: #2)

File: `web/src/features/groups/PendingListPage.tsx`

In `loadPending()`, the `.catch()` callback currently sets generic error state regardless of status. Add an `ApiError` 404/403 guard:

```tsx
.catch((err: unknown) => {
  if (err instanceof ApiError && (err.status === 403 || err.status === 404)) {
    navigate(`/groups/${groupId}`, { replace: true })
    return
  }
  setState((prev) => ({
    ...prev,
    pageState: 'error',
    rowError: {},
    pendingAction: null,
  }))
})
```

Also add `ApiError` to the existing import line:

Old:
```tsx
import {
  getPendingMembers,
  approveMember,
  declineMember,
  ApiError,
  type PendingMember,
} from './api'
```

`ApiError` is already imported — no change needed there (it was already imported for the `handleApprove`/`handleDecline` error paths). But `navigate` needs to be available in `loadPending`. 

`useNavigate` is already imported and `navigate` is already called in `handleApprove` / `handleDecline` via `useToast`. Wait, `PendingListPage` doesn't use `navigate` at all currently. Check the imports:

```tsx
import { useEffect, useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
```

`useNavigate` IS already imported. But `navigate` is not destructured. Add it:

After:
```tsx
const { id: groupId } = useParams<{ id: string }>()
```

Add:
```tsx
const navigate = useNavigate()
```

---

## Dev Notes

### Why inline `GroupVanishedScreen` instead of navigate-to-home

The AC says "routes to a Spanish explanatory screen." A small red banner on the home page (the previous approach) is not a screen. Rendering `GroupVanishedScreen` inline gives the user a clear, full-screen message before they return to home. It also eliminates the double-redirect chain (Balances → GroupHub → Home was three pages popping; now it's Balances → GroupHub vanished screen → Home).

### Why BalancesPage and MemberRosterPage need no changes

Both already do `navigate('/groups/${groupId}', { replace: true })` on 404/403 (BalancesPage:90–93, MemberRosterPage:177–179). After this story, GroupHubPage renders `GroupVanishedScreen` when it encounters the same 404 — so the BalancesPage/MemberRosterPage redirect chain terminates at the vanished screen automatically. No loop, no extra changes.

### Infinite loop prevention

The `GroupVanishedScreen` component's only interactive element is the "Volver al inicio" button. There is no retry button, no auto-reload, and no navigation that would revisit the dead group route. The loop that existed in `PendingListPage` (retry button → `getPendingMembers()` → 404 → retry again) is eliminated by navigating to GroupHubPage which renders the vanished screen instead.

### `navError` in `HomePage` becomes a dead code path from GroupHub

`GroupHubPage` previously called `navigate('/', { replace: true, state: { error: t.notFound } })`. After this story it no longer does. The `navError` variable in `HomePage` will never be populated via the GroupHub flow. The `navError` code is harmless (it's a dead branch) — leave it as-is; do NOT delete it. Other future flows might pass error state to `/`.

### `endsAt` optional guard

`GroupResponse.endsAt` is `string | undefined`. Always guard with `group.endsAt && ...` before rendering. The API always returns it for groups created after 5-1 was deployed, but in-memory cached data from before may lack it.

### Helper function duplication (`formatEndsAt`, `isExpiringoon`)

The two helpers are intentionally duplicated in `GroupHubPage.tsx` and `GroupListItem.tsx`. They are tiny pure functions. Extracting them to `lib/date.ts` is premature — do it only if a third file needs them.

Wait — there is a typo in the story: `isExpiringoon` should be `isExpiringSoon` in GroupListItem. Ensure consistent naming:
- In `GroupHubPage.tsx`: name them `formatEndsAt` and `isExpiringSoon`
- In `GroupListItem.tsx`: name them `formatEndsAt` and `isExpiringSoon`

### No tests required

There are no co-located web tests in this project (no `*.test.tsx` files exist). The architecture notes "Vitest typical client-side" but none were ever created. Do not add tests for this story — align with existing project practice.

### `navigate` in `PendingListPage`

`useNavigate` is already imported in `PendingListPage.tsx` (line 2) but `navigate` is never destructured. The fix is to destructure it: `const navigate = useNavigate()`. This is the only state change needed in that component beyond the catch block.

### Expiry date format

Use `month: 'long'` for the expiry display (e.g., "Expira el 10 de junio de 2026") to be clearer than the numeric `createdAt` format. This matches the spirit of "foreshadowing, never a surprise wall" from the UX spec.

## References

- [Source: `_bmad-output/planning-artifacts/epics.md` — Epic 5, Story 5.3]
- [Source: `_bmad-output/implementation-artifacts/5-1-configured-maximum-lifetime-on-groups-api-persistence.md` — endsAt field added to GroupResponse, purge job hard-deletes groups]
- [Source: `web/src/features/groups/api.ts:4-9` — GroupResponse interface (missing endsAt)]
- [Source: `web/src/features/groups/GroupHubPage.tsx:49-58` — current 404/403 navigate-to-home logic to be replaced]
- [Source: `web/src/features/groups/GroupHubPage.tsx:93-109` — render guard ordering]
- [Source: `web/src/features/groups/BalancesPage.tsx:90-93` — already correct 404 handling (no change)]
- [Source: `web/src/features/groups/MemberRosterPage.tsx:177-179` — already correct 404 handling (no change)]
- [Source: `web/src/features/groups/PendingListPage.tsx:55-62` — missing 404 handling (fix here)]
- [Source: `web/src/features/groups/GroupListItem.tsx:1-31` — add endsAt subtitle]
- [Source: `web/src/locales/es.json:72-83` — groups.hub block to extend]
- [Source: `web/src/features/groups/PendingJoinBanner.tsx:23` — amber-50/300/800 color tokens used in project]
- [Source: `web/src/lib/date.ts` — `formatDate` function pattern for date display]
- [Source: `_bmad-output/planning-artifacts/ux-design-specification.md:295` — "expiry is always foreshadowed, never a single surprise wall"]
- [Source: `_bmad-output/planning-artifacts/ux-design-specification.md:534` — "One recovery action per error screen"]

## Dev Agent Record

### Agent Model Used

deepseek-v4-pro (opencode)

### Debug Log References

- TypeScript check: 0 errors (`npx tsc --noEmit`)
- ESLint: no new errors on modified files (pre-existing `set-state-in-effect` on PendingListPage:70 unchanged)

### Completion Notes List

- Task 1: Added `endsAt?: string` to `GroupResponse` interface in `api.ts`
- Task 2: Added `endsAt`, `vanishedTitle`, `vanishedMessage`, `backToHome` locale strings to `es.json` under `groups.hub`
- Task 3: Created `GroupVanishedScreen.tsx` — full-screen component with "Volver al inicio" button navigating to `/` with `replace: true`
- Task 4: Updated `GroupHubPage.tsx` — added `notFound` state, `GroupVanishedScreen` render guard before loading, `endsAt` display in header with amber/muted color logic, `formatEndsAt` and `isExpiringSoon` helpers
- Task 5: Updated `GroupListItem.tsx` — conditional subtitle: shows "Expira el {date}" when `endsAt` present (amber within 7 days), falls back to `createdAt`
- Task 6: Updated `PendingListPage.tsx` catch block — guards on `ApiError` 404/403 to navigate to `/groups/${groupId}` instead of generic error/retry loop; `navigate` already destructured (no new destructure needed)
- All Acceptance Criteria (1-5) satisfied
- No regression: TypeScript compilation clean, existing lint errors unchanged

### File List

- `web/src/features/groups/api.ts` (modified)
- `web/src/locales/es.json` (modified)
- `web/src/features/groups/GroupVanishedScreen.tsx` (new)
- `web/src/features/groups/GroupHubPage.tsx` (modified)
- `web/src/features/groups/GroupListItem.tsx` (modified)
- `web/src/features/groups/PendingListPage.tsx` (modified)
