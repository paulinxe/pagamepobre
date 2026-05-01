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
