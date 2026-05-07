# Story 2.6-web: Group member roster — PWA (`MemberRosterPage`)

Status: done

## Story

As a group member,
I want to see who else is in the group,
So that I trust the social boundary of the ledger (FR11; UX-DR15).

## Split note

- **This file** owns `MemberRosterPage` (at `/groups/:groupId/members`), the group hub entry point ("Ver miembros"), `getGroupMembers` API function, new locales, and the route registration.
- **Backend** (`GET /api/v1/groups/{groupId}/members`, `creator_id` schema, `MemberRosterResponse` DTO) lives in `**2-6-api-group-member-roster.md`**.
- **Order:** Implement against **2.6-api** `done` (stable contract required).
- **Depends on:** `GroupHubPage` from 2.1-web (adds entry point), auth context from Epic 1, `apiFetch` from `lib/http.ts`.

## Acceptance Criteria

1. **Given** an authenticated approved group member viewing the group hub (`/groups/:groupId`),
  **When** the hub loads,
   **Then** a **"Ver miembros"** link or button is visible in the hub, showing the current approved member count (e.g., "Ver miembros (2)").
2. **Given** the member taps **"Ver miembros"**,
  **When** `MemberRosterPage` loads at `/groups/:groupId/members`,
   **Then** a heading **"Miembros del grupo"** is rendered and each approved member is listed with their `displayName`.
3. **And** members are displayed in the order returned by the API (creator first by `joinedAt ASC`).
4. **And** pending members are **not** shown (API filters them; no client-side filter needed).
5. **And** a loading skeleton (2–3 rows) is shown while the API call is in-flight.
6. **And** if the API call fails (network error or non-2xx), an inline Spanish error message is shown with a "Reintentar" button that re-fetches.
7. **And** a back navigation link ("Volver al grupo") navigates back to `/groups/:groupId`.
8. **And** `MemberRosterPage` does not need per-member actions — this is a read-only view.
9. **And** a **manual verification checklist** is added to the README `web` section:
  (a) Create group as User A, have User B join and get approved;
   (b) Open hub as User A → see "Ver miembros (2)";
   (c) Tap "Ver miembros" → navigate to `/groups/:groupId/members` → see User A and User B listed by `displayName`;
   (d) No pending members appear in the list even if User C has a pending request;
   (e) Open the roster as User B (approved member) → same list visible.

## Tasks / Subtasks

- [x] **Web: API function** (AC: #2, #5, #6)
  - In `web/src/features/groups/api.ts`:
    ```typescript
    export interface RosterMember {
      id: string;
      displayName: string;
      joinedAt: string;
    }

    export function getGroupMembers(
      groupId: string
    ): Promise<{ members: RosterMember[] }> {
      return apiFetch<{ members: RosterMember[] }>(
        `/api/v1/groups/${groupId}/members`
      );
    }
    ```
  - `apiFetch` from `web/src/lib/http.ts` handles Bearer and maps non-2xx to `ApiError`. No new fetch wrapper.
- [x] **Web: update `GroupHubPage`** (AC: #1)
  - `web/src/features/groups/GroupHubPage.tsx`
  - After the group loads successfully, also call `getGroupMembers(groupId)` to get the member count for the entry point label:
    - On success: set `memberCount = data.members.length`
    - On error: set `memberCount = null` (suppress — don't break the hub; hide the count label)
  - Add a **"Ver miembros"** link or button in the hub layout (below the group name, alongside or near the pending banner slot):
    ```tsx
    <button
      onClick={() => navigate(`/groups/${groupId}/members`)}
      className="w-full flex items-center gap-2 rounded-md border border-neutral-200 px-4 py-3 text-neutral-700"
    >
      <span>{t('groups.viewMembers', { count: memberCount ?? '...' })}</span>
      <span className="ml-auto text-sm text-neutral-400">→</span>
    </button>
    ```
  - The member count fetch can run in parallel with the pending count fetch (both after `getGroup` resolves).
- [x] **Web: `MemberRosterPage` component** (AC: #2–#8)
  - `web/src/features/groups/MemberRosterPage.tsx`
  - Route: `/groups/:groupId/members` — inside auth guard.
  - State:
    ```typescript
    type PageState = 'loading' | 'loaded' | 'error';

    interface RosterPageState {
      pageState: PageState;
      members: RosterMember[];
    }
    ```
  - On mount: call `getGroupMembers(groupId)`:
    - On success: `{ pageState: 'loaded', members: data.members }`
    - On error: `{ pageState: 'error' }` — show inline Spanish error with a "Reintentar" button that re-fetches
  - **Render by state:**
    - `loading`: skeleton (2–3 placeholder rows)
    - `error`: inline error + "Reintentar" button
    - `loaded` with members: list of member rows (see row spec below)
    - `loaded` with no members: `<p>{t('roster.empty')}</p>` (edge case; should not occur in normal flows)
  - **Member row:**
    ```tsx
    <li key={member.id} className="flex items-center justify-between py-3 border-b">
      <div>
        <p className="font-medium">{member.displayName}</p>
      </div>
    </li>
    ```
  - Header:
    ```tsx
    <h1 className="text-lg font-semibold">{t('roster.title')}</h1>
    <button onClick={() => navigate(`/groups/${groupId}`)} className="text-sm text-neutral-500">
      {t('roster.back')}
    </button>
    ```
  - No approve/decline buttons — this is a **read-only** view. No empty state actions.
- [x] **Web: router update** (AC: #2)
  - `web/src/app/routes.tsx`:
    - Add `/groups/:groupId/members` → `MemberRosterPage` (inside auth guard, same guard as `/groups/:groupId`).
- [x] **Web: locales** (AC: #1–#8)
  - Add to `web/src/locales/`:
    ```
    groups.viewMembers: "Ver miembros ({count})"
    roster.title: "Miembros del grupo"
    roster.back: "Volver al grupo"
    roster.empty: "No hay miembros."
    roster.loadError: "No se pudieron cargar los miembros."
    roster.retry: "Reintentar"
    ```
  - Use `{count}` interpolation consistent with the existing `t()` helper pattern (manual template replacement — no i18next).
  - When `memberCount` is `null` (pending fetch), render `t('groups.viewMembers', { count: '...' })` as a fallback until resolved.
- [x] **README** (AC: #9)
  - Add manual verification subsection under the web section (items a–e from AC #9).

## Dev Notes

### `GroupHubPage` member count fetch — parallel with pending fetch

Both the pending count (from 2.5-web) and the member count (this story) run after `getGroup` resolves. Fire them in parallel:

```typescript
// After getGroup resolves:
const [pendingResult, rosterResult] = await Promise.allSettled([
  getPendingMembers(groupId),
  getGroupMembers(groupId),
]);

if (pendingResult.status === 'fulfilled') {
  setPendingCount(pendingResult.value.members.length);
} else {
  setPendingCount(0);
}

if (rosterResult.status === 'fulfilled') {
  setMemberCount(rosterResult.value.members.length);
} else {
  setMemberCount(null);
}
```

Using `Promise.allSettled` prevents one failure from blocking the other. Both are non-blocking for the main hub content.

### No client-side filtering for pending members

The API returns only `status = 'approved'` rows. The client does not need to filter. Do not add any `member.status === 'approved'` check.

### No per-member actions in this story

`MemberRosterPage` is display-only. Member removal, if ever added, is a separate concern. Do not add action buttons on roster rows.

### `apiFetch` and Bearer

`getGroupMembers` uses `apiFetch` from `web/src/lib/http.ts` — same as `getPendingMembers`. No new fetch wrapper, no `credentials: 'include'` (not a `/refresh` call).

### Architecture compliance

- Feature folder: `web/src/features/groups/` — `MemberRosterPage.tsx`
- `getGroupMembers` goes in the existing `web/src/features/groups/api.ts`
- No new npm dependencies needed
- `apiFetch` from `web/src/lib/http.ts` — do **not** write a new fetch wrapper
- No `react-query` or `swr` — plain `useState` + `useEffect` per architecture
- `Button` from `web/src/components/ui/` if used; raw Radix primitives should not appear in feature code

### Previous story intelligence

- `**GroupHubPage.tsx`** (2.1-web, extended in 2.5-web): already fetches pending count in parallel after `getGroup`. Add member count fetch to the same parallel block. `PendingJoinBanner` already slots in the hub layout; add the "Ver miembros" entry point alongside it.
- `**apiFetch` and `ApiError**` (`http.ts`, 1.3-web): handles Bearer + `ApiError { code, message }`. Use `error.code` if needed for 403 handling (should not occur for approved members).
- **Locales pattern** (2.1-web+): manual object + `t()` helper; add roster keys to the existing object. Do **not** introduce i18next.
- `**formatDate`** (`lib/date.ts`, 2.5-web): can be used for `joinedAt` display if a future polish pass adds it. Not required for v1.
- `**Button**` (`components/ui/`, 1.6-web): already exists. Use for "Reintentar" button in error state.

### UX references

- **FR11**: "A group member can see who else belongs to a group they are in." — read-only roster, no actions.
- **UX-DR15**: Visible focus rings; labels visible (not placeholder-only); icon+text for pending/error/success (not color-alone).
- **UX-DR16**: Mobile-first 320–430px; the roster list is a simple vertical stack — no horizontal scrolling.
- **UX-DR13**: No destructive actions on this page (display only).
- **UX-DR19**: Spanish-only visible strings from `locales/`.

### References

- [Source: `_bmad-output/planning-artifacts/epics.md` — Epic 2 Story 2.6]
- [Source: `_bmad-output/planning-artifacts/prd.md` — FR11]
- [Source: `_bmad-output/planning-artifacts/ux-design-specification.md` — UX-DR13, UX-DR15, UX-DR16, UX-DR19]
- [Source: `_bmad-output/planning-artifacts/architecture.md` — Web feature folders, lib/ helpers, minimal client fetch pattern]
- [Source: `_bmad-output/implementation-artifacts/2-6-api-group-member-roster.md` — API contract: GET /members, MemberRosterResponse shape]
- [Source: `_bmad-output/implementation-artifacts/2-1-web-create-a-named-group.md` — GroupHubPage structure, api.ts patterns, locales pattern]
- [Source: `_bmad-output/implementation-artifacts/2-5-web-creator-pending-inbox-approve-and-decline.md` — pending count parallel fetch pattern, PendingJoinBanner co-existence on hub]

## Dev Agent Record

### Agent Model Used

kimi-k2.6 (OpenCode)

### Debug Log References

- Lint: pre-existing errors in Dialog.tsx, Sheet.tsx, Toast.tsx, JoinPage.tsx, PendingListPage.tsx are unrelated to this story's changes. MemberRosterPage.tsx was restructured to avoid `react-hooks/set-state-in-effect` lint error by inlining fetch logic in useEffect and using a fetchKey state for retry.
- Build: `npm run build` passes successfully (tsc + vite build).

### Completion Notes List

- ✅ Added `RosterMember` interface and `getGroupMembers(token, groupId)` to `web/src/features/groups/api.ts`
- ✅ Updated `GroupHubPage.tsx` to fetch member count in parallel with pending count using `Promise.allSettled`; added "Ver miembros" entry point button with `Users` icon and count display
- ✅ Created `MemberRosterPage.tsx` with loading skeleton, error state with retry, and read-only member list; handles 403/404 by navigating back to group hub
- ✅ Added `/groups/:id/members` route in `routes.tsx` behind auth guard
- ✅ Added roster locale keys to `es.json` (`viewMembers`, `roster.title`, `roster.back`, `roster.empty`, `roster.loadError`, `roster.retry`)
- ✅ Added manual verification checklist (items a–f) to README.md under Web section

### File List

- `web/src/features/groups/api.ts`
- `web/src/features/groups/GroupHubPage.tsx`
- `web/src/features/groups/MemberRosterPage.tsx` (new)
- `web/src/app/routes.tsx`
- `web/src/locales/es.json`
- `README.md`
- `_bmad-output/implementation-artifacts/sprint-status.yaml`

## Change Log

- **2026-05-07** — Story marked as done. Additional polish: moved "Ver miembros" button to footer action bar, added avatar circles with pastel backgrounds and first initials, relative join dates ("Se unió hoy/hace X días"), and refactored member list into individual rounded cards per row matching GroupListItem pattern.

## Story context generation

Split from Epic 2 Story 2.6 — PWA slice only; `ready-for-dev`.