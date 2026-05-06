# Story 2.5-web: Member pending inbox — PWA (`PendingJoinBanner`, pending list, approve/decline)

Status: done

## Story

As a group member,
I want to see pending membership requests on the group hub and approve or decline them in-app,
So that membership stays friend-gated without push notifications (FR8, FR9, FR10; UX-DR8).

## Split note

- **This file** owns `PendingJoinBanner`, `PendingListPage` (at `/groups/:groupId/pending`), API functions `getPendingMembers`, `approveMember`, `declineMember`, updated `GroupHubPage` state, and new locales.
- **Backend** (V4 migration, `creator_id` on `groups`, `GET .../members/pending`, `POST .../approve`, `DELETE` decline, updated `GroupResponse` with `creatorId`) lives in **`2-5-api-creator-pending-inbox-approve-and-decline.md`**.
- **Order:** Implement against **2.5-api** `done` (stable contract required).
- **Depends on:** `GroupHubPage` from 2.1-web (extends it), `InviteShareActions` from 2.3-web (co-exists on hub), auth context from Epic 1, `apiFetch` from `lib/http.ts`.

## Acceptance Criteria

1. **Given** an authenticated approved group member whose group has at least one pending member,
   **When** the member opens the group hub (`/groups/:groupId`),
   **Then** `PendingJoinBanner` is visible, shows the count in amber styling with both text and an icon ("X solicitudes pendientes"), and is tappable to navigate to `/groups/:groupId/pending`.

2. **And** `PendingJoinBanner` is **not** shown when the pending count is 0 (it is shown to all approved members when count > 0).

3. **Given** the member taps `PendingJoinBanner`,
   **When** `PendingListPage` loads at `/groups/:groupId/pending`,
   **Then** a heading "Solicitudes pendientes" is rendered, each pending member is listed with their display name and request date, and each row has **"Aprobar"** and **"Rechazar"** buttons.

4. **When** the member taps **"Aprobar"** for a pending request,
   **Then** the button shows a loading state (disabled); on `200` response the row is removed from the list and a toast "Miembro aprobado." is shown.

5. **When** the member taps **"Rechazar"** for a pending request,
   **Then** the button shows a loading state (disabled); on `204` response the row is removed from the list and a toast "Solicitud rechazada." is shown.

6. **And** after all rows are processed, `PendingListPage` renders "No hay solicitudes pendientes."

7. **And** if the approve or decline API call fails (network error or non-2xx), an inline Spanish error message is shown under the row; the row remains in the list.

8. **And** when the member returns to the group hub after approving/declining, `PendingJoinBanner` reflects the updated count (or is hidden if count is 0). (A simple page re-mount reload is acceptable — no real-time push.)

9. **And** the pending count for the banner is fetched from `GET /api/v1/groups/{groupId}/members/pending` after the group loads. The fetch is triggered for all authenticated users who successfully load the group hub (i.e., all approved members).

10. **And** a **manual verification checklist** is added to the README `web` section:
    (a) Create group as User A, have User B request membership → open hub as User A → see "1 solicitud pendiente" amber banner;
    (b) Tap banner → navigate to `/groups/:groupId/pending` → see User B's display name and request date;
    (c) Tap "Aprobar" → toast "Miembro aprobado." → row removed → back on hub: banner hidden (count 0);
    (d) Have second User C pending → tap "Rechazar" → toast "Solicitud rechazada." → row removed;
    (e) Open hub as User B (now an approved member, no pending requests remain) → banner not shown (count is 0);
    (f) Have User D request membership → open hub as User B (approved non-creator member) → banner shows "1 solicitud pendiente" (all members see it).

## Tasks / Subtasks

- [x] **Web: API functions** (AC: #1, #4, #5)
  - In `web/src/features/groups/api.ts`:
    ```typescript
    export interface PendingMember {
      id: string;
      displayName: string;
      requestedAt: string;
    }

    export function getPendingMembers(
      groupId: string
    ): Promise<{ members: PendingMember[] }> {
      return apiFetch<{ members: PendingMember[] }>(
        `/api/v1/groups/${groupId}/members/pending`
      );
    }

    export function approveMember(
      groupId: string,
      memberId: string
    ): Promise<{ status: string }> {
      return apiFetch<{ status: string }>(
        `/api/v1/groups/${groupId}/members/${memberId}/approve`,
        { method: 'POST' }
      );
    }

    export function declineMember(
      groupId: string,
      memberId: string
    ): Promise<void> {
      return apiFetch<void>(
        `/api/v1/groups/${groupId}/members/${memberId}`,
        { method: 'DELETE' }
      );
    }
    ```
  - `apiFetch` from `web/src/lib/http.ts` handles Bearer and maps non-2xx to `ApiError`. No new fetch wrapper.

- [x] **Web: update `GroupData` type and `getGroup` usage** (AC: #2, #9)
  - The `GET /api/v1/groups/{groupId}` response now includes `creatorId`. Update the TypeScript interface (wherever `GroupData` or the group response shape is defined — likely inline in `GroupHubPage` or in `api.ts`):
    ```typescript
    interface GroupData {
      id: string;
      name: string;
      createdAt: string;
      creatorId: string; // new field from 2.5-api
    }
    ```
  - This is a non-breaking addition; the field is simply unused by non-creator flows.

- [x] **Web: update `GroupHubPage`** (AC: #1, #2, #8, #9)
  - `web/src/features/groups/GroupHubPage.tsx`
  - Add to the existing state type: `pendingCount: number | null` (null = not yet fetched)
  - After group loads successfully, call `getPendingMembers(groupId)` for all approved members (any user who successfully loads the group hub is an approved member):
    - On success: set `pendingCount = data.members.length`
    - On error: set `pendingCount = 0` (silently suppress — don't break the hub)
  - Render `<PendingJoinBanner>` in the hub layout (above the expense area, below the group name) only when `pendingCount !== null && pendingCount > 0`.
  - `PendingJoinBanner` is a separate component (see below); pass `count` and `groupId` props.
  - When `GroupHubPage` re-mounts (user navigates back from `PendingListPage`), the pending fetch runs again → banner updates.

- [x] **Web: `PendingJoinBanner` component** (AC: #1, #2, #9)
  - `web/src/features/groups/PendingJoinBanner.tsx`
  - Props: `{ count: number; groupId: string }` — rendered for any approved member when count > 0
  - Uses `useNavigate()` from react-router-dom.
  - Renders: amber-styled tappable banner (button or link) with an icon + text `t('groups.pendingBanner', { count })`.
  - `aria-label` or visible label including the count for screen readers.
  - `onClick`: `navigate('/groups/' + groupId + '/pending')`
  - Visual treatment: amber background/border (matches UX warning pattern — text + icon, never color alone). Use Tailwind `amber` tokens from the design system.
  - Example markup:
    ```tsx
    <button
      onClick={() => navigate(`/groups/${groupId}/pending`)}
      className="w-full flex items-center gap-2 rounded-md bg-amber-50 border border-amber-300 px-4 py-3 text-amber-800"
      aria-label={t('groups.pendingBannerAria', { count })}
    >
      <span aria-hidden="true">⏳</span>
      <span>{t('groups.pendingBanner', { count })}</span>
      <span className="ml-auto text-sm">{t('groups.seePending')}</span>
    </button>
    ```
  - Use an SVG icon from the project's icon system if one exists; fall back to emoji only if no icon system is in place.

- [x] **Web: `PendingListPage` component** (AC: #3–#8)
  - `web/src/features/groups/PendingListPage.tsx`
  - Route: `/groups/:groupId/pending` — inside auth guard
  - State:
    ```typescript
    type PageState = 'loading' | 'loaded' | 'error';
    type RowAction = { memberId: string; action: 'approve' | 'decline' };

    interface PendingListState {
      pageState: PageState;
      members: PendingMember[];
      rowError: Record<string, string>;  // memberId → error message
      pendingAction: RowAction | null;   // which row is in-flight
    }
    ```
  - On mount: call `getPendingMembers(groupId)`:
    - On success: `{ pageState: 'loaded', members: data.members }`
    - On error: `{ pageState: 'error' }` — show inline Spanish error with a "Reintentar" link
  - **Approve flow** (per row):
    1. Set `pendingAction = { memberId, action: 'approve' }` (disables both buttons for that row)
    2. Call `approveMember(groupId, memberId)`
    3. On success (`{ status: "approved" }`): remove the row from `members`; show toast `t('pending.approveSuccess')`; clear `pendingAction`
    4. On error: set `rowError[memberId] = t('pending.actionError')`; clear `pendingAction`
  - **Decline flow** (per row):
    1. Set `pendingAction = { memberId, action: 'decline' }` (disables both buttons for that row)
    2. Call `declineMember(groupId, memberId)`
    3. On success (`204`): remove the row from `members`; show toast `t('pending.declineSuccess')`; clear `pendingAction`
    4. On error: set `rowError[memberId] = t('pending.actionError')`; clear `pendingAction`
  - **Render by state:**
    - `loading`: skeleton (2–3 rows)
    - `error`: inline error + "Reintentar" button that re-fetches
    - `loaded` with members: list of pending member rows (see row spec below)
    - `loaded` with no members: `<p>{t('pending.empty')}</p>`
  - **Pending member row:**
    ```tsx
    <li key={member.id} className="flex items-center justify-between gap-4 py-3 border-b">
      <div>
        <p className="font-medium">{member.displayName}</p>
        <p className="text-sm text-neutral-500">
          {t('pending.requestedAt', { date: formatDate(member.requestedAt) })}
        </p>
        {rowError[member.id] && (
          <p className="text-sm text-red-600" role="alert">{rowError[member.id]}</p>
        )}
      </div>
      <div className="flex gap-2">
        <Button
          variant="primary"
          disabled={pendingAction?.memberId === member.id}
          onClick={() => handleApprove(member.id)}
        >
          {pendingAction?.memberId === member.id && pendingAction.action === 'approve'
            ? '…' : t('pending.approve')}
        </Button>
        <Button
          variant="secondary"
          disabled={pendingAction?.memberId === member.id}
          onClick={() => handleDecline(member.id)}
        >
          {pendingAction?.memberId === member.id && pendingAction.action === 'decline'
            ? '…' : t('pending.decline')}
        </Button>
      </div>
    </li>
    ```
  - Header: `<h1>{t('pending.title')}</h1>` + back link `<a onClick={() => navigate(-1)}>{t('pending.back')}</a>`
  - No QR, no share — this page is a member-only inbox (all approved members can access it).

- [x] **Web: Toast for approve/decline** (AC: #4, #5)
  - Use the `Toast` component from `components/ui/` (established in 2.3-web).
  - Show on successful approve and successful decline.
  - Do **not** show a toast for load errors — use inline error instead.

- [x] **Web: router update** (AC: #3)
  - `web/src/app/routes.tsx`:
    - Add `/groups/:groupId/pending` → `PendingListPage` (inside auth guard, same guard as `/groups/:groupId`)

- [x] **Web: locales** (AC: #1–#8)
  - Add to `web/src/locales/`:
    ```
    groups.pendingBanner: "{count} solicitudes pendientes"
    groups.pendingBannerSingular: "1 solicitud pendiente"
    groups.pendingBannerAria: "{count} solicitudes de unión pendientes. Toca para ver."
    groups.seePending: "Ver →"
    pending.title: "Solicitudes pendientes"
    pending.back: "Volver al grupo"
    pending.approve: "Aprobar"
    pending.decline: "Rechazar"
    pending.empty: "No hay solicitudes pendientes."
    pending.requestedAt: "Solicitó unirse el {date}"
    pending.approveSuccess: "Miembro aprobado."
    pending.declineSuccess: "Solicitud rechazada."
    pending.actionError: "No se pudo completar la acción. Intenta de nuevo."
    pending.loadError: "No se pudieron cargar las solicitudes."
    pending.retry: "Reintentar"
    ```
  - Use `{count}` interpolation consistent with the existing `t()` helper pattern (manual template replacement — no i18next).
  - For singular/plural, either use two keys (`pendingBanner` vs `pendingBannerSingular`) or handle inline: `count === 1 ? t('groups.pendingBannerSingular') : t('groups.pendingBanner', { count })`.

- [x] **Web: `formatDate` utility** (AC: #3)
  - If a `formatDate` or date display utility already exists in `web/src/lib/`, use it.
  - If not, add a minimal helper in `web/src/lib/date.ts`:
    ```typescript
    export function formatDate(iso: string): string {
      return new Date(iso).toLocaleDateString('es', {
        day: 'numeric', month: 'short', year: 'numeric'
      });
    }
    ```
  - Do **not** add a third-party date library for this.

- [x] **README** (AC: #10)
  - Add manual verification subsection under the web section (items a–e from AC #10).

## Dev Notes

### `GroupHubPage` pending fetch — sequential, not parallel

The pending count fetch happens after `getGroup` resolves (all members fetch it). Load order:
```
mount('/groups/:groupId')
  → getGroup(groupId)                      // existing
    → 200: { group }
    → getPendingMembers(groupId)           // new — all approved members
      → 200: { members }
      → set pendingCount = members.length
    → render hub (banner visible if pendingCount > 0)
```

This means all members pay two network round trips on hub load. This is acceptable for v1 (no TanStack Query, no caching layer). The pending fetch is non-blocking for the hub render — show a loading indicator only within the banner slot, not the whole page.

Pattern suggestion: render the banner slot as a skeleton while the pending fetch is in flight; collapse it to nothing once resolved and count is 0.

### `PendingListPage` — row action concurrency

Only one action can be in flight at a time **per row**. Two rows can have simultaneous in-flight actions (approve row 1 and decline row 2 at the same time). Track `pendingAction` as a single object with `{ memberId, action }` — this disables buttons **only for the row matching `pendingAction.memberId`**.

If you want to allow only one action across all rows (simpler state), use a `Set<string>` of in-flight memberIds instead.

### `apiFetch` with empty response body (204)

`declineMember` expects `204 No Content`. If `apiFetch` in `http.ts` always tries to parse JSON, it may fail on empty body. Check the existing implementation:
- If `apiFetch<void>` or `apiFetch<undefined>` returns without parsing when response is 204, it's already handled.
- If not, add a guard: `if (res.status === 204) return undefined as T;` before `res.json()`.

This is a known edge case for DELETE → 204 (same pattern will recur in expense DELETE in Epic 3).

### `creatorId` field — informational only, not an auth gate

`creatorId` is still returned by `GET /api/v1/groups/{groupId}` and is present in the `GroupData` type. It can be used for display purposes (e.g., showing who created the group) but **is no longer the gate** for showing `PendingJoinBanner` or triggering the pending fetch — all approved members see those. Do not add any `authUser.userId === group.creatorId` check before calling `getPendingMembers`.

`authUser.userId` comes from the existing auth context (established in Epic 1 auth flows).

### `PendingListPage` — no member re-check in the UI

The `PendingListPage` does not need to check if the current user is an approved member before rendering — the API enforces this (non-members get `403`). If a non-member navigates directly to `/groups/:groupId/pending`, the `getPendingMembers` call returns `403 ApiError`, which the `error` state handles by showing a generic error. No additional guard needed in the UI.

### Amber styling — Tailwind tokens

Per UX spec: "amber treatment for pending — always text + icon, never color alone." Use `bg-amber-50 border-amber-300 text-amber-800` from Tailwind's amber scale. These are standard Tailwind tokens and should exist in the project. Verify they are in the Tailwind config's `content` array so they are not purged.

### `Toast` component

The `Toast` component from `components/ui/` (2.3-web) accepts a message and auto-dismisses. Use the same call pattern as `InviteShareActions`. If the Toast component has a specific API (e.g., `showToast(message)` from a context or hook), use that — do **not** create a second toast mechanism.

### Architecture compliance

- Feature folder: `web/src/features/groups/` — `PendingJoinBanner`, `PendingListPage`
- `getPendingMembers`, `approveMember`, `declineMember` go in the existing `web/src/features/groups/api.ts`
- `formatDate` goes in `web/src/lib/` — not in a feature folder (shared utility)
- No new npm dependencies needed
- `apiFetch` from `web/src/lib/http.ts` — do **not** write a new fetch wrapper
- No `react-query` or `swr` — plain `useState` per architecture
- `Button` from `web/src/components/ui/` — do **not** import raw Radix primitives in feature code

### Previous story intelligence

- **`GroupHubPage.tsx`** (2.1-web): renders group name, `InviteShareActions` (2.3-web), expense FAB stub. `PendingJoinBanner` slots in between the group name and the expense section.
- **`apiFetch` and `ApiError`** (`http.ts`, 1.3-web): handles Bearer + `ApiError { code, message }`. Use `error.code` to detect unexpected 403 (should not happen if the user is an approved member).
- **`Toast`** (`components/ui/`, 2.3-web): already used for clipboard copy. Use for approve/decline success messages.
- **Auth context** (Epic 1): provides `authUser.userId`. Used by `GroupHubPage` for the creator check.
- **Locales pattern** (2.1-web+): manual object + `t()` helper; add pending keys to the existing object. Do **not** introduce i18next.
- **`Button`** (`components/ui/`, 1.6-web): already exists. Use `variant="primary"` (Aprobar) and `variant="secondary"` (Rechazar).

### UX references

- **UX-DR8**: `PendingJoinBanner` on group hub: visible pending count for all approved members, tappable to pending list; paired Spanish labels ("pendiente", "esperando aprobación") and "what happens next" copy.
- **Warning color pattern** (UX spec): amber styling for pending — text + icon, never color alone.
- **Success toast** (UX spec): short-duration toast for "approved" — exactly one per action.
- **Single primary per view**: On `PendingListPage`, there is no single primary action — approve and decline are symmetric secondary actions on each row. This is acceptable for a list view.
- **Sheet vs page**: The UX spec mentions "bottom sheets / dialogs for focused tasks (approve)" as an option. For v1, a dedicated page is simpler and avoids modal state complexity. A sheet can be added in a future story if polish warrants it.

### References

- [Source: `_bmad-output/planning-artifacts/epics.md` — Epic 2 Story 2.5]
- [Source: `_bmad-output/planning-artifacts/prd.md` — FR8, FR9, FR10]
- [Source: `_bmad-output/planning-artifacts/ux-design-specification.md` — UX-DR8, PendingJoinBanner, amber warning pattern, toast success pattern, button hierarchy]
- [Source: `_bmad-output/planning-artifacts/architecture.md` — Web feature folders, lib/ helpers, minimal client fetch pattern]
- [Source: `_bmad-output/implementation-artifacts/2-5-api-creator-pending-inbox-approve-and-decline.md` — API contract: GET/POST approve/DELETE endpoints, creatorId in GroupResponse]
- [Source: `_bmad-output/implementation-artifacts/2-1-web-create-a-named-group.md` — GroupHubPage, api.ts patterns, locales pattern, auth context usage]
- [Source: `_bmad-output/implementation-artifacts/2-3-web-invitation-artifact-shareable-invite-url.md` — Toast component usage, InviteShareActions co-existence on hub]

## Dev Agent Record

### Agent Model Used

OpenCode (kimi-k2.6)

### Debug Log References

- Fixed compilation error in `MemberControllerTest.java` (variable `count` redeclared on line 203) before starting web implementation.
- TypeScript build passes (`npm run build`).

### Completion Notes List

- Updated `web/src/lib/http.ts` to handle `204 No Content` responses (returns `undefined` without parsing JSON).
- Updated `web/src/features/groups/api.ts` with `PendingMember` interface, `getPendingMembers`, `approveMember`, `declineMember` functions, and added optional `creatorId` to `GroupResponse`.
- Created `web/src/lib/date.ts` with minimal `formatDate` helper using `toLocaleDateString('es')`.
- Created `web/src/features/groups/PendingJoinBanner.tsx` — amber-styled tappable banner with `Clock` icon from lucide-react, singular/plural labels, and `aria-label` for accessibility.
- Created `web/src/features/groups/PendingListPage.tsx` — full pending inbox with loading skeleton, error state with retry, approve/decline per-row actions, inline error handling, toast on success, and empty state.
- Updated `web/src/features/groups/GroupHubPage.tsx` to fetch pending count after group load and conditionally render `PendingJoinBanner`.
- Updated `web/src/app/routes.tsx` with `/groups/:id/pending` route inside auth guard.
- Updated `web/src/locales/es.json` with all pending-related keys (`groups.pendingBanner*`, `pending.*`).
- Added manual verification checklist for Story 2.5 to `README.md`.

### File List

- `web/src/lib/http.ts` — modified (204 No Content guard)
- `web/src/features/groups/api.ts` — modified (added PendingMember, getPendingMembers, approveMember, declineMember, creatorId? on GroupResponse)
- `web/src/lib/date.ts` — new (formatDate utility)
- `web/src/features/groups/PendingJoinBanner.tsx` — new (amber pending banner component)
- `web/src/features/groups/PendingListPage.tsx` — new (pending members inbox page)
- `web/src/features/groups/GroupHubPage.tsx` — modified (pending count fetch + banner render)
- `web/src/app/routes.tsx` — modified (added /groups/:id/pending route)
- `web/src/locales/es.json` — modified (added pending keys)
- `README.md` — modified (added Story 2.5 manual verification section)

## Change Log

- 2026-05-06 — Implemented story 2-5-web: PendingJoinBanner, PendingListPage, approve/decline flows, API integration, locales, and README verification checklist. All acceptance criteria satisfied.

## Story context generation

Split from Epic 2 Story 2.5 — PWA slice only; `review`.
