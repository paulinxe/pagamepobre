# Story 1.2-web: First-visit password registration UI (client-side)

Status: ready-for-dev

<!-- Note: Validation is optional. Run validate-create-story for quality check before dev-story. -->

## Story

As a new visitor on mobile,
I want to enter a password on the first-visit screen and have the app establish a secure session,
So that I can access the product immediately after (FR1, FR2; **consumer of 1.2-api**).

## Acceptance Criteria

1. **Given** the PWA loads and `localStorage` has no `userId`,
   **When** the app renders the first-visit auth screen with a password input and submit button,
   **Then** the user can enter a plaintext password (form allows copy/paste, accommodates password managers per UX-DR23).

2. **And** when the user submits the form,
   **Then** if the password length is **outside 8–64 characters** (inclusive), the client shows a **Spanish** message from **`web/src/locales/`** (keys for too-short and too-long, or one combined length hint) in the error region and **must not** call the register API;
   **And** when the password length is **8–64** (inclusive),
   **Then** the client calls **`POST ${API_BASE}/api/v1/register`** with `Content-Type: application/json`, request body **`{ "password": "<plaintext>" }`** only (no `userId` in body), **no `Authorization` header**, **no `credentials: 'include'`** (HttpOnly refresh cookie is set by browser on response automatically).

3. **And** on **`201 Created`** response with `{ userId, accessToken }` in the body,
   **Then** the client:
   - Stores **`userId`** in **`localStorage`** (durable across reloads) for later session recovery (Story 1.3).
   - Stores **`accessToken` only in React state / Context (memory)** — **never** in `localStorage` or `sessionStorage` — per [Source: `docs/user-identification.md` — Session transport].
   - Marks the user as **authenticated** locally so the router redirects away from first-visit to the **post-auth home screen** (see AC #7: `/home` with visible **"Home"** placeholder text until Story 1.6 shell).

4. **And** on **`400 Bad Request`** or other **4xx/5xx** response with `{ code, message?, details? }` JSON body (the API **always** returns a machine-readable **`code`** for errors),
   **Then** the client resolves the user-facing copy from **`code`** using **`web/src/lib/errors.ts`** (e.g. `getSpanishErrorMessage(code)`) and shows that **Spanish** string in an error region of the screen — never silently swallow the error. Allow user to **retry** without losing the password field value (UX-DR25 friction guard: "never silently drop password").

5. **And** the UI shows a **loading indicator** while the request is in flight; **disable** the submit button during submission to prevent double-clicks.

6. **And** the first-visit screen shows **Spanish-only strings** from `web/src/locales/` (no hardcoded English). Include labels for: title (e.g., "Crear tu contraseña" or "Configura tu contraseña"), password field, submit button, error region, and loading text per UX spec. **UX-DR12:** The copy and layout must be visually **distinct from returning-user flow** (1.4 will add a separate "Volver a entrar" screen) — avoid confusing the user about whether they're setting up new or re-authenticating.

7. **And** **successful registration** navigates to **`/home`**, a minimal **logged-in home** screen whose primary visible text is **`Home`** (English placeholder heading until shell/i18n in later stories). This is the documented post-auth target for 1.2-web (Story 1.6 may replace layout/copy).

8. **And** the entire flow (password entry → submit → success / error recovery) works on **375px-wide mobile viewport** (minimum safe mobile width per [Source: `architecture.md` — UX-DR16]).

## Tasks / Subtasks

- [ ] **Auth state context** (AC: #3)
  - [ ] Create/extend `web/src/app/providers.tsx` (or equivalent): define `AuthContext` with `userId` (string | null), `accessToken` (string | null), and setters / update function.
  - [ ] `AuthProvider` component wraps the app; stores in-memory access token; reads `userId` from `localStorage` on mount for session recovery (prep for 1.3).
  - [ ] Export hooks: `useAuth()` returning `{ userId, accessToken, setAuth, clearAuth }`.

- [ ] **Error mapping** (AC: #4)
  - [ ] Create **`web/src/lib/errors.ts`** (required): export `getSpanishErrorMessage(code: string): string` that maps every API **`code`** the register flow can return (e.g., `VALIDATION_ERROR`, `REGISTER_USER_ID_NOT_ALLOWED`, generic errors) to **short Spanish strings** — the UI **must** use this for failed responses, not raw server `message`.
  - [ ] Fallback: if `code` is unknown, return a generic "Algo salió mal. Intenta de nuevo." (or similar).

- [ ] **Registration component** (AC: #1, #2, #3, #4, #5, #6)
  - [ ] Create `web/src/features/auth/RegisterScreen.tsx`:
    - Form with **password** input field (`type="password"`, allow paste; enforce policy **`PASSWORD_MIN_LENGTH = 8`**, **`PASSWORD_MAX_LENGTH = 64`** on submit — if invalid, set error copy from **`locales/`** and **return without calling** `register()`).
    - Submit button showing loading state.
    - Error message display region.
    - All labels/buttons/messages from `locales/` (including client-side length validation strings).
  - [ ] Form state management: `useState({ password: "" })` or a reducer.
  - [ ] **On submit:** if `password.length < 8` or `password.length > 64`, show the appropriate Spanish string from the manual translation object and **do not** call the API; otherwise call `register(password)` (see Register API section below). Server remains authoritative for any additional rules on accepted requests.

- [ ] **Register API (HTTP contract)** (AC: #2, #3, #4)
  - [ ] Create `web/src/features/auth/api.ts` (or feature-local):
    - Export function `register(password: string): Promise<{ userId: string, accessToken: string }>`.
    - Make `POST ${API_BASE}/api/v1/register` request with `Content-Type: application/json`, body `{ "password": password }`.
    - **No** `Authorization` header; **no** `credentials: 'include'` (or set to default — browser automatically includes response cookies for the same origin).
    - On success (`201`): return the response body (`{ userId, accessToken }`).
    - On error (`4xx` / `5xx`): parse JSON response; throw error object with `code` and `message` fields (create custom `ApiError` class if needed).
    - On network error: throw with a generic code (e.g., `NETWORK_ERROR`).

- [ ] **Router integration** (AC: #6, #7)
  - [ ] Extend `web/src/app/routes.tsx` (or routing logic):
    - When `userId` is **null** in `AuthContext`: show **first-visit screen** (or redirect to `/register` or `/auth/first-visit`).
    - When `userId` is **not null** and `accessToken` is not null: render authenticated routes; **post-registration redirect target is `/home`** (minimal screen showing **"Home"** per AC #7).
    - On successful registration in 1.2-web: set `userId` and `accessToken` in context, then **`<Navigate to="/home" replace />`** (or equivalent) so the user lands on the home placeholder.

- [ ] **Localization** (AC: #6)
  - [ ] Create/extend `web/src/locales/` with Spanish (e.g., `es.json` or `es/` folder):
    ```json
    {
      "auth": {
        "firstVisit": {
          "title": "Crear tu contraseña",
          "passwordLabel": "Contraseña",
          "submitButton": "Continuar",
          "loading": "Guardando…",
          "errorPasswordTooShort": "La contraseña debe tener al menos 8 caracteres.",
          "errorPasswordTooLong": "La contraseña no puede superar 64 caracteres.",
          "errorGeneric": "No pudimos crear tu cuenta. Intenta de nuevo.",
          "errorValidation": "La contraseña no es válida.",
          "errorNetwork": "Sin conexión. Verifica tu red."
        }
      }
    }
    ```
  - [ ] Use a **manual translation object** (e.g. import `es` from `locales/es.json` or a typed `const es = { ... }` module) and a tiny helper (optional `useTranslation()` hook that returns `t(key)`) — **no** `i18next` / `react-i18next` for this story.

- [ ] **Styling** (AC: #8)
  - [ ] Review **`docs/designs/`** (screenshots) and **read the source** under **`demo/b_O6lihD7EAeX/`** (do not build or run that project) to mirror layout, spacing, and component styling in `RegisterScreen` / auth shell (see Dev Notes — **Visual reference**).
  - [ ] Apply **Tailwind + Radix** components (per Story 1.6 UX baseline, but simple for 1.2-web scope).
  - [ ] Form layout: **centered** on screen, **≥44px** touch targets for button.
  - [ ] Error message: red text / border per product theme (prepare for Direction 1 tokens in 1.6).
  - [ ] Responsive: test on **375px width** (typical mobile) and wider screens; use responsive Tailwind classes as needed.

- [ ] **Environment / config** (AC: #2)
  - [ ] `web/.env.local` (or `.env`) defines `VITE_API_BASE` (e.g., `http://localhost:8080` for dev, `https://api.example.com` for prod).
  - [ ] Use `import.meta.env.VITE_API_BASE` in API module to construct endpoint URL.
  - [ ] `.env.example` documents the variable.

- [ ] **Documentation** (AC: #1–#7)
  - [ ] README: section "First-visit registration (web)" explaining the flow, environment setup, how to run locally.
  - [ ] JSDoc comments on `RegisterScreen` and `register()` function.
  - [ ] Design note: "First-visit vs returning-user distinction prepared (UX-DR12); returning flow is Story 1.4."

## Dev Notes

### Epic 1 cross-story context

- **1.1** delivered Compose stack, Flyway schema, Vite shell, Actuator.
- **1.2-api** (completed before this story) delivered **`POST /api/v1/register`** endpoint.
- **1.2-web** (this story) delivers the **client UI** and **session bootstrap** logic.
- **1.3** will add **silent refresh** logic to `AuthContext` and `http.ts` for session continuity on reload.
- **1.4** will add **returning-user re-auth** to the same endpoint with `{ userId, password }` + uniform failures.

**Dependency:** This story **depends on** 1.2-api being **done** (or at least `ready-for-dev` with API running in Compose for manual testing).

### Architecture compliance (must follow)

- **Client architecture:** [Source: `architecture.md` — Frontend architecture] — Vite PWA, React, TypeScript, **minimal external dependencies** (no React Query for simple auth bootstrap).
- **HTTP layer:** `fetch` (no axios/superagent yet); Bearer will be added in 1.3 via **`web/src/lib/http.ts`**. For 1.2-web, use direct `fetch` in feature `api.ts`.
- **State management:** **React Context** for auth (`AuthContext` in `app/providers.tsx`); no Redux / Zustand in v1.
- **Session transport:** [Source: `docs/user-identification.md` — Session transport] — `accessToken` **in memory only**, `userId` in localStorage, refresh cookie **HttpOnly** (set by server, managed by browser).
- **i18n:** Spanish-only v1 (FR21); strings in `locales/`.
- **Mobile-first:** [Source: `architecture.md` — UX-DR16] — test on **375px width** and up.

### UX alignment

- **UX-DR12:** First-visit copy must be visually and textually **distinct** from returning-user (Story 1.4). Use title like **"Crear tu contraseña"** for first visit (new identity) vs **"Volver a entrar"** for returning (existing identity).
- **UX-DR23 (Friction guards):** If registration fails, show **one Spanish error** message + retry button; **never silently drop** the password input value (user can retry).
- **UX-DR25 (Password field UX):** Allow paste from password managers. For 1.2-web, **client gates** the API with length **8–64**; optional `maxLength={64}` on the input is acceptable to avoid useless over-typing. Server still validates accepted requests.

### Visual reference (copy UI from repo assets)

Before implementing layout, spacing, typography, and component styling in `web/`, review:

- **`docs/designs/`** — static **screenshots** of the intended look for product screens (reference for visual parity).
- **`demo/b_O6lihD7EAeX/`** — a **Next.js + React** project where those designs are implemented as components and pages. **Scan the source only** (read TSX/CSS/Tailwind in that folder); **do not** install dependencies, **build**, or **run** the demo (`npm install` / `npm run dev` / etc. are out of scope for this story). **Port patterns** you infer from the code (Tailwind utility choices, structure, Radix-style primitives where applicable) into the **Vite PWA** under `web/` — reuse look-and-feel, not the Next.js app shell or routing.

**Scope note:** This story still owns **Spanish copy** and **first-visit-specific** behavior per AC; align **visual language** with the demo/screenshots where a close screen exists, and otherwise match tokens, radii, and mobile layout from the same sources.

### Library and framework requirements

| Area | Requirement |
|------|----------------|
| **Routing** | `react-router-dom` v6+ (already scaffold dependency from Vite PWA). |
| **State** | React Context + `useState` / `useReducer` (no external state library in v1). |
| **i18n** | **Manual** translation object from `locales/` (optional thin `t(key)` helper); **no** i18next in 1.2-web. |
| **UI components** | Tailwind CSS (from PWA scaffold) + Radix UI wrappers (prepared in 1.6; for 1.2-web, use simple HTML + Tailwind styling). |
| **Testing** | **Manual browser verification only** for this story (no automated PWA test tasks). |
| **HTTP** | Native `fetch` for 1.2-web; centralized `http.ts` wrapper added in Story 1.3. |

### File structure requirements (target layout)

Per [Source: `architecture.md` — Complete project directory structure] with web feature organization:

```
web/
├── src/
│   ├── main.tsx
│   ├── index.css
│   ├── app/
│   │   ├── providers.tsx           # AuthProvider, AuthContext
│   │   └── routes.tsx              # first-visit guard, redirect logic
│   ├── features/
│   │   └── auth/
│   │       ├── RegisterScreen.tsx
│   │       └── api.ts              # register() function
│   ├── lib/
│   │   └── errors.ts               # getSpanishErrorMessage()
│   ├── locales/
│   │   └── es.json
│   └── ...
├── .env.example
├── vite.config.ts
├── tsconfig.json
└── ...
```

### Testing requirements

- **Automated tests:** out of scope for 1.2-web in this story; rely on **manual** checks below.
- **Manual:** Run Compose (`docker compose up`), open `http://localhost:3000` (or dev port), verify client validation (e.g. `<8` and `>64` char passwords show Spanish errors and **no** network call to register), then valid password → submit → `userId` in `localStorage`, `accessToken` in context, URL **`/home`**, screen shows **"Home"**.

### Previous story intelligence (Stories 1.1 & 1.2-api)

- **Compose running:** 1.2-web assumes `docker compose up` has `api` service on `http://localhost:8080` (or as configured in `.env`).
- **API response:** 1.2-api guarantees `201 Created`, `{ userId, accessToken }`, and `Set-Cookie` header for refresh.
- **No Testcontainers needed on web side:** API is tested separately in **1.2-api functional (endpoint) tests**.

### Git intelligence

No git history assumed; keep `.env.local` and `.env` untracked. Use conventional commits (e.g., `feat(auth): first-visit registration screen`).

### Latest technical information

- **Vite PWA:** [vite-plugin-pwa documentation](https://vite-plugin-pwa.netlify.app/) — for 1.2-web scope, just ensure the config from 1.1 scaffold is unchanged; offline/service worker depth is Epic 6.
- **React Router v6:** Use `<Navigate>` and route guards for conditional rendering based on `userId`.
- **Tailwind on mobile:** [Tailwind responsive docs](https://tailwindcss.com/docs/responsive-design) — prefix with `sm:`, `md:` etc.; mobile-first is default.

### Project context reference

No `project-context.md` present at story generation time.

## Dev Agent Record

### Agent Model Used

Unspecified — fill when implementing.

### Debug Log References

### Completion Notes List

### File List

## Story context generation

Ultimate context engine analysis completed — comprehensive developer guide created.
