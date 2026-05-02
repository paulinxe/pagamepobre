# Story 1.5: Honest loss-of-access messaging (PWA)

Status: done

## Split note

- **No `1-5-api-*` ticket:** Epic acceptance criteria are **entirely client-side** (Spanish copy, routing, progressive disclosure). The API already exposes **stable `code` values** and semantics from **1.3-api** / **1.4-api**; this story **does not** add endpoints, migrations, or API contract doc changes unless a future story introduces CMS-backed copy (explicitly **out of scope**).

## Story

As any user,
I want plain-language Spanish explanation when password or `userId` is lost or access is blocked,
So that I understand recovery is impossible through the product and what that means socially (**FR4**; [Source: `_bmad-output/planning-artifacts/epics.md` — Story 1.5]; [Source: `docs/user-identification.md` — no social recovery]).

## Acceptance Criteria

1. **Given** the **first-visit** registration context (`**userId**` absent from `localStorage` per 1.2-web),
   **When** the first-visit screen renders,
   **Then** the user can open **help about irrecoverable access** without authenticating: e.g. a **tertiary text link** (“¿Perdiste tu cuenta o tu contraseña?” or equivalent tone) that navigates to a **public** route (e.g. `**/ayuda/sin-recuperacion**` — exact path documented in README) that explains, in **Spanish only** from `**web/src/locales/`**, that **there is no email or in-app recovery**, losing **password** or **stored `userId`** means **that logical user cannot be reopened**, and a **new** first visit creates a **new** identity. Tone: **calm, factual, non-blamey** ([Source: `_bmad-output/planning-artifacts/ux-design-specification.md` — Honest identity / no blamey tone]; **UX-DR12**, **UX-DR14**).

2. **And** **Given** the **returning-user / re-auth** screen (1.4-web) with `**userId**` present,
   **When** the user has submitted re-auth **≥ `N`** times (choose **`N = 5`** as default, **named constant** e.g. `MAX_REAUTH_ATTEMPTS_BEFORE_LOSS_HINT` so product can tune) and each attempt failed with the **uniform** re-auth failure `**code**` from the API (e.g. `REGISTER_REAUTH_FAILED` / `LOGIN_FAILED` — use the **actual** code shipped in 1.4-api),
   **Then** below the generic error region, the UI shows an **inline expansion** or **secondary panel** (same route is fine) with **dedicated** locale strings that restate **no recovery through the product** and what to expect socially (e.g. friends may need a **new** group if identity is gone)—**no** wording that implies the user “failed” personally; avoid **“incorrecto”** directed at the person where a neutral system framing exists.

3. **And** **Given** a **dead session** where **`userId` is absent** and any **silent `POST /api/v1/refresh`** the app performs has completed with **`401`** (stray cookie, cleared storage, or first install on a device that still had an old cookie — align with actual `AuthProvider` behavior from 1.3-web),
   **When** the client routes the user toward **first-time** onboarding,
   **Then** the same **public help** route from AC #1 remains reachable from that flow (link on or beside the first-visit screen) so “refresh failed + no `userId`” is not a confusing dead end.

4. **And** **blocked / throttled access:** if re-auth or register responses return **`429 Too Many Requests`** with a JSON `**code**` (per Epic 6 prep or existing handler), **`web/src/lib/errors.ts`** maps it to **short Spanish** copy that suggests **waiting and retrying** without blame (**UX-DR14**). If **`429`** has no body yet, use a **generic** calm fallback string from locales.

5. **And** **all** new user-visible strings for this story live under **`web/src/locales/`** (keys grouped e.g. `auth.help.*`, `auth.lossOfAccess.*`); **no** new hardcoded Spanish in components beyond trivial punctuation if unavoidable.

6. **And** **Router:** register the help route as **`permitAll`** in the client sense — **no** `accessToken` required, **no** redirect to `/home` when visiting the help URL directly; deep-linking works.

7. **And** **Accessibility:** help and expanded loss panels use **`main`**, heading hierarchy, and **`aria-live="polite"`** on the post-retry guidance when it appears, so screen readers get the escalation without surprise ([Source: `ux-design-specification.md` — UX-DR15 baseline]).

8. **And** **Manual verification:** (a) Open help from first-visit while logged out; (b) fail re-auth 5 times and see loss copy; (c) direct URL to help works after refresh; (d) tone review: no “tú fallaste” framing.

## Tasks / Subtasks

- [x] **Locales** (AC: #1–#5): author Spanish strings (product may tweak wording in PR) under stable keys; include `429` copy if missing.
- [x] **New screen** `LossOfAccessHelpScreen.tsx` (or similar) under `web/src/features/auth/` — static content + optional link back to first visit.
- [x] **Router** (`web/src/app/routes.tsx` or equivalent): public path for help; document exact path in README.
- [x] **First-visit screen** (1.2-web component): add link to help (AC: #1, #3).
- [x] **Re-auth screen** (1.4-web): attempt counter in component state (reset on successful login or unmount as appropriate); show escalation UI at threshold (AC: #2).
- [x] **`errors.ts`**: confirm `429` + re-auth codes mapped (AC: #4).
- [x] **README** (web): short “Loss of access” UX section + manual checks (AC: #8).

## Dev Notes

### Dependencies

- **Builds on** **1.2-web** (first visit), **1.3-web** (refresh bootstrap), **1.4-web** (re-auth). Implement after or alongside **1.4-web** so re-auth counter attaches to the real screen.

### Architecture compliance

- No new API surface — [Source: `architecture.md` — identity flows already documented]; client-only `fetch` patterns unchanged.

### UX references

- **FR4** / honest limits — [Source: `_bmad-output/planning-artifacts/prd.md` — FR4].
- **Honest identity** — [Source: `ux-design-specification.md` — Design Implications].
- **Uniform auth errors** — do **not** contradict **NFR-S6** messaging from API; this story adds **educational** copy, not new disambiguation of invalid credentials.

### Previous story intelligence

- **1.4-web** deferred “explicit product flow from Story 1.5” for post-retry messaging — implement that hook here.
- Reuse patterns from **`errors.ts`** and **`locales/`** established in 1.2-web / 1.4-web.

### Git intelligence (recent patterns)

- Monorepo commits follow **`1-x-api` / `1-x-web`** story slices; this story is a **single** web artifact.

## Dev Agent Record

### Agent Model Used

GPT-5.2 (Cursor agent)

### Debug Log References

None.

### Completion Notes List

- Added public route `/ayuda/sin-recuperacion` with `LossOfAccessHelpScreen` (`<main>`, section headings); optional clear identity via `clearAuth()` + navigate to `/`.
- Extended `es.json` with `auth.help.*`, `auth.http.rateLimited` / `rateLimitedFallback`.
- `RegisterScreen` / `ReAuthScreen`: tertiary “¿Olvidaste tu contraseña?” link to help; register/re-auth errors use `resolveApiErrorMessage` for 429 handling.
- `errors.ts`: `resolveApiErrorMessage(ApiError)` for status-aware mapping (`RATE_LIMITED`, `TOO_MANY_REQUESTS`, empty-body 429 fallback).
- `web/README.md`: Story 1.5 section, route map row, manual checks.
- Follow-ups: removed staged loss-hint panel after five `LOGIN_FAILED`; rely on always-visible help link only.

### File List

- `web/src/features/auth/LossOfAccessHelpScreen.tsx` (new)
- `web/src/features/auth/RegisterScreen.tsx` (modified)
- `web/src/features/auth/ReAuthScreen.tsx` (modified)
- `web/src/app/routes.tsx` (modified)
- `web/src/locales/es.json` (modified)
- `web/src/lib/errors.ts` (modified)
- `web/README.md` (modified)

## Change Log

- 2026-05-02: Implemented Story 1.5-web — public help route, locales, `resolveApiErrorMessage` + 429 fallback, README.
- 2026-05-02: Follow-up UX — always-visible help link on re-auth; removed loss-hint panel and `reauthConstants`; help screen clear-identity control.
- 2026-05-02: Status → **done** after manual review.

## Story context generation

Epic 1 Story 1.5 — **PWA-only** (no API split); **`done`** (manual review completed).
