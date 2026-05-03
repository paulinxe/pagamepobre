# Story 2.1-web: Create a named group — PWA (create form + group hub shell)

Status: done

## Story

As an authenticated user,
I want to create a group with a human-readable name and land on a minimal group hub,
So that my friends and I have a shared ledger space in the Spanish mobile UI (FR5).

## Split note

- **This file** owns **routes, feature folder UI, `api.ts` / `http.ts`, locales, and README web manual verification** for `/groups/new` and `/groups/:id`.
- **Backend** (Flyway, `POST` / `GET` groups, README API notes, **functional endpoint tests**) lives in `**2-1-api-create-a-named-group.md`**.
- **Order:** Implement against **2.1-api** `done` (or stable contract) so response shapes and status codes match.

## Acceptance Criteria

1. **Given** an authenticated session,
   **When** I open `/groups/new` (inside AppShell / auth guard),
   **Then** the Spanish web UI shows a **create group form** with:
   - Visible label "Nombre del grupo" (not placeholder-only)
   - Client-side validation **matches server rules** (2–50 trimmed chars, same character class expectations); Spanish inline error shown under the input
   - Primary CTA "**Crear grupo**" (full-width, disabled or shows spinner during submit)
   - Secondary "**Cancelar**" that navigates back
   - On `201` success → navigate to `/groups/:id`; pass the response payload as router state to avoid immediate GET refetch
   - On API `400` / `401` / network error → show Spanish error from `locales/`; keep form editable

2. **Given** an authenticated session,
   **When** I open `/groups/:id` (inside AppShell / auth guard),
   **Then** a minimal **group hub** page:
   - Loads group by id (from router state if freshly created, else `GET /api/v1/groups/:id`)
   - Shows group name prominently
   - Back navigation to home (`/`)
   - Placeholder copy in Spanish for invite / members / expenses sections (these will be filled by Stories 2.3–2.6)
   - Handles `403` and `404` by routing to home with a brief Spanish error message

3. **And** a **manual verification checklist** is added to the README `web` section:
   (a) authenticated user can open `/groups/new`, fill name, create group;
   (b) redirects to `/groups/:id` showing group name;
   (c) DB has `groups` row and `group_members` row with `role = 'creator'`.

## Tasks / Subtasks

- [x] **Web: feature folder** — `web/src/features/groups/`
  - [x] `api.ts`: `createGroup(name: string): Promise<GroupResponse>` and `getGroup(id: string): Promise<GroupResponse>` — use `http.ts` with Bearer; map `ApiError` codes to Spanish strings via `locales/`
  - [x] `CreateGroupPage.tsx`: form, validation, submit logic, navigation
  - [x] `GroupHubPage.tsx`: loads group (router state or GET), shows name, placeholder sections, back nav

- [x] **Web: locales** (AC: #1, #2)
  - [x] Added group keys to `web/src/locales/es.json`: `groups.create.*`, `groups.hub.*` plus display name field

- [x] **Web: router update** (AC: #1, #2)
  - [x] Added `/groups/new` → `CreateGroupPage` and `/groups/:id` → `GroupHubPage` inside the authenticated route wrapper

- [x] **README** (AC: #3)
  - [x] Added manual verification checklist under "Manual smoke verification" section

## Dev Notes

### Dependencies

- **Requires** **2.1-api** contract (`201` create body, `GET` behavior, `400` / `401` / `403` / `404` semantics).

### Web: no React Query

State shape for both pages:

```typescript
const [state, setState] = useState<{ loading: boolean; error: string | null }>({ loading: false, error: null });
```

After `createGroup` succeeds, call `navigate('/groups/' + result.id, { state: { group: result } })`. In `GroupHubPage`, read `location.state?.group` first; if absent (direct navigation), call `getGroup(id)`.

### Web: CreateGroupPage structure

```
<AppShell>  ← already exists from 1.6
  <main>
    <h1>Crear grupo</h1>
    <form onSubmit={handleSubmit}>
      <Label>Nombre del grupo<Input .../></Label>
      {error && <p aria-live="polite">{error}</p>}
      <Button type="submit" disabled={loading}>Crear grupo</Button>
      <Button type="button" onClick={goBack}>Cancelar</Button>
    </form>
  </main>
</AppShell>
```

Use `Label`, `Input`, `Button` from `web/src/components/ui/` (established in 1.6). Do **not** import raw Radix primitives in feature code.

### Web: GroupHubPage structure (minimal for 2.1)

```
<AppShell>
  <main>
    <header>
      <button onClick={() => navigate('/')}>{t('groups.hub.back')}</button>
      <h1>{group.name}</h1>
    </header>
    {/* Placeholder sections — filled by 2.3, 2.5, 2.6 */}
    <section aria-label={t('groups.hub.inviteSection')}>
      <p>{t('groups.hub.comingSoon')}</p>
    </section>
    <section aria-label={t('groups.hub.membersSection')}>
      <p>{t('groups.hub.comingSoon')}</p>
    </section>
  </main>
</AppShell>
```

Do **not** build out the full group hub UI — keep it minimal. Stories 2.2–2.7 will build on this scaffold.

### Architecture compliance

- Feature folder: `web/src/features/groups/` — all components and hooks here
- Router: `web/src/app/routes.tsx`
- Locales: `web/src/locales/`
- No new npm dependencies needed for this story

### Previous story intelligence

- `web/src/lib/http.ts` provides `apiFetch` (or equivalent) with Bearer. **Reuse it** — do not write a new fetch wrapper.
- `web/src/locales/` uses a manual object + `t()` helper pattern from 1.2-web. Add group keys to the existing object; **do not** introduce i18next.
- AppShell wraps authenticated routes — both `/groups/new` and `/groups/:id` route inside AppShell.
- `web/src/components/ui/` has `Button`, `Input`, `Label` wrappers. Use them. Do not scatter raw Radix imports in feature code.

### UX

- Visual reference (layout, spacing, colors, Spanish labels): `docs/designs/CreateGroup.png`.
- [Source: `_bmad-output/planning-artifacts/ux-design-specification.md` — Form Patterns, Button Hierarchy, Journey A (create group path)]

### References

- `docs/designs/CreateGroup.png` — Create Group screen mockup.
- [Source: `_bmad-output/planning-artifacts/epics.md` — Epic 2 Story 2.1]
- [Source: `_bmad-output/planning-artifacts/architecture.md` — Client fetch patterns]
- [Source: `_bmad-output/planning-artifacts/prd.md` — FR5]

## Dev Agent Record

### Agent Model Used

deepseek-v4-pro (via opencode)

### Debug Log References

- TypeScript check: `tsc -b --noEmit` — passes
- ESLint: passes on all changed files
- Vite build: successful (11 precache entries)
- API regression: 32/32 tests pass (8 groups + 13 registration + 3 refresh + 8 reauth)

### Completion Notes List

- Created `web/src/features/groups/api.ts` with `GroupResponse` type, `createGroup(token, name, displayName)`, and `getGroup(token, id)` — uses shared `request<T>` from `lib/http.ts`
- Created `CreateGroupPage.tsx`: form with "Nombre del grupo" and "Tu nombre en el grupo" inputs, client-side validation (2-50 trimmed chars), Bearer token via `useAuth()`, navigates to `/groups/:id` with router state on 201, Spanish errors via `resolveApiErrorMessage` on failure
- Created `GroupHubPage.tsx`: loads group from router state first (avoids GET refetch after create), falls back to `GET /api/v1/groups/:id`, displays group name prominently with "Inicio" back link, placeholder sections for Invitar amigos/Miembros/Gastos, navigates to `/` with error on 403/404
- Added `groups.create.*` and `groups.hub.*` locale keys to `web/src/locales/es.json` plus `displayNameLabel`/`displayNameRequired`/`displayNameTooShort`/`displayNameTooLong` for the API-required display name field
- Added `FORBIDDEN`, `NOT_FOUND`, and `UNAUTHORIZED` error code mappings to `web/src/lib/errors.ts`
- Updated `web/src/app/routes.tsx`: added `/groups/new` and `/groups/:id` routes behind auth guard; HomeScreen now displays navigation state errors for 403/404 redirects and includes a "Crear grupo" button navigating to `/groups/new`
- Added `shell.homeCreateGroup` locale key for the HomeScreen button
- Added manual verification checklist to README.md under "Manual smoke verification"

### File List

- `web/src/features/groups/api.ts` (new)
- `web/src/features/groups/CreateGroupPage.tsx` (new)
- `web/src/features/groups/GroupHubPage.tsx` (new)
- `web/src/locales/es.json` (modified)
- `web/src/lib/errors.ts` (modified)
- `web/src/app/routes.tsx` (modified)
- `README.md` (modified)

## Change Log

- 2026-05-03: Initial implementation of Story 2.1-web (Create a named group — PWA). Added groups feature folder, locale keys, router entries, error mappings, README verification checklist, and HomeScreen "Crear grupo" button. Build and all 32 API regression tests pass.
