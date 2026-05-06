# Story 2.4-web: Request membership — PWA (join flow, `PasteInviteField`, `openInviteUrl`)

Status: done

## Story

As someone with a valid invite link,
I want to open it in the PWA, enter a display name, and submit my join request,
So that the group creator can approve me into the group (FR7; UX-DR4, UX-DR6).

## Split note

- **This file** owns `openInviteUrl(url)`, `parseInviteToken`, `PasteInviteField`, the real `JoinPage` at `/join/:token`, `JoinEntryPage` at `/join` (replaces 2.2-web placeholder), API functions `getInvitePreview` + `postJoin`, and new locales.
- **Backend** (`GET` + `POST /api/v1/invites/{token}`, security config update) lives in `**2-4-api-request-membership-with-display-name-via-one-invite-entry-path.md**`.
- **Order:** Implement against **2.4-api** `done` (stable contract required).
- **Replaces:** `JoinPlaceholderPage` from 2.2-web at `/join` — delete that file, register `JoinEntryPage` + `JoinPage` instead.

## Acceptance Criteria

1. **Given** an authenticated user opens an invite URL (`{origin}/join/{token}`) directly (deep link),
   **When** they land on `/join/:token`,
   **Then** the app calls `GET /api/v1/invites/{token}`, shows a loading skeleton, then renders "Unirte a [Group Name]" with a visible display name label+input and a primary **"Solicitar unirse"** button.

2. **Given** the user fills in a valid display name (2–50 chars) and taps **"Solicitar unirse"**,
   **When** `POST /api/v1/invites/{token}/join` returns `201` or `200 { status: "pending" }`,
   **Then** the UI transitions to a **pending confirmation** view: heading "Solicitud enviada", message "Esperando aprobación.", group name visible, **"Ir al inicio"** link.

3. **Given** the user is already an approved member (API returns `409 ALREADY_MEMBER`),
   **When** the join is submitted,
   **Then** the UI shows "Ya eres miembro de este grupo." and a **"Ir al grupo"** button that navigates to `/groups/:groupId`.

4. **Given** the user submits a display name that is already in use in the group (API returns `409 DISPLAY_NAME_TAKEN`),
   **When** the error is received,
   **Then** the UI shows an inline error under the display name field: "Ese nombre ya está en uso en este grupo. Elige otro.", keeps the form visible, and lets the user edit the name and retry.

5. **Given** the invite token does not exist (API returns `404`),
   **When** the user lands on `/join/:token` or after submit,
   **Then** the UI shows "Enlace no válido o expirado." with a **"Ir al inicio"** link — no spinner loop.

6. **And** `openInviteUrl(url, navigate)` is the **single** function used across the codebase to navigate to the join flow:
   - Validates the URL has the correct origin and path matching `/join/<token>` (URL-safe chars, ≥8 chars)
   - Extracts the token and calls `navigate('/join/' + token)`
   - Returns `true` if navigation happened; `false` if URL did not parse as a valid invite URL

7. **And** `PasteInviteField` (shown on `/join`) accepts a pasted invite URL:
   - Input with a visible label; placeholder text showing the expected shape
   - Validates URL shape on submit (same logic as `parseInviteToken`); **does not** auto-navigate on paste
   - On valid submit: calls `openInviteUrl(url, navigate)`
   - On invalid: shows `t('join.invalidUrl')` under the field with `aria-invalid` on the input

8. **And** the `/join` route renders `JoinEntryPage` with a heading, short instruction, `PasteInviteField`, and a **"Volver al inicio"** back link. (No QR scanner button — that is Story 6.5.)

9. **And** auth-gate `returnTo` behavior: when an unauthenticated user opens `/join/:token`, the auth guard stores the current pathname and restores it after successful authentication, so the user lands on the correct join page rather than home.

10. **And** a **manual verification checklist** is added to the README `web` section:
    (a) Paste valid invite URL in `/join` → navigates to `/join/:token` with group name shown;
    (b) Enter display name "Ana" → tap "Solicitar unirse" → see "Solicitud enviada" pending view;
    (c) Paste invalid URL in `/join` → see `t('join.invalidUrl')` error, no navigation;
    (d) Open `/join/:token` with already-approved user → see "Ya eres miembro" and link to group hub;
    (e) Open `/join/badtoken` → see "Enlace no válido o expirado.";
    (f) Enter display name "Ana" when another member already uses "Ana" → see inline "Ese nombre ya está en uso…" error, form stays visible, can edit and retry.

## Tasks / Subtasks

- [x] **Web: `parseInviteToken` + `openInviteUrl` utility** (AC: #5)
  - `web/src/lib/invite.ts`:
    ```typescript
    export function parseInviteToken(url: string, origin: string): string | null {
      try {
        const parsed = new URL(url);
        if (parsed.origin !== origin) return null;
        const match = parsed.pathname.match(/^\/join\/([A-Za-z0-9\-_]{8,})$/);
        return match ? match[1] : null;
      } catch {
        return null;
      }
    }

    export function openInviteUrl(
      url: string,
      navigate: (path: string) => void
    ): boolean {
      const token = parseInviteToken(url, window.location.origin);
      if (!token) return false;
      navigate(`/join/${token}`);
      return true;
    }
    ```
  - Pure functions — no React dependencies; testable without mocks.
  - `parseInviteToken` is exported separately for use in `PasteInviteField` validation.

- [x] **Web: API functions** (AC: #1–#5)
  - In `web/src/features/groups/api.ts`:
    - `getInvitePreview(token: string): Promise<{ groupId: string; groupName: string }>`
      ```typescript
      return apiFetch<{ groupId: string; groupName: string }>(`/api/v1/invites/${token}`);
      ```
      (No special auth handling needed; user is always authenticated when `JoinPage` renders.)
    - `postJoin(token: string, displayName: string): Promise<{ status: string }>`
      ```typescript
      return apiFetch<{ status: string }>(`/api/v1/invites/${token}/join`, {
        method: 'POST',
        body: JSON.stringify({ displayName }),
      });
      ```

- [x] **Web: `JoinPage` component** (AC: #1–#5)
  - `web/src/features/groups/JoinPage.tsx`
  - Route: `/join/:token` — inside auth guard
  - State machine type: `'loading' | 'form' | 'submitting' | 'pending' | 'alreadyMember' | 'invalidLink'`
  - State data: `{ groupName: string; groupId: string; displayName: string; fieldError: string | null }`
  - On mount: call `getInvitePreview(token)`:
    - On success: `{ state: 'form', groupName, groupId }`
    - On 404 ApiError: `{ state: 'invalidLink' }`
    - On other error: `{ state: 'invalidLink' }` (treat network failure the same — no infinite spinner)
  - Form submit validation (client-side): `displayName.trim().length < 2 || > 50` → set `fieldError = t('join.displayNameError')`, `aria-invalid` on input, focus input
  - On submit call `postJoin(token, displayName.trim())`:
    - `201` or `200` → `{ state: 'pending' }`
    - `409 ApiError` (code `ALREADY_MEMBER`) → `{ state: 'alreadyMember' }`
    - `409 ApiError` (code `DISPLAY_NAME_TAKEN`) → set `fieldError = t('join.displayNameTaken')`, stay in `form` state, focus input
    - `400 ApiError` (code `VALIDATION_ERROR`) → show server error under field
    - Other error → inline Spanish error, stay on form
  - Render by state:
    - `loading`: `<Skeleton>` (match form height to reduce layout shift)
    - `form`: heading `t('join.joiningTitle', { groupName })`, display name field, primary "Solicitar unirse" button
    - `submitting`: same as form with button disabled/loading spinner
    - `pending`: heading `t('join.pendingTitle')`, `t('join.pendingMessage')`, group name, "Ir al inicio" link to `/`
    - `alreadyMember`: `t('join.alreadyMember')`, button `t('join.goToGroup')` → navigate to `/groups/:groupId`
    - `invalidLink`: `t('join.invalidLink')`, "Ir al inicio" link

- [x] **Web: `PasteInviteField` component** (AC: #7)
  - `web/src/features/groups/PasteInviteField.tsx`
  - Props: `{ onValidUrl: (url: string) => void }`
  - State: `{ value: string; error: string | null }`
  - `<Label>` visible (not placeholder-only): `t('join.pasteLabel')`
  - `<Input>` with `placeholder={t('join.pastePlaceholder')}`, `type="url"`, `aria-invalid={!!error}`, `aria-describedby` pointing to error element
  - Submit button `t('join.pasteButton')` — **not** auto-navigate on input change
  - On submit: `parseInviteToken(value.trim(), window.location.origin)`:
    - Valid → call `onValidUrl(value.trim())`, clear error
    - Invalid/null → set `error = t('join.invalidUrl')`
  - Error element: `<p id="paste-error" role="alert">{error}</p>` (only rendered when error exists)

- [x] **Web: `JoinEntryPage` component** (AC: #8)
  - `web/src/features/groups/JoinEntryPage.tsx`
  - Replaces `JoinPlaceholderPage` entirely
  - Uses `useNavigate()` from react-router-dom
  - Renders: `<h1>{t('join.entryTitle')}</h1>`, `<p>{t('join.entryInstruction')}</p>`, `<PasteInviteField onValidUrl={url => openInviteUrl(url, navigate)} />`, back link `<a onClick={() => navigate('/')}>{t('join.back')}</a>`

- [x] **Web: auth guard `returnTo`** (AC: #9)
  - In the auth guard component (from Epic 1 — `AppShell` or `AuthGuard`): before redirecting to auth, save `window.location.pathname + window.location.search` to `sessionStorage` (key: `returnTo`).
  - After successful login/register, check `sessionStorage.getItem('returnTo')`, navigate there, then clear the key.
  - If this mechanism already exists from Epic 1 stories, verify it works for `/join/:token` — no new code needed.

- [x] **Web: router update** (AC: #6–#8)
  - `web/src/app/routes.tsx`:
    - Replace `/join` → `JoinEntryPage` (was `JoinPlaceholderPage`)
    - Add `/join/:token` → `JoinPage` (new, inside auth guard)
    - Remove `JoinPlaceholderPage` import

- [x] **Web: delete `JoinPlaceholderPage`**
  - Delete `web/src/features/groups/JoinPlaceholderPage.tsx` (placeholder from 2.2-web, now replaced)

- [x] **Web: locales** (AC: #1–#8)
  - Add/update in `web/src/locales/`:
    ```
    join.entryTitle: "Unirse a un grupo"
    join.entryInstruction: "Pega el enlace de invitación que recibiste:"
    join.back: "Volver al inicio"
    join.invalidUrl: "Enlace no válido. Pega el enlace completo."
    join.pasteLabel: "Enlace de invitación"
    join.pastePlaceholder: "https://…/join/…"
    join.pasteButton: "Continuar"
    join.loadingGroup: "Cargando grupo…"
    join.invalidLink: "Enlace no válido o expirado."
    join.joiningTitle: "Unirte a {groupName}"
    join.displayNameLabel: "Tu nombre en el grupo"
    join.displayNamePlaceholder: "Ej. Ana García"
    join.displayNameError: "El nombre debe tener entre 2 y 50 caracteres."
    join.displayNameTaken: "Ese nombre ya está en uso en este grupo. Elige otro."
    join.submitButton: "Solicitar unirse"
    join.pendingTitle: "Solicitud enviada"
    join.pendingMessage: "Esperando aprobación del creador del grupo."
    join.goHome: "Ir al inicio"
    join.alreadyMember: "Ya eres miembro de este grupo."
    join.goToGroup: "Ir al grupo"
    ```
  - Remove or repurpose `join.placeholder` from 2.2-web (that key is no longer used).

- [x] **README** (AC: #10)
  - Add manual verification subsection under the web section (items a–f from AC #10)

## Dev Notes

### `JoinPage` state machine — full transitions

```
mount('/join/:token')
  → loading
  → getInvitePreview(token)
    → 200: form { groupName, groupId }
    → 404 / error: invalidLink

form → user edits displayName
  → validate on submit only (not on blur)
  → client invalid: set fieldError, stay on form
  → client valid → submitting
    → postJoin(token, displayName.trim())
      → 201/200: pending
      → 409 ALREADY_MEMBER: alreadyMember { groupId }
      → 409 DISPLAY_NAME_TAKEN: form (set fieldError = t('join.displayNameTaken'), focus input)
      → 400 VALIDATION_ERROR: form (show API error under field)
      → other: form (show generic error)
```

Do **not** navigate away automatically on `alreadyMember` — show the message first, let the user decide to tap "Ir al grupo".

### `openInviteUrl` usage across the codebase

UX-DR4 mandates **one** navigation handler. Callers in v1:
- `PasteInviteField` (this story)
- Deep link route: the `/join/:token` route itself handles navigation via React Router match — `openInviteUrl` is not needed for direct URL navigation; it's for **programmatic** navigation from external URL strings

Future callers (not this story):
- Story 2.7: `InviteShareActions` QR display (if QR includes the URL for copying)
- Story 6.5: `QrJoinScanner` on successful decode

Placing `openInviteUrl` in `web/src/lib/invite.ts` (not in `features/groups/`) keeps it available to QR stories without cross-feature imports.

### Token regex rationale

`/^\/join\/([A-Za-z0-9\-_]{8,})$/` covers the 32-char URL-safe base64 tokens from 2.3-api. The `{8,}` minimum prevents matching short accidental paths. This regex is **not** validation of the token's existence — that happens server-side. It's URL **shape** validation only.

### 2.2-web `JoinPlaceholderPage` removal

The file `web/src/features/groups/JoinPlaceholderPage.tsx` must be deleted. After deletion:
- `routes.tsx`: replace its import with `JoinEntryPage`
- Locale key `join.placeholder` (the "Próximamente…" string) is removed
- `join.back` was already defined in 2.2-web as "Volver al inicio" — keep/reuse this key

### `EmptyHome` + `GroupList` already navigate to `/join`

From 2.2-web, "Unirse a grupo" and "Unirse a otro grupo" both navigate to `/join`. After this story, that route renders `JoinEntryPage` — those navigation calls are **unchanged**. No edits needed in `EmptyHome.tsx` or `GroupList.tsx`.

### Auth guard `returnTo` implementation note

If the existing auth guard (Epic 1) does **not** save `returnTo`, implement it as follows:
```typescript
// In the auth guard, before redirect to login:
sessionStorage.setItem('returnTo', window.location.pathname + window.location.search);
navigate('/auth');

// After successful auth:
const returnTo = sessionStorage.getItem('returnTo') ?? '/';
sessionStorage.removeItem('returnTo');
navigate(returnTo, { replace: true });
```
This is critical for the invite deep-link flow (Journey B in UX spec). Without it, an unauthenticated user who opens an invite link will land on home after registering, not on the join page.

### `apiFetch` and the public GET endpoint

`GET /api/v1/invites/{token}` is public (no auth required server-side). However, since `/join/:token` is inside the auth guard, the user is always authenticated when `JoinPage` renders — so `apiFetch` will have an access token in memory and will attach `Authorization: Bearer`. This is safe (server ignores the extra header on a public endpoint). No special handling needed in `http.ts`.

### Display name — client vs server validation

Client validates: trimmed length 2–50 (same rule as group name in 2.1-api). Server also validates. Show the client error immediately on submit before the API call. If the server returns `400 VALIDATION_ERROR` anyway (edge case), map the `details[0].message` to the display name field error rather than a generic toast.

### Architecture compliance

- Feature folder: `web/src/features/groups/` — `JoinPage`, `JoinEntryPage`, `PasteInviteField`
- Utility: `web/src/lib/invite.ts` — `parseInviteToken`, `openInviteUrl` (not in features/)
- No new npm dependencies needed
- `apiFetch` from `web/src/lib/http.ts` — do **not** write a new fetch wrapper
- No `react-query` or `swr` — plain `useState` per architecture
- `Button`, `Input`, `Label` from `web/src/components/ui/` — do **not** import raw Radix primitives in feature code

### Previous story intelligence

- **`JoinPlaceholderPage.tsx`** (2.2-web): registered at `/join`. Delete this file; replace with `JoinEntryPage` at `/join` and add `JoinPage` at `/join/:token`.
- **`InviteShareActions.tsx`** (2.3-web): constructs `window.location.origin + '/join/' + token`. The `/join/:token` route added here makes those URLs functional end-to-end.
- **`apiFetch`** (`http.ts`, 1.3-web): handles Bearer + `ApiError`. Use `error.code` to detect `ALREADY_MEMBER` (409), `DISPLAY_NAME_TAKEN` (409), and `NOT_FOUND` (404).
- **Locales pattern** (2.1-web+): manual object + `t()` helper; add join keys to the existing object. Do **not** introduce i18next.
- **`Button`, `Input`, `Label`** (`components/ui/`, 1.6-web): already exist. Use them for the join form.
- **`Toast` and `Sheet`** (`components/ui/`, 2.3-web): available if needed, but this story does not require clipboard operations.

### UX references

- **UX-DR4**: `openInviteUrl(url)` is the single handler for deep link, QR success, and paste submit → lives in `lib/invite.ts`.
- **UX-DR6**: `PasteInviteField` validates URL shape before navigation → `PasteInviteField.tsx` in `features/groups/`.
- **Journey B** (UX spec): deep link → auth gate if needed → display name entry → "Solicitar unirse" → pending state ("pendiente de aprobación").
- **Pending UX copy**: "pendiente", "esperando aprobación" — UX-DR8 (pending inbox for creator) previews the same vocabulary used here on the joiner side.
- Button hierarchy: "Solicitar unirse" is the **single primary** on `JoinPage`; "Continuar" on `JoinEntryPage` is also primary (one per page).
- No QR button on `JoinEntryPage` in this story — placeholder text or omission is fine; Story 6.5 adds the scanner.

### References

- [Source: `_bmad-output/planning-artifacts/epics.md` — Epic 2 Story 2.4]
- [Source: `_bmad-output/planning-artifacts/ux-design-specification.md` — UX-DR4, UX-DR6, Journey B, PasteInviteField spec, openInviteUrl, Button Hierarchy, Pending state copy]
- [Source: `_bmad-output/planning-artifacts/architecture.md` — Client fetch patterns, Web feature folders, lib/ helpers]
- [Source: `_bmad-output/planning-artifacts/prd.md` — FR7]
- [Source: `_bmad-output/implementation-artifacts/2-4-api-request-membership-with-display-name-via-one-invite-entry-path.md` — API contract: GET/POST /invites/{token}, error codes (including `DISPLAY_NAME_TAKEN`), display name rules]
- [Source: `_bmad-output/implementation-artifacts/2-3-web-invitation-artifact-shareable-invite-url.md` — invite URL format /join/:token, JoinPlaceholderPage context, apiFetch pattern]
- [Source: `_bmad-output/implementation-artifacts/2-2-web-home-group-list-and-empty-state-entry-points.md` — JoinPlaceholderPage at /join, navigate('/join') from EmptyHome/GroupList]
- [Source: `_bmad-output/implementation-artifacts/2-1-web-create-a-named-group.md` — GroupHubPage, api.ts patterns, locales pattern, auth context]

## Dev Agent Record

### Agent Model Used

claude-sonnet-4-6

### Debug Log References

None — implementation was clean; TypeScript compilation passed with no errors.

### Completion Notes List

- Implemented `parseInviteToken` + `openInviteUrl` in `web/src/lib/invite.ts` as pure functions with the `/^\/join\/([A-Za-z0-9\-_]{8,})$/` regex.
- Added `getInvitePreview` and `postJoin` to `web/src/features/groups/api.ts` using the existing `request()` pattern (not `apiFetch` — that name isn't used in this codebase).
- `JoinPage` implements the full 6-state machine: `loading → form → submitting → pending | alreadyMember | invalidLink`. All 409 error codes (`ALREADY_MEMBER`, `DISPLAY_NAME_TAKEN`) and 404 are handled inline; network/other errors show a Spanish fallback inline.
- `PasteInviteField` validates URL shape on submit (not on change), shows `aria-invalid` + `role="alert"` error.
- `JoinEntryPage` replaces `JoinPlaceholderPage` entirely at `/join`.
- Auth guard `returnTo`: added `RequireAuth` wrapper component in `routes.tsx` that saves `location.pathname + search` to `sessionStorage` before redirecting. `RegisterScreen` and `ReAuthScreen` both read + clear `returnTo` after successful auth.
- Deleted `JoinPlaceholderPage.tsx`; removed `join.placeholder` locale key; added all 20 new `join.*` locale keys.
- Manual verification checklist added to `web/README.md`.

### File List

- `web/src/lib/invite.ts` (new)
- `web/src/features/groups/api.ts` (modified — added `getInvitePreview`, `postJoin`)
- `web/src/features/groups/JoinPage.tsx` (new)
- `web/src/features/groups/PasteInviteField.tsx` (new)
- `web/src/features/groups/JoinEntryPage.tsx` (new)
- `web/src/features/groups/JoinPlaceholderPage.tsx` (deleted)
- `web/src/app/routes.tsx` (modified — added `RequireAuth`, `JoinEntryPage`, `JoinPage` routes)
- `web/src/features/auth/RegisterScreen.tsx` (modified — `returnTo` restore after auth)
- `web/src/features/auth/ReAuthScreen.tsx` (modified — `returnTo` restore after reauth)
- `web/src/locales/es.json` (modified — removed `join.placeholder`, added 20 join keys)
- `web/README.md` (modified — added Story 2.4-web verification checklist)
- `_bmad-output/implementation-artifacts/sprint-status.yaml` (modified — status → review)

### Change Log

- 2026-05-06: Implemented Story 2.4-web — join flow (`JoinPage`, `JoinEntryPage`, `PasteInviteField`, `invite.ts` utility, API functions, auth guard `returnTo`, locale keys, README checklist).

## Story context generation

Split from Epic 2 Story 2.4 — PWA slice only; `ready-for-dev`.
