# pagamepobre — web client

Vite + React 19 PWA. Spanish-only UI. Mobile-first (375px minimum).

## Environment setup

Copy the example env file and adjust if needed:

```bash
cp .env.example .env.local
```

| Variable | Description |
|---|---|
| `VITE_API_BASE` | Base URL of the API, no trailing slash (e.g. `http://localhost:8080`) |

## Running locally

```bash
docker exec pagamepobre-web-1 npm run dev
```

App is served at `http://localhost:3000`.

### Accessing from a phone (same WiFi)

The dev server listens on all interfaces (`server.host: true` in `vite.config.ts`), so any device on the same network can reach it.

1. Find your laptop's local IP: `ip route get 1 | awk '{print $7; exit}'`
2. Open `http://<your-laptop-ip>:3000` on your phone's browser.

To install as a PWA on iOS: tap **Share → Add to Home Screen**. On Android: tap the browser menu → **Install app**.

---

## First-visit registration (web)

**Flow:** On first load, `localStorage` has no `userId` → app renders the registration screen → user enters a password → client calls the API → on success stores `userId` in `localStorage` and `accessToken` in React Context (memory only) → navigates to `/home`.

### POST /api/v1/register

**Request**

```json
{ "password": "<plaintext, 8–64 chars>" }
```

No `Authorization` header. No `credentials: 'include'` — the browser automatically stores the `HttpOnly` refresh cookie from the `Set-Cookie` response header.

**Success — 201 Created**

```json
{ "userId": "<uuid>", "accessToken": "<jwt>" }
```

- `userId` → stored in `localStorage` (durable across reloads)
- `accessToken` → stored in React Context / memory only, **never** in `localStorage` or `sessionStorage`
- Refresh token → `HttpOnly` cookie set by server, managed by browser

**Error — 4xx/5xx**

```json
{ "code": "<STABLE_CODE>", "message": "<human text>", "details": "…optional" }
```

The client resolves user-facing copy from `code` via `web/src/lib/errors.ts → getSpanishErrorMessage(code)`. Known codes for this flow:

| code | meaning |
|---|---|
| `VALIDATION_ERROR` | Password failed server-side validation |
| `REGISTER_USER_ID_NOT_ALLOWED` | Body contained `userId` — wrong client path |

### Client-side validation

Before calling the API, the client validates password length (8–64 chars inclusive). Invalid lengths show a Spanish error from `locales/es.json` and **do not** trigger a network call.

### Cookie attributes (dev)

`HttpOnly; SameSite=Strict`. In production the `Secure` flag is added by the server. Downgrading to `SameSite=Lax` is a deliberate policy change if cross-site flows are needed later — not the default.

### First-visit vs returning-user distinction (UX-DR12)

This screen uses the title **"Crear tu contraseña"** and is intentionally distinct from the returning-user re-auth screen ("Volver a entrar") introduced in Story 1.4. The two flows share the same API path but are visually and contextually different.

### Design note

First-visit vs returning-user distinction prepared per UX-DR12; returning flow is Story 1.4.

---

## Silent session bootstrap (Story 1.3-web)

On every full reload, `AuthProvider` runs a silent bootstrap before rendering any app screen:

```
mount
  └── userId in localStorage?
        ├── no  → bootstrapDone=true, render normally (→ RegisterScreen)
        └── yes → POST /api/v1/refresh (credentials: 'include')
                    ├── 200 { accessToken } → store in memory, bootstrapDone=true → /home
                    └── 401                 → refreshFailed=true, bootstrapDone=true → /session-expired
```

While the refresh request is in flight, a minimal "Cargando…" screen blocks rendering (no flash of registration UI).

### Route map

| Condition | Route |
|---|---|
| `!userId` | `/` → `RegisterScreen` (first visit) |
| `userId && accessToken` | authenticated → `/home` |
| `userId && refreshFailed` | `/session-expired` → `ReAuthScreen` (Story 1.4) |
| Public (always) | `/ayuda/sin-recuperacion` → `LossOfAccessHelpScreen` (Story 1.5; no token required) |

**UX-DR12:** The `/session-expired` route is never shown when `!userId`. New registrations always go through `/` → `RegisterScreen`.

### POST /api/v1/refresh

```
POST ${VITE_API_BASE}/api/v1/refresh
Content-Type: application/json
credentials: include
Body: {}
```

**No** `Authorization` header on this call. The browser sends the `HttpOnly` refresh cookie automatically because `credentials: 'include'` is set.

**Success — 200 OK**

```json
{ "accessToken": "<jwt>" }
```

**Failure — 401**

```json
{ "code": "REFRESH_TOKEN_INVALID", "message": "…" }
```

Known error codes for refresh (resolved via `lib/errors.ts → getSpanishErrorMessage`):

| code | meaning |
|---|---|
| `REFRESH_TOKEN_INVALID` | Cookie missing, expired, revoked, or stolen token family |

### http.ts — shared fetch client

`web/src/lib/http.ts` is the **single** fetch wrapper for all API calls:

- **`request<T>(path, options)`** — for authenticated and unauthenticated API calls (no `credentials: 'include'`); attaches `Authorization: Bearer <token>` when `token` is provided.
- **`refreshAccessToken()`** — the only function that uses `credentials: 'include'`; calls `POST /api/v1/refresh` directly.

### Manual verification (AC #7 — Story 1.3-web)

1. Register → navigate to `/home` → hard reload (`Ctrl+Shift+R` or `⌘⇧R`) → app re-authenticates silently, `/home` loads without a password prompt.
2. Open DevTools → Network tab → confirm the refresh cookie is sent only on the `POST /api/v1/refresh` call and not on subsequent API calls.
3. (Optional) Clear the refresh cookie in DevTools, then hard reload → app lands on `/session-expired` with the Spanish "Sesión expirada" message.

### Environment variables

| Variable | Description |
|---|---|
| `VITE_API_BASE` | Base URL of the API, no trailing slash (e.g. `http://localhost:8080`) |

---

## Returning-user re-authentication (Story 1.4-web)

When `userId` is in `localStorage` but the refresh token is expired or revoked, the app shows the **"Volver a entrar"** screen (`/session-expired` → `ReAuthScreen`). The user re-enters their password; the client calls the same `POST /api/v1/register` path with `{ userId, password }` and the API re-issues credentials without creating a new identity.

### Bootstrap decision tree

```
mount
  └── userId in localStorage?
        ├── no  → bootstrapDone=true → / → RegisterScreen (first visit)
        └── yes → POST /api/v1/refresh (credentials: 'include')
                    ├── 200 { accessToken } → memory, bootstrapDone=true → /home
                    └── 401 (refreshFailed=true, bootstrapDone=true)
                              └── /session-expired → ReAuthScreen
                                    └── password submit → POST /api/v1/register { userId, password }
                                          ├── 200 { userId, accessToken } → setAuth → /home
                                          └── 400 { code } → getSpanishErrorMessage(code) → shown inline
```

**UX-DR12:** While `userId` exists in localStorage and refresh has failed, the first-visit `RegisterScreen` is unreachable — all routes guard against it. The user must re-authenticate or explicitly clear storage.

### POST /api/v1/register (returning-user branch)

**Request**

```json
{ "userId": "<uuid from localStorage>", "password": "<plaintext, 8–64 chars>" }
```

No `Authorization` header. No `credentials: 'include'` — browser stores the new `Set-Cookie` automatically.

**Success — 200 OK**

```json
{ "userId": "<same uuid>", "accessToken": "<jwt>" }
```

- `userId` → same value kept in `localStorage` (no new identity created)
- `accessToken` → stored in React Context / memory only
- New refresh token → `HttpOnly` cookie, all prior tokens for this user revoked by the server

**Error — 400**

```json
{ "code": "LOGIN_FAILED", "message": "…" }
```

The `LOGIN_FAILED` code maps to a non-accusatory Spanish message via `lib/errors.ts`. The API intentionally returns the same code for unknown user, wrong password, and malformed UUID — no information leakage.

Known codes for this flow:

| code | meaning |
|---|---|
| `LOGIN_FAILED` | Credentials did not match (uniform — does not reveal which field was wrong) |
| `VALIDATION_ERROR` | Password failed server-side length validation |

### Manual verification (AC #7 — Story 1.4-web)

1. Register → navigate to `/home` → open DevTools → Application → Cookies → delete `refresh_token` → hard reload → app lands on `/session-expired` showing **"Tu sesión expiró"** (not the first-visit registration screen).
2. On `/session-expired`, enter the correct password → app navigates to `/home` with the same `userId` in localStorage (no duplicate identity).
3. With `userId` in localStorage, navigate directly to `/` → the app redirects to `/session-expired` (first-visit `RegisterScreen` is unreachable) — verifies UX-DR12.
4. On `/session-expired`, enter a wrong password → inline error message appears in Spanish; message does not reveal whether the user ID or password was wrong.

---

## Honest loss-of-access messaging (Story 1.5-web)

**Public help URL:** `/ayuda/sin-recuperacion`

Spanish-only copy lives in `web/src/locales/es.json` under `auth.help.*` and `auth.http.*` (rate limiting). There is **no** API or contract change for this story.

### Behaviour

- **First visit** (`RegisterScreen`): tertiary link *“¿Olvidaste tu contraseña?”* opens the help screen (also available when `userId` is missing after a dead refresh cookie — same registration entry).
- **Returning user** (`ReAuthScreen`): the same help link is always visible so users can read honest limits or clear local identity from `/ayuda/sin-recuperacion` without waiting on failed attempts.
- **429 Too Many Requests:** `lib/errors.ts → resolveApiErrorMessage()` maps known JSON `code` values (`RATE_LIMITED`, `TOO_MANY_REQUESTS`) and falls back to a calm locale string when the body is empty or unrecognized.

Register and re-auth handlers should use **`resolveApiErrorMessage(err)`** (not only `getSpanishErrorMessage(code)`) so HTTP status is respected.

### Manual verification (AC #8 — Story 1.5-web)

1. From `/`, open the loss-of-access link → help content loads without logging in.
2. On `/session-expired`, confirm the *”¿Olvidaste tu contraseña?”* link is visible before any failed attempt and opens the help page.
3. Open `/ayuda/sin-recuperacion` directly and reload → page still renders (deep link).
4. Skim copy for harsh “you failed” framing — should read factual and neutral.

---

## Shell, design tokens, PWA baseline, and tracker-free bundle (Story 1.6-web)

### Design system

Tokens are declared in `web/src/index.css` via Tailwind v4 `@theme inline` blocks. Direction 1 palette (calm slate + teal) maps to semantic roles: `--primary`, `--accent`, `--muted`, etc. Feature code should use Tailwind semantic classes (`text-primary`, `bg-accent`) — not raw hex or oklch literals.

### UI components

Thin Radix-backed wrappers live in `web/src/components/ui/`. Feature code imports from `@/components/ui/*` — **never** directly from `@radix-ui/react-*` except inside that folder.

| Component | Radix primitive | Notes |
|---|---|---|
| `Button` | `@radix-ui/react-slot` (`asChild`) | `variant`: `primary` \| `secondary` \| `ghost`; min 44×44px touch target |
| `Input` | none | Styled `<input>` wrapper |
| `Label` | `@radix-ui/react-label` | Accessible label with correct `htmlFor` binding |
| `Dialog` | `@radix-ui/react-dialog` | Focus-trap + restore per Radix defaults |
| `Sheet` | `@radix-ui/react-dialog` | Bottom-slide variant; `pb-safe` for home-indicator clearance |

### AppShell

`web/src/app/AppShell.tsx` wraps all authenticated routes. It provides:

- A sticky `<header>` with the app title from `locales/es.json`
- A `<main>` landmark
- Centered column capped at `max-w-md` (~28rem) — phone-shaped on wide viewports (UX-DR1)
- `min-h-screen-safe` (100dvh with 100vh fallback) and `pt-safe` / `pb-safe` for safe-area insets

### PWA

- `vite-plugin-pwa` with `registerType: 'prompt'` — users are prompted before any SW update applies, avoiding silent mid-session reloads.
- Workbox precaches build assets (`**/*.{js,css,html,ico,png,svg,woff2}`); **no runtime caching rules** — all API calls always hit the network.
- `navigateFallback: null` — no offline HTML shell (Epic 6 covers the offline queue).
- Icons in `web/public/icons/` (192×192, 512×512). Replace placeholders with production artwork before shipping.

### Tracker audit

Production dependency tree contains **no advertising or behavioral analytics packages**. `workbox-google-analytics` appears as a transitive dep of `workbox-build` (host-only build tool) — it is never injected into the service worker and does not run client-side.

### Manual verification checklist (AC #11)

- [ ] **375px + 320px layout:** Resize browser to 375px and 320px — shell column centers, primary CTA not clipped.
- [ ] **PWA install:** On Chrome Android, open app → browser menu → "Install app". On Safari iOS → Share → Add to Home Screen. Confirm install prompt appears (requires a valid manifest + icons + HTTPS or localhost).
- [ ] **Manifest sanity:** DevTools → Application → Manifest — no missing-icon warnings.
- [ ] **Tracker check:** `npm ls --all | grep -iE "analytics|gtm|hotjar|segment|pixel"` — no matches in runtime deps.
- [ ] **Safe-area padding:** On a notched device / simulator, confirm header and bottom actions don't overlap the system chrome.
- [ ] **130% font scale:** In browser accessibility settings, increase font to 130% — CTA buttons on auth + home paths don't clip their labels.

---

## Home group list and empty-state entry points (Story 2.2-web)

### `GET /api/v1/groups`

The home route (`/`) fetches the user's groups on mount and renders either `EmptyHome` or `GroupList`:

- **Loading:** skeleton placeholders are shown while the request is in-flight.
- **Error:** a Spanish retry message with an **"Intentar de nuevo"** action.
- **Empty (`[]`):** `EmptyHome` with two full-width primary CTAs — **"Crear grupo"** (→ `/groups/new`) and **"Unirse a grupo"** (→ `/join`).
- **Non-empty:** `GroupList` with `GroupListItem` rows (→ `/groups/:id`) and a secondary **"Unirse a otro grupo"** affordance below the list.

### Manual verification (AC #4)

1. Authenticated user with no groups sees `EmptyHome` with two primary buttons.
2. Tapping **"Crear grupo"** navigates to `/groups/new`.
3. Authenticated user with at least one group sees `GroupList` with group names.
4. Tapping a `GroupListItem` navigates to `/groups/:id`.
5. The secondary **"Unirse a otro grupo"** affordance is visible when groups exist.

---

## Shareable invite link — `InviteShareActions` (Story 2.3-web)

An approved group member can copy a shareable invite link directly from the group hub.

### Manual verification checklist (AC #6)

- [ ] **(a) Invite button visible:** Log in as an approved member → open any group (`/groups/:id`) → the **"Copiar enlace"** button is visible in the invite section.
- [ ] **(b) Copy to clipboard:** Tap **"Copiar enlace"** → open any text field and paste → the pasted text reads `http://localhost:5173/join/{token}` (token is a UUID or similar string from the API).
- [ ] **(c) Toast confirmation:** After copying, a **"Enlace copiado"** toast appears at the bottom of the screen and disappears automatically (~2.5 s). No manual dismissal needed.
- [ ] **(d) Lazy fetch:** Open group hub → confirm no `POST /api/v1/groups/{id}/invites` request fires on page load (check DevTools Network). The request fires only on the first tap of the button.
- [ ] **(e) Caching:** Tap **"Copiar enlace"** a second time in the same session → confirm only **one** `POST /invites` request was made total (token is reused from first tap).
- [ ] **(f) Fallback sheet (simulate):** In DevTools → Application → Permissions → Clipboard → set to **Blocked**, then tap **"Copiar enlace"** → a bottom sheet opens showing the full invite URL as selectable text with **"Intentar de nuevo"** and **"Cerrar"** buttons.
- [ ] **(g) 403 / 404 redirect still works:** Navigate to a group ID that doesn't exist or you don't belong to → app redirects to home with the Spanish "no access" error message (regression check from 2.1-web).

---

## Join flow — request membership via invite link (Story 2.4-web)

An unauthenticated or authenticated user can paste an invite link at `/join` or open a deep-link `/join/:token` to request membership in a group.

### Manual verification checklist (AC #10)

- [ ] **(a) Paste valid invite URL:** On `/join`, paste a valid invite URL (e.g. `http://localhost:5173/join/<token>`) and tap **"Continuar"** → app navigates to `/join/:token` showing the group name and a display name form.
- [ ] **(b) Submit display name:** On `/join/:token`, enter display name "Ana" → tap **"Solicitar unirse"** → see **"Solicitud enviada"** pending view with group name and **"Ir al inicio"** link.
- [ ] **(c) Invalid URL in paste field:** On `/join`, paste an invalid URL (e.g. `https://example.com/foo`) → tap **"Continuar"** → see `"Enlace no válido. Pega el enlace completo."` error under the field; no navigation occurs.
- [ ] **(d) Already-approved member:** Open `/join/:token` as a user already approved in the group → submit → see **"Ya eres miembro de este grupo."** and a **"Ir al grupo"** button that navigates to `/groups/:groupId`.
- [ ] **(e) Invalid token:** Open `/join/badtoken` → see **"Enlace no válido o expirado."** with **"Ir al inicio"** link; no infinite spinner.
- [ ] **(f) Display name taken:** On `/join/:token`, enter a display name already used by another member (e.g. "Ana") → tap **"Solicitar unirse"** → see inline **"Ese nombre ya está en uso en este grupo. Elige otro."** error; form stays visible; user can edit and retry.
