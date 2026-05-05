# Story 2.2-web: Home group list and empty-state entry points — PWA (`EmptyHome` + `GroupList`)

Status: done

## Story

As an authenticated user,
I want to see my groups or a clear choice to create or join one,
So that I never land on a confusing blank home screen (UX-DR2, UX-DR3; supports FR5/FR7 discovery).

## Split note

- **This file** owns the **home route `/`**, `EmptyHome`, `GroupList`, `GroupListItem`, `getGroups()` API function, locales, and README web verification.
- **Backend** (`GET /api/v1/groups`, repository, service, README API notes, **functional endpoint tests**) lives in `**2-2-api-home-group-list-and-empty-state-entry-points.md`**.
- **Order:** Implement against **2.2-api** `done` (or stable contract) so response shapes match.

## Acceptance Criteria

1. **Given** an authenticated session,
   **When** the home route `/` loads after auth bootstrap,
   **Then** the PWA calls `GET /api/v1/groups` and:
   - Shows a **loading skeleton** while the request is in-flight (if > ~100ms; match the skeleton pattern from other routes)
   - On **error**: shows a Spanish retry message with a **"Intentar de nuevo"** action

2. **Given** `GET /api/v1/groups` returns `[]`,
   **When** I open home,
   **Then** `EmptyHome` renders with:
   - A `<main>` landmark
   - A clear heading (e.g. "pagamepobre" or chosen page title from locales)
   - Two **full-width stacked primary buttons**: **"Crear grupo"** (first) and **"Unirse a grupo"** (second), each **≥44px** touch target
   - **"Crear grupo"** navigates to `/groups/new`
   - **"Unirse a grupo"** navigates to `/join` (placeholder route; the QR/paste join flow is implemented in Story 2.4 — add a minimal placeholder page at `/join` if it does not exist)

3. **Given** `GET /api/v1/groups` returns at least one group,
   **When** I view home,
   **Then** `GroupList` renders:
   - Each group as a `GroupListItem` (shows group name; tapping navigates to `/groups/:id`)
   - A **secondary** "Unirse a otro grupo" (or equivalent) affordance — always visible even when the user already has groups (UX-DR3; positioned below the list, not hidden in a menu)

4. **And** a **manual verification checklist** is added to the README `web` section:
   (a) Authenticated user with no groups sees `EmptyHome` with two primary buttons;
   (b) Tapping "Crear grupo" navigates to `/groups/new`;
   (c) Authenticated user with at least one group sees `GroupList` with group names;
   (d) Tapping a `GroupListItem` navigates to `/groups/:id`;
   (e) The secondary "Unirse a otro grupo" affordance is visible when groups exist.

## Tasks / Subtasks

- [x] **Web: `getGroups` API function** (AC: #1)
  - `web/src/features/groups/api.ts`: add `getGroups(): Promise<GroupResponse[]>` using `http.ts` with Bearer
  - API response is a plain JSON array `GroupResponse[]` — no unwrapping needed
  - Map `ApiError` codes to Spanish strings via `locales/`

- [x] **Web: `EmptyHome` component** (AC: #2)
  - `web/src/features/groups/EmptyHome.tsx`
  - Three states: `loading` (skeleton), `error` (retry), `empty` (two primary CTAs)
  - Use `Button` from `web/src/components/ui/` — full-width, ≥44px, Direction 1 tokens
  - Both buttons are primary-styled and stacked vertically ("Crear grupo" on top per UX button hierarchy)
  - Accessibility: `<main>` landmark, `<h1>`, buttons with visible labels (not icon-only)

- [x] **Web: `GroupList` + `GroupListItem` components** (AC: #3)
  - `web/src/features/groups/GroupList.tsx` and `GroupListItem.tsx`
  - `GroupListItem`: shows group name, full-row tap target (≥48px height), navigates to `/groups/:id`
  - `GroupList` footer or below-list: secondary **"Unirse a otro grupo"** link/button — visible at all times when list is non-empty
  - Use Tailwind + Direction 1 tokens; no raw hex colors

- [x] **Web: home route `/`** (AC: #1, #2, #3)
  - `web/src/features/groups/HomePage.tsx` (or equivalent name; keep in `features/groups/`)
  - Fetches groups on mount using `getGroups()`; holds `{ loading, error, groups }` state
  - Renders: skeleton while loading → `EmptyHome` or `GroupList` based on result
  - Route is **inside** the auth guard / AppShell (already established in 1.6)

- [x] **Web: placeholder `/join` route** (AC: #2)
  - If `/join` does not exist yet, add a **minimal placeholder** page: `web/src/features/groups/JoinPlaceholderPage.tsx`
  - Shows a Spanish string like "Próximamente: unirse con enlace o código QR" with a back-to-home link
  - This placeholder will be replaced by the real join flow in Story 2.4

- [x] **Web: router update** (AC: #1, #2, #3)
  - `web/src/app/routes.tsx`: register `/` → `HomePage` inside the authenticated route wrapper / AppShell
  - Register `/join` → `JoinPlaceholderPage` (authenticated; will be replaced in 2.4)

- [x] **Web: locales** (AC: #2, #3)
  - Add to `web/src/locales/`:
    ```
    home.loading: "Cargando grupos…"
    home.errorRetry: "No se pudieron cargar los grupos."
    home.retryButton: "Intentar de nuevo"
    home.emptyTitle: "pagamepobre"
    home.createGroup: "Crear grupo"
    home.joinGroup: "Unirse a grupo"
    home.joinAnotherGroup: "Unirse a otro grupo"
    home.groupsTitle: "Tus grupos"
    join.placeholder: "Próximamente: unirse con enlace o código QR"
    join.back: "Volver al inicio"
    ```

- [x] **README** (AC: #4)
  - Add manual verification subsection under the web section (items a–e from AC #4)

## Dev Notes

### Dependencies

- **Requires** **2.2-api** contract (`GET /api/v1/groups` returning `GroupResponse[]`, `200 []` for empty, `401` semantics).
- `GroupResponse` type (`id: string`, `name: string`, `createdAt: string`) already exists from 2.1-web — reuse it, do **not** redefine.

### Web: state shape for `HomePage`

```typescript
const [state, setState] = useState<{
  loading: boolean;
  error: string | null;
  groups: GroupResponse[];
}>({ loading: true, error: null, groups: [] });
```

On mount → call `getGroups()` → on success set `{ loading: false, groups: result }` → on error set `{ loading: false, error: t('home.errorRetry') }`.

Retry: a retry button resets to `{ loading: true, error: null, groups: [] }` and re-invokes `getGroups()`.

### Web: `EmptyHome` states

```
// loading
<main>
  <Skeleton className="h-12 w-full mb-4" />
  <Skeleton className="h-12 w-full" />
</main>

// error
<main>
  <p aria-live="polite">{error}</p>
  <Button onClick={retry}>{t('home.retryButton')}</Button>
</main>

// empty
<main>
  <h1>{t('home.emptyTitle')}</h1>
  <Button onClick={() => navigate('/groups/new')} className="w-full">
    {t('home.createGroup')}
  </Button>
  <Button onClick={() => navigate('/join')} className="w-full" variant="primary">
    {t('home.joinGroup')}
  </Button>
</main>
```

Both `EmptyHome` buttons are primary-styled per UX button hierarchy (stacked, equal-weight primaries for "no clear winner" empty state). "Crear grupo" is listed first per PRD creator-flow bias.

### Web: `GroupListItem` structure

```tsx
<li>
  <button
    className="w-full min-h-[48px] flex items-center px-4 text-left ..."
    onClick={() => navigate(`/groups/${group.id}`)}
  >
    <span className="font-medium">{group.name}</span>
  </button>
</li>
```

No additional metadata needed for 2.2 — group name and navigation are sufficient. Stories 2.3–2.6 will enrich the item (invite action, pending badge, member count).

### Web: "Unirse a otro grupo" affordance in `GroupList`

Per UX-DR3, this affordance must always be visible when the user has groups — positioned at the bottom of the list (not in a header menu):

```tsx
<>
  <ul>{groups.map(g => <GroupListItem key={g.id} group={g} />)}</ul>
  <div className="mt-4">
    <button
      className="text-sm text-primary underline"
      onClick={() => navigate('/join')}
    >
      {t('home.joinAnotherGroup')}
    </button>
  </div>
</>
```

Use a tertiary/text button style (not a full-width primary) — the primary action when groups exist is tapping into a group, not joining another.

### Web: `getGroups` in `api.ts`

```typescript
export async function getGroups(): Promise<GroupResponse[]> {
  return apiFetch<GroupResponse[]>('/api/v1/groups');
}
```

`apiFetch` from `web/src/lib/http.ts` (established in 1.3-web / 2.1-web) handles Bearer, `ApiError`, and base URL. Response is a JSON array — no unwrapping needed.

### Web: `/join` placeholder

The placeholder page should be minimal (one heading, one back link) and clearly communicate "coming soon." It will be entirely replaced in Story 2.4 when `PasteInviteField` and the join flow are implemented. Do **not** invest in UX polish here.

### Architecture compliance

- Feature folder: `web/src/features/groups/` — all new components go here
- Router: `web/src/app/routes.tsx`
- Locales: `web/src/locales/`
- No new npm dependencies needed for this story
- `Button` from `web/src/components/ui/` — do **not** import raw Radix primitives in feature code

### Previous story intelligence

- `web/src/lib/http.ts` provides `apiFetch` with Bearer — **reuse it**.
- `web/src/locales/` uses a manual object + `t()` helper pattern. Add home/join keys to the **existing** object; do **not** introduce i18next.
- `GroupResponse` type is defined in `web/src/features/groups/api.ts` from 2.1-web — extend that file with `getGroups`, do **not** create a new file or redefine the type.
- `AppShell` wraps authenticated routes — `HomePage` and `JoinPlaceholderPage` must be **inside** the auth guard, not outside.
- `web/src/components/ui/` has `Button`, `Input`, `Label` wrappers. Use them.

### UX

- **EmptyHome design:** see [`docs/designs/EmptyHome.png`](docs/designs/EmptyHome.png)
- Visual references: EmptyHome has two large stacked primaries centered on the phone column; GroupList is a standard vertical list with subtle separators — both in Direction 1 (calm slate + teal).
- Loading skeleton: match the height/layout of the eventual content to minimize layout shift.
- Error state: `aria-live="polite"` on the error paragraph so screen readers announce it.
- [Source: `_bmad-output/planning-artifacts/ux-design-specification.md` — UX-DR2, UX-DR3, EmptyHome component spec, GroupList component spec, Button Hierarchy, Journey E]

### References

- [Source: `_bmad-output/planning-artifacts/epics.md` — Epic 2 Story 2.2]
- [Source: `_bmad-output/planning-artifacts/architecture.md` — Client fetch patterns, Web feature folders]
- [Source: `_bmad-output/planning-artifacts/prd.md` — FR5 (create group discovery), FR7 (join discovery)]
- [Source: `_bmad-output/implementation-artifacts/2-1-web-create-a-named-group.md` — GroupResponse type, api.ts pattern, locales pattern, http.ts reuse]
- [Source: `_bmad-output/implementation-artifacts/2-2-api-home-group-list-and-empty-state-entry-points.md` — API contract for getGroups]

## Dev Agent Record

### Agent Model Used

kimi-k2.6

### Debug Log References

### Completion Notes List

- Added `getGroups(token)` to `api.ts` following the existing `request<T>` pattern with Bearer token.
- Created `Skeleton` UI primitive in `components/ui/Skeleton.tsx` for the loading state.
- `EmptyHome` handles three states (`loading`, `error`, `empty`) with `<main>` landmark, `<h1>`, and full-width primary buttons (≥44px touch target).
- `GroupListItem` uses `min-h-[48px]` for accessible tap targets; `GroupList` always shows the secondary "Unirse a otro grupo" affordance below the list.
- `HomePage` fetches on mount via `useEffect`, uses a `retryCount` state to trigger refetch without calling setState directly inside the effect body (ESLint `react-hooks/set-state-in-effect` compliance).
- Backward compatibility: preserved `navError` display from `location.state` (used by `GroupHubPage` 404/403 navigation) and added `/home` → `/` redirect so existing auth flows continue to work.
- Updated `RegisterScreen` and `ReAuthScreen` to navigate to `/` instead of `/home` for consistency with the new routing.
- All new/modified files pass `tsc -b` and `eslint` (excluding pre-existing lint errors in `Dialog.tsx` and `Sheet.tsx`).

### File List

- `web/src/features/groups/api.ts` — added `getGroups()`
- `web/src/features/groups/EmptyHome.tsx` — new
- `web/src/features/groups/GroupList.tsx` — new
- `web/src/features/groups/GroupListItem.tsx` — new
- `web/src/features/groups/HomePage.tsx` — new
- `web/src/features/groups/JoinPlaceholderPage.tsx` — new
- `web/src/app/routes.tsx` — updated routing (`/` → `HomePage`, `/join` → `JoinPlaceholderPage`, `/home` redirect)
- `web/src/locales/es.json` — added `home.*` and `join.*` keys
- `web/src/components/ui/Skeleton.tsx` — new
- `web/src/components/ui/index.ts` — exported `Skeleton`
- `web/src/features/auth/RegisterScreen.tsx` — navigate to `/` instead of `/home`
- `web/src/features/auth/ReAuthScreen.tsx` — navigate to `/` instead of `/home`
- `web/README.md` — added Story 2.2-web manual verification section

## Change Log

- 2026-05-05 — Implemented all story tasks: `getGroups` API, `EmptyHome`, `GroupList`/`GroupListItem`, `HomePage`, `/join` placeholder, router updates, locales, README verification checklist. TypeScript and ESLint pass.
- 2026-05-05 — Marked as done after self-review.

## Story context generation

Split from Epic 2 Story 2.2 — PWA slice only; `ready-for-dev`.
