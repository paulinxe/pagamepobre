# Story 1.3-web: Silent session bootstrap, `http.ts`, and post-refresh routing

Status: ready-for-dev

<!-- Split from Epic 1 Story 1.3 — PWA slice. Companion: `1-3-api-silent-refresh-for-a-valid-session.md`. -->

## Story

As a returning visitor with a still-valid refresh cookie,
I want the PWA to obtain a new access token without re-entering my password,
So that reopening the app feels continuous (FR2).

## Split note

- **This file** owns **`web/src/lib/http.ts`**, **`AuthProvider`** silent bootstrap, **`register()` refactor** onto the shared client, and router/locales for **session-dead** vs **first-visit**.
- **Backend** for **`POST /api/v1/refresh`** lives in **`1-3-api-silent-refresh-for-a-valid-session.md`**.
- **Order:** Implement against **1.3-api** `ready-for-dev` or `done` (preferred). If integrating early, pin to the API branch’s README or controller contracts and accept one integration pass after API merges.

## Acceptance Criteria

1. **Given** a persisted **`userId`** in `localStorage` (Story 1.2-web) and **no** in-memory access token (typical full reload),
   **When** the app runs auth bootstrap on mount,
   **Then** it performs **exactly one** `POST ${API_BASE}/api/v1/refresh` with **`Content-Type: application/json`**, body **`{}`**, **`credentials: 'include'`**, and **no** `Authorization` header,
   **And** on **`200 OK`** with `{ "accessToken": "<jwt>" }`, the client stores the JWT **only in React memory** (Context) and treats the user as authenticated (e.g. `/home` reachable).

2. **And** **`web/src/lib/http.ts`** is the **single** `fetch` wrapper for API calls: for paths **other than** refresh it attaches **`Authorization: Bearer <token>`** when a token is provided and **does not** use **`credentials: 'include'`** on those calls. **Only** the code path that calls **`POST /api/v1/refresh`** uses **`credentials: 'include'`** — [Source: `architecture.md` — Client fetch].

3. **And** **`register()`** in `web/src/features/auth/api.ts` is **refactored** to use `http.ts` **without** changing semantics: **`POST /api/v1/register`** — no Bearer, no `include` (same-site `Set-Cookie` behavior as 1.2-web).

4. **And** **`AuthProvider`** (`web/src/app/providers.tsx`): if `userId` exists from `localStorage` and `accessToken` is initially `null`, await silent refresh **before** deciding the user is logged out; show a **minimal** blocking UI only while that request is in flight (no password UI in this story).

5. **And** if refresh returns **401**, the client **does not** remove `userId` from `localStorage` and **does not** send the user to the **first-visit registration** screen while `userId` is still present (UX-DR12; prep for Story 1.4). Show a **dedicated** route or gate (e.g. `/session-expired`) with **Spanish** strings from `web/src/locales/` and a stub for re-entry that 1.4 can replace with the real “Volver a entrar” flow.

6. **And** **`web/src/lib/errors.ts`**: map refresh **401** JSON `code` (when present) to Spanish copy; generic fallback if body is unparsable.

7. **And** **Manual verification** (no automated tests in this story): register → `/home` → hard reload → still authenticated without password; DevTools shows cookie only on refresh request.

## Tasks / Subtasks

- [ ] **Create `web/src/lib/http.ts`** (AC: #2): `ApiError`, `request()` / helpers, `REFRESH_PATH`, `refreshAccessToken()`.
- [ ] **Refactor `register()`** to use `http.ts` (AC: #3).
- [ ] **AuthProvider** silent bootstrap (AC: #1, #4, #5).
- [ ] **Router** gate: `(userId && !accessToken && refreshFailed)` ≠ first-visit `!userId` (AC: #5).
- [ ] **Locales** for session-expired placeholder (AC: #5).
- [ ] **errors.ts** refresh codes (AC: #6).
- [ ] **README** (web section): bootstrap sequence, env vars, how to run against local API; note manual checks from AC #7.

## Dev Notes

### Dependencies

- **Requires** **`POST /api/v1/refresh`** from **`1-3-api-silent-refresh-for-a-valid-session.md`** (contract + running API for manual E2E).
- **Builds on** **1.2-web** (`AuthContext`, `localStorage` `userId`, `register()`, routes).

### Architecture compliance

- [Source: `docs/user-identification.md` — Session transport]: reload flow uses refresh with `include`; access token in memory + Bearer for API calls.
- No React Query; native `fetch` only — [Source: `architecture.md` — Client fetch].

### File structure (web)

```
web/src/
├── lib/
│   └── http.ts
├── app/
│   ├── providers.tsx
│   └── routes.tsx
├── features/auth/
│   └── api.ts
├── lib/
│   └── errors.ts
└── locales/
    └── es.json (or equivalent)
```

### UX

- **UX-DR12:** Never show first-visit registration when `userId` exists but refresh failed.
- **Silent:** Avoid flashing the register screen during the in-flight refresh (AC: #4).

### Previous story intelligence

- 1.2-web **deferred `http.ts` to 1.3** — implement here and migrate `register()` off raw `fetch`.

### Latest technical information

- [MDN `Request.credentials`](https://developer.mozilla.org/en-US/docs/Web/API/Request/credentials) — `include` for refresh to cross-origin cookie rules when API host ≠ PWA host.

## Dev Agent Record

### Agent Model Used

Unspecified — fill when implementing.

### Debug Log References

### Completion Notes List

### File List

## Story context generation

Split from combined 1.3 story — PWA slice only; `ready-for-dev`.
