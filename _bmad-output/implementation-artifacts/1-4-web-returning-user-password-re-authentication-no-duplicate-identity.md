# Story 1.4-web: “Volver a entrar” returning-user password screen (no forked identity)

Status: done

## Story

As a returning visitor whose refresh is dead but `userId` is still stored,
I want to enter my password on a dedicated re-entry flow,
So that I return as the same logical user and never accidentally create a second account (FR3, FR2; UX-DR12).

## Split note

- **This file** owns **routes, UI, `api.ts` / `http.ts` usage, locales, and AuthProvider wiring** for session-dead re-auth.
- **Backend** for `{ userId, password }` on `**POST /api/v1/register`** lives in `**1-4-api-returning-user-password-re-authentication-no-duplicate-identity.md`**.
- **Order:** Implement against **1.4-api** `done`. The **1.3-web** `/session-expired` placeholder is replaced/extended here — do not regress **UX-DR12** (never send users with a stored `userId` to the first-visit registration screen).

## Acceptance Criteria

1. **Given** `**userId`** is present in `**localStorage`** and silent `**POST /api/v1/refresh**` has failed with `**401**` (so `accessToken` remains `null` per 1.3-web bootstrap),
  **When** the user lands on the **returning-user / session-dead** route (`/session-expired` keep one clear canonical path in README),
   **Then** the UI shows **Spanish-only** copy that clearly means **re-entry** (e.g. title/heading along the lines of “Tu sesión expiró”) from `**web/src/locales/`**, a **password** field, submit control, loading state, and error region — visually **distinct** from the first-visit registration screen per **UX-DR12** and 1.2-web guidance.
2. **And** on submit with password length **8–64** characters, the client calls `**POST ${API_BASE}/api/v1/register`** with JSON `**{ "userId": "<from localStorage>", "password": "<plaintext>" }`**, `**Content-Type: application/json**`, **no** `Authorization` header, and **no** `credentials: 'include'`** (same transport as first-time `register` in 1.2-web / 1.3-web — browser still stores `Set-Cookie` for same-site responses).
3. **And** on `**200 OK`** with `{ userId, accessToken }` (shape per 1.4-api), the client updates `**accessToken` in memory only** (Context), **keeps** the same `userId` in `localStorage` (rewrite allowed but value unchanged), clears the password field, and navigates to `**/home`** (authenticated) — **no** call to first-visit-only flows and **no** second UUID written client-side.
4. **And** on `**400`** (or non-2xx) from the re-auth call with JSON `**code`**, the UI shows **Spanish** text via `**web/src/lib/errors.ts`** keyed by `**code`** (add mapping for the API’s uniform re-auth failure code, e.g. `LOGIN_FAILED`, plus validation codes if exposed); messages must be **non-accusatory** and must **not** reveal whether the password or id was “wrong” as separate cases.
5. **And** **router / `AuthProvider`:** while `userId` exists and refresh has definitively failed, the app **must not** render the **first-visit** registration route as the default branch; the re-entry screen is the gate until success or explicit product flow from Story 1.5 (out of scope here).
6. **And** **password hygiene:** password exists only in component state until the request completes; clear state on success; on unmount after success clear if still held.
7. **And** **Manual verification:** (a) register → home → delete refresh cookie (or wait expiry) → hard reload → re-entry screen → password → home without duplicate `userId`; (b) with `userId` present, confirm first-visit registration UI is unreachable without clearing storage.

## Tasks / Subtasks

- [x] **Locales** (AC: #1, #4): strings for re-entry screen, errors, loading; distinct keys from first-visit `auth` copy.
- [x] `**web/src/features/auth/api.ts`**: add e.g. `reauthenticate(userId: string, password: string)` using shared `**http.ts` `request()`** (not raw `fetch`) — same path as register, different body; parse `200` vs errors.
- [x] **Screen component** (new file e.g. `ReauthScreen.tsx` or extend placeholder): form, validation 8–64 client-side mirroring 1.2-web, wire to `reauthenticate`.
- [x] `**AuthProvider` / routes** (AC: #5): connect 1.3-web “refresh failed + userId” state to the re-entry route; ensure first-visit `!userId` path unchanged.
- [x] `**errors.ts`**: new code(s) from 1.4-api (AC: #4).
- [x] **README** (web): document re-auth bootstrap decision tree and manual checks from AC #7.

## Dev Notes

### Dependencies

- **Requires** **1.4-api** contract (`200` + body + `Set-Cookie` on success; `400` uniform failure).
- **Builds on** **1.3-web** (`http.ts`, refresh bootstrap, `/session-expired` placeholder).

### Architecture compliance

- Bearer only on non-refresh API calls; `register` / re-auth calls without `include` — [Source: `architecture.md` — Client fetch], [Source: `docs/user-identification.md` — Session transport].

### UX

- **UX-DR12:** Returning with stored `userId` ≠ new user onboarding.
- Touch targets and mobile width: same constraints as 1.2-web (**≥44px**, ~375px) until 1.6 shell refines layout.

### Previous story intelligence

- **1.3-web** explicitly stubbed re-entry for 1.4 — replace stub with real flow without breaking silent refresh happy path.
- **1.2-web** established `errors.ts` + locale patterns — mirror, do not fork divergent patterns.

### Latest technical information

- MDN: avoid storing passwords in `localStorage`; use controlled input + submit handler only.

## Dev Agent Record

### Agent Model Used

claude-sonnet-4-6

### Debug Log References

No blockers. TypeScript build (`tsc -b && vite build`) clean on first attempt — 31 modules transformed, no type errors.

### Completion Notes List

- Added `auth.returningUser` locale namespace to `es.json` — distinct keys from `firstVisit`; title "Tu sesión expiró", button "Volver a entrar", non-accusatory error messages per AC #4.
- Added `LOGIN_FAILED → 'No pudimos verificar tu acceso. Intenta de nuevo.'` to `errors.ts`.
- Added `reauthenticate(userId, password)` to `api.ts` — posts `{ userId, password }` to same `/api/v1/register` path via shared `request()` (no credentials, no Authorization header).
- Created `ReAuthScreen.tsx`: single password field, `autoComplete="current-password"`, 8–64 client validation, calls `reauthenticate`, on success clears password then calls `setAuth(returnedUserId, accessToken)` and navigates to `/home`. `useEffect` cleanup clears password on unmount (AC #6). Error region with `role="alert"`. Gradient tinted teal (accent hue 185) vs RegisterScreen's blue tint — visually distinct per UX-DR12.
- Updated `routes.tsx`: replaced disabled `SessionExpiredScreen` placeholder with `ReAuthScreen` import. Route guard unchanged — `/session-expired` requires `userId && refreshFailed`, first-visit `RegisterScreen` requires `!userId`.
- Updated `web/README.md`: added "Returning-user re-authentication" section with full bootstrap decision tree, API contract, error code table, and AC #7 manual verification steps.

### File List

- `web/src/locales/es.json` (modified — added `auth.returningUser` namespace)
- `web/src/lib/errors.ts` (modified — added `LOGIN_FAILED` mapping)
- `web/src/features/auth/api.ts` (modified — added `reauthenticate()`)
- `web/src/features/auth/ReAuthScreen.tsx` (new)
- `web/src/app/routes.tsx` (modified — replaced SessionExpiredScreen placeholder with ReAuthScreen)
- `web/README.md` (modified — returning-user section with decision tree and manual checks)

## Change Log

- 2026-05-02: Implemented returning-user re-auth screen — ReAuthScreen, reauthenticate API function, LOGIN_FAILED error mapping, locale keys, route wiring, README docs.

## Story context generation

Split from Epic 1 Story 1.4 — PWA slice only; `ready-for-dev`.