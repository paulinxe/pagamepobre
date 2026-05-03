# Story 1.6: Spanish mobile shell, design tokens, PWA baseline, and tracker-free bundle

Status: done



## Split note

- **No `1-6-api-*` ticket:** Acceptance criteria are **web + build config** (Tailwind/Radix shell, `manifest`, `vite-plugin-pwa`, dependency hygiene). **Do not** add API endpoints, Flyway, or API contract documentation changes here. **nginx MIME/cache** notes for PWA assets may live in **README** or `deploy/nginx` examples if already present from 1.1 — only touch them when wiring matches reality.

## Story

As a user on a supported mobile browser,
I want a calm **Spanish** mobile layout I can **install as a PWA** without third-party trackers,
So that the shell matches product posture (**FR21**, **FR22**, **FR24**) and later features plug into one design system (**UX-DR1**, **UX-DR13**, **UX-DR15**, **UX-DR18**, **UX-DR19**; responsive/safe-area **UX-DR16**).

[Source: `_bmad-output/planning-artifacts/epics.md` — Story 1.6; `architecture.md` — Frontend architecture; `ux-design-specification.md` — Design System + Consistency Patterns.]

## Acceptance Criteria

1. **Given** the web app entry URL,
  **When** the shell loads on a **375px-wide** viewport (and is checked at **320px** per UX matrix),
   **Then** **Tailwind CSS** is integrated with Vite; **Direction 1** ("calm slate + teal") **design tokens** (color ramp, radii, spacing, semantic states for success/warn/error, typography scale) are centralized in `**tailwind.config`** (or `tailwind.config.ts`) — not scattered as raw hex across features.
2. **And** **Radix UI** primitives are composed into **thin in-repo wrappers** under `**web/src/components/ui/`** (e.g. `Button`, `Dialog` / `Sheet` stubs sufficient for current auth flows). **Rule:** feature code imports from `**@/components/ui/*`** (or project alias), **not** from `@radix-ui/react-*` directly except inside the wrapper folder — [Source: `ux-design-specification.md` — UX-DR1; `epics.md` — Additional Requirements / UX Design Requirements].
3. **And** **layout width:** on viewports wider than the phone target, main app content sits in a **centered column** capped near `**max-w-md` (~28rem)** with neutral page margins so the product stays **phone-shaped** on tablet/desktop — [Source: `ux-design-specification.md` — Wide viewports; **UX-DR1** max-width note].
4. **And** **touch & hierarchy:** primary actions use **≥44×44px** effective touch targets; **button hierarchy** follows **UX-DR13** (one primary per view / sticky region where applicable). Sticky footers and full-bleed sheets respect `**env(safe-area-inset-*)`**; full-height overlays prefer `**100dvh**` with a documented `**100vh` fallback** for older WebKit — [Source: **UX-DR16**].
5. **And** **PWA baseline:** `**vite-plugin-pwa`** (already implied by 1.1 scaffold) registers a **service worker** with a **minimal, safe** strategy: precache **build static assets**; **do not** cache authenticated API JSON or invent aggressive HTML caching that fights auth flows. **Offline depth / sync queue** is **Epic 6** — this story only establishes a **non-destructive** SW baseline — [Source: `epics.md` — Story 1.6 AC + FR Coverage **FR22**; **FR23** deferred].
6. **And** `**manifest`** (via plugin config or `public/manifest.webmanifest`) exposes **Spanish-oriented** `name` / `short_name`, theme/background colors aligned with Direction 1, `**display: standalone` or `minimal-ui`** (choose one and document), `**start_url**`, and required **icons** under `**web/public/icons/`** (192/512 or spec-appropriate set). Icons must exist so install prompts are not broken.
7. **And** **tracker-free bundle (FR24):** the production dependency tree introduces **no** third-party **advertising** or **behavioral analytics** scripts (e.g. no Google Tag Manager, GA4 snippet, Facebook Pixel, Hotjar, Segment, FullStory). **Any new `npm` dependency** in this story must include a **one-line justification** in the PR description (architecture enforcement: avoid dependency creep).
8. **And** **shell chrome & `/home`:** replace the temporary **English "Home"** placeholder from **1.2-web** with an `**AppShell`** (or equivalent) that provides `**header` / `main**` landmarks, Spanish chrome strings from `**web/src/locales/**` (e.g. app title, nav labels if present), and a sensible default **focus-visible** ring style — [Source: **UX-DR15**; **UX-DR19** Spanish-only visible strings].
9. **And** **motion:** global respect for `**prefers-reduced-motion`** for non-essential transitions; default transition durations **≤200ms** where motion is used — [Source: **UX-DR18**].
10. **And** **Accessibility smoke:** visible focus rings on interactive controls; no `outline-none` without replacement; Radix dialogs/sheets (when used) preserve **focus trap / restore** per Radix defaults — [Source: **UX-DR15**].
11. **And** **Manual verification checklist** (document in **README** web section or story completion notes): (a) 375 + 320 layout; (b) installability / manifest sanity in Chrome Android + Safari iOS (best effort); (c) `npm ls` / bundle review shows no known tracker packages; (d) safe-area padding visible on a notched device or simulator; (e) **~130%** system font on one auth + home path does not clip primary CTAs (**NFR-A1** spirit).

## Tasks / Subtasks

- [x] **Tailwind + tokens** (AC: #1, #3, #4, #9)
  - [x] Add/extend `tailwind.config` with Direction 1 palette, spacing, radii, `fontFamily`, `maxWidth` for shell column, `minHeight` utilities for `dvh` pattern if needed.
  - [x] Ensure `content` globs cover `web/src/**/*.{ts,tsx}`.
  - [x] Base styles: `prefers-reduced-motion` media query in global CSS entry.
- [x] **Radix wrappers** (AC: #2, #10)
  - [x] Create `web/src/components/ui/` primitives used by **auth** (Button, Input/Label, optional Dialog or Sheet wrapper).
  - [x] Re-export patterns consistent with 1.2–1.5 screens — migrate existing raw HTML buttons/inputs where trivial without large refactors.
- [x] **`AppShell` + `/home`** (AC: #3, #8)
  - [x] Add `web/src/app/AppShell.tsx` (or `layout/`) wrapping authenticated routes: centered column, `main` landmark, optional `header` with app name from locales.
  - [x] Update router so post-auth routes render inside shell; remove English-only **"Home"** placeholder heading in favor of Spanish + design tokens.
- [x] **Locales** (AC: #8)
  - [x] Add keys for shell chrome (`shell.title`, navigation placeholders, etc.); keep **Spanish-only** user-visible strings (**UX-DR19**).
- [x] **PWA** (AC: #5, #6)
  - [x] Configure `vite-plugin-pwa` in `vite.config.ts`: manifest fields, icon paths, **devOptions** only if useful (document).
  - [x] SW runtime caching: **precache** build assets; **Network-only** or no runtime rule for `/api/`** (align with `API_BASE` — API may be another origin in dev; avoid caching cross-origin credentialed responses incorrectly).
- [x] **Tracker audit** (AC: #7)
  - [x] Run `npm ls --all` (or `pnpm`) and scan `index.html` / entry for script tags; confirm no analytics hosts.
  - [x] If a dependency is ambiguous, replace or document risk in PR.
- [x] **README** (AC: #11)
  - [x] Short subsection: PWA install notes, manifest, safe-area, manual checks.

## Dev Notes

### Dependencies

- **Builds on** **1.1** (Vite PWA scaffold), **1.2-web–1.5-web** (routes, auth, locales, errors). **Refactors** auth/home UI to consume **tokens + wrappers** without changing **auth semantics** (still `fetch` + Context per architecture).

### Architecture compliance

- **Web feature folders** unchanged: `web/src/features/*` for domain; `**web/src/app/`** for router/providers/shell; `**web/src/lib/**` for helpers — [Source: `architecture.md` — Structure patterns].
- **No React Query / SWR**; **no** new global client state library — [Source: `architecture.md` — Frontend architecture].
- **New npm deps:** justify in PR (Radix/Tailwind already implied by UX — if scaffold omitted them, adding them here is the story).

### UX references

- **Direction 1** + tokens — **UX-DR1**.
- **Button hierarchy** — **UX-DR13**.
- **Responsive / safe-area / dvh** — **UX-DR16**.
- **Motion** — **UX-DR18**.
- **Spanish + locales** — **UX-DR19**.
- **Icons:** "pick **one** small set" — [Source: `ux-design-specification.md` — Implementation Approach]; reuse or add **Lucide-style tree-shaken** icons **only** if already aligned with demo reference in earlier stories.

### Previous story intelligence

- **1.2-web** explicitly deferred polished shell to **Story 1.6** (`/home` showed **"Home"** in English) — **replace** that debt here with Spanish + `AppShell`.
- **1.5-web** added public routes and `**aria-live`** patterns — **do not** regress permit-all help routes when wrapping layouts.
- Reuse `**web/src/locales/`** manual object / tiny `t()` pattern from prior web stories; **do not** introduce **i18next** unless a later ADR says so.

### Git intelligence (recent patterns)

- Commits follow `**1-x-web`** slices; this story is expected to be a **focused** `web/` + config diff.

### Latest technical specifics (guardrails)

- `**vite-plugin-pwa`:** prefer `**registerType: 'prompt'`** or project-default from scaffold so SW updates do not surprise users mid-session; document choice.
- **Workbox:** keep **runtime cache** empty or API-exempt; precacheRevisioned assets only.
- **Tailwind v4 vs v3:** match **whatever the 1.1 scaffold generated** — do not upgrade major Tailwind in this story unless required for Radix integration (avoid scope creep).

### Project structure notes

- Target paths match `**architecture.md`** tree (`web/src/components/ui/`, `public/icons/`). If the repo is still docs-only, implement against that tree when `**web/**` lands from 1.1.

### References

- [Source: `_bmad-output/planning-artifacts/epics.md` — Epic 1 Story 1.6]
- [Source: `_bmad-output/planning-artifacts/architecture.md` — Frontend architecture, Project structure, FR21–FR24 mapping]
- [Source: `_bmad-output/planning-artifacts/ux-design-specification.md` — Design System Foundation, UX Consistency Patterns, Responsive & Accessibility]
- [Source: `_bmad-output/planning-artifacts/prd.md` — Spanish UI, no PWA trackers]

## Dev Agent Record

### Agent Model Used

claude-sonnet-4-6

### Debug Log References

- Tailwind v4 uses CSS `@theme inline` blocks (not `tailwind.config.ts`) — tokens centralized in `index.css`.
- `workbox-google-analytics@7.4.0` is a transitive dep of `workbox-build` (host build tool only); it is never injected into the SW because `runtimeCaching: []` — not a tracker.
- 4 high-severity audit findings are all in dev/build toolchain (`vite-plugin-pwa`, `workbox-build`, `serialize-javascript`, `rollup/plugin-terser`) — not runtime dependencies.
- PWA icons `web/public/icons/pwa-192x192.png` and `web/public/icons/pwa-512x512.png` are transparent placeholders — replace with production artwork before shipping.

### Completion Notes List

- **Tailwind + tokens**: Direction 1 palette already established in `index.css` via `@theme inline`. Added `prefers-reduced-motion` global reset, `focus-visible` ring on `:focus-visible`, and `pb-safe` / `pt-safe` / `h-screen-safe` / `min-h-screen-safe` utilities using `env(safe-area-inset-*)` and `100dvh` with `100vh` fallback (AC #1, #4, #9).
- **Radix wrappers**: Created `Button` (`@radix-ui/react-slot`), `Input`, `Label` (`@radix-ui/react-label`), `Dialog` + `Sheet` (`@radix-ui/react-dialog`) in `web/src/components/ui/`. Auth screens (`RegisterScreen`, `ReAuthScreen`, `LossOfAccessHelpScreen`) migrated to import from `@/components/ui` (AC #2, #10).
- **AppShell**: `web/src/app/AppShell.tsx` provides sticky `<header>` + `<main>` landmarks, centered `max-w-md` column, safe-area padding. `/home` route replaced English "Home" with AppShell + Spanish `shell.homeWelcome` locale key (AC #3, #8).
- **Locales**: Added `shell.title`, `shell.subtitle`, `shell.homeWelcome` to `es.json` (AC #8, UX-DR19).
- **PWA**: Manifest updated with `lang: 'es'`, 192/512 icon entries pointing to `web/public/icons/`. `registerType: 'prompt'` documented. `runtimeCaching: []` — no API caching (AC #5, #6).
- **Tracker audit**: No advertising/analytics runtime deps. `workbox-google-analytics` is host-only build dep, never client-bundled (AC #7).
- **README**: Added Story 1.6 manual verification checklist, design system reference, PWA notes (AC #11).
- Build passes: `tsc -b && vite build` — clean, 97 modules, SW generated, no errors.

### New npm dependencies added (justifications)

| Package | Justification |
|---|---|
| `@radix-ui/react-label` | Accessible label primitive with correct `htmlFor` association; zero-JS output when not clicked |
| `@radix-ui/react-slot` | Enables `asChild` composition on `Button` without duplicating DOM nodes |
| `@radix-ui/react-dialog` | Focus-trap + restore for Dialog/Sheet overlays per UX-DR15; avoids hand-rolling ARIA |

### File List

- `web/src/index.css` — added `prefers-reduced-motion` reset, `focus-visible` ring, safe-area + dvh utilities
- `web/src/components/ui/Button.tsx` — new
- `web/src/components/ui/Input.tsx` — new
- `web/src/components/ui/Label.tsx` — new
- `web/src/components/ui/Dialog.tsx` — new
- `web/src/components/ui/Sheet.tsx` — new
- `web/src/components/ui/index.ts` — new
- `web/src/app/AppShell.tsx` — new
- `web/src/app/routes.tsx` — HomeScreen replaced with AppShell; imports updated
- `web/src/features/auth/RegisterScreen.tsx` — migrated to Button/Input/Label wrappers
- `web/src/features/auth/ReAuthScreen.tsx` — migrated to Button/Input/Label wrappers
- `web/src/features/auth/LossOfAccessHelpScreen.tsx` — migrated to Button wrapper
- `web/src/locales/es.json` — added `shell.*` keys
- `web/vite.config.ts` — manifest `lang`, icon entries updated
- `web/public/icons/pwa-192x192.png` — new (transparent placeholder)
- `web/public/icons/pwa-512x512.png` — new (transparent placeholder)
- `web/package.json` — added Radix UI deps
- `web/package-lock.json` — updated
- `web/README.md` — Story 1.6 section added

## Change Log

- 2026-05-03: Story 1.6 implemented — AppShell, Radix UI wrappers, PWA icons, design token utilities, tracker audit, README.

## Story context generation

Epic 1 Story 1.6 — **web + PWA config**; `ready-for-dev`. Ultimate context engine analysis completed — comprehensive developer guide created.
