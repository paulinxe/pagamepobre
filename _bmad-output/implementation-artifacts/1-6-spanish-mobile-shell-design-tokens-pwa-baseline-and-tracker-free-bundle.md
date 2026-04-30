# Story 1.6: Spanish mobile shell, design tokens, PWA baseline, and tracker-free bundle

Status: ready-for-dev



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
   **Then** **Tailwind CSS** is integrated with Vite; **Direction 1** (“calm slate + teal”) **design tokens** (color ramp, radii, spacing, semantic states for success/warn/error, typography scale) are centralized in `**tailwind.config`** (or `tailwind.config.ts`) — not scattered as raw hex across features.
2. **And** **Radix UI** primitives are composed into **thin in-repo wrappers** under `**web/src/components/ui/`** (e.g. `Button`, `Dialog` / `Sheet` stubs sufficient for current auth flows). **Rule:** feature code imports from `**@/components/ui/*`** (or project alias), **not** from `@radix-ui/react-*` directly except inside the wrapper folder — [Source: `ux-design-specification.md` — UX-DR1; `epics.md` — Additional Requirements / UX Design Requirements].
3. **And** **layout width:** on viewports wider than the phone target, main app content sits in a **centered column** capped near `**max-w-md` (~28rem)** with neutral page margins so the product stays **phone-shaped** on tablet/desktop — [Source: `ux-design-specification.md` — Wide viewports; **UX-DR1** max-width note].
4. **And** **touch & hierarchy:** primary actions use **≥44×44px** effective touch targets; **button hierarchy** follows **UX-DR13** (one primary per view / sticky region where applicable). Sticky footers and full-bleed sheets respect `**env(safe-area-inset-*)`**; full-height overlays prefer `**100dvh**` with a documented `**100vh` fallback** for older WebKit — [Source: **UX-DR16**].
5. **And** **PWA baseline:** `**vite-plugin-pwa`** (already implied by 1.1 scaffold) registers a **service worker** with a **minimal, safe** strategy: precache **build static assets**; **do not** cache authenticated API JSON or invent aggressive HTML caching that fights auth flows. **Offline depth / sync queue** is **Epic 6** — this story only establishes a **non-destructive** SW baseline — [Source: `epics.md` — Story 1.6 AC + FR Coverage **FR22**; **FR23** deferred].
6. **And** `**manifest`** (via plugin config or `public/manifest.webmanifest`) exposes **Spanish-oriented** `name` / `short_name`, theme/background colors aligned with Direction 1, `**display: standalone` or `minimal-ui`** (choose one and document), `**start_url**`, and required **icons** under `**web/public/icons/`** (192/512 or spec-appropriate set). Icons must exist so install prompts are not broken.
7. **And** **tracker-free bundle (FR24):** the production dependency tree introduces **no** third-party **advertising** or **behavioral analytics** scripts (e.g. no Google Tag Manager, GA4 snippet, Facebook Pixel, Hotjar, Segment, FullStory). **Any new `npm` dependency** in this story must include a **one-line justification** in the PR description (architecture enforcement: avoid dependency creep).
8. **And** **shell chrome & `/home`:** replace the temporary **English “Home”** placeholder from **1.2-web** with an `**AppShell`** (or equivalent) that provides `**header` / `main**` landmarks, Spanish chrome strings from `**web/src/locales/**` (e.g. app title, nav labels if present), and a sensible default **focus-visible** ring style — [Source: **UX-DR15**; **UX-DR19** Spanish-only visible strings].
9. **And** **motion:** global respect for `**prefers-reduced-motion`** for non-essential transitions; default transition durations **≤200ms** where motion is used — [Source: **UX-DR18**].
10. **And** **Accessibility smoke:** visible focus rings on interactive controls; no `outline-none` without replacement; Radix dialogs/sheets (when used) preserve **focus trap / restore** per Radix defaults — [Source: **UX-DR15**].
11. **And** **Manual verification checklist** (document in **README** web section or story completion notes): (a) 375 + 320 layout; (b) installability / manifest sanity in Chrome Android + Safari iOS (best effort); (c) `npm ls` / bundle review shows no known tracker packages; (d) safe-area padding visible on a notched device or simulator; (e) **~130%** system font on one auth + home path does not clip primary CTAs (**NFR-A1** spirit).

## Tasks / Subtasks

- **Tailwind + tokens** (AC: #1, #3, #4, #9)
  - Add/extend `tailwind.config` with Direction 1 palette, spacing, radii, `fontFamily`, `maxWidth` for shell column, `minHeight` utilities for `dvh` pattern if needed.
  - Ensure `content` globs cover `web/src/**/*.{ts,tsx}`.
  - Base styles: `prefers-reduced-motion` media query in global CSS entry.
- **Radix wrappers** (AC: #2, #10)
  - Create `web/src/components/ui/` primitives used by **auth** (Button, Input/Label, optional Dialog or Sheet wrapper).
  - Re-export patterns consistent with 1.2–1.5 screens — migrate existing raw HTML buttons/inputs where trivial without large refactors.
- `**AppShell` + `/home`** (AC: #3, #8)
  - Add `web/src/app/AppShell.tsx` (or `layout/`) wrapping authenticated routes: centered column, `main` landmark, optional `header` with app name from locales.
  - Update router so post-auth routes render inside shell; remove English-only **“Home”** placeholder heading in favor of Spanish + design tokens.
- **Locales** (AC: #8)
  - Add keys for shell chrome (`shell.title`, navigation placeholders, etc.); keep **Spanish-only** user-visible strings (**UX-DR19**).
- **PWA** (AC: #5, #6)
  - Configure `vite-plugin-pwa` in `vite.config.ts`: manifest fields, icon paths, **devOptions** only if useful (document).
  - SW runtime caching: **precache** build assets; **Network-only** or no runtime rule for `/api/`** (align with `API_BASE` — API may be another origin in dev; avoid caching cross-origin credentialed responses incorrectly).
- **Tracker audit** (AC: #7)
  - Run `npm ls --all` (or `pnpm`) and scan `index.html` / entry for script tags; confirm no analytics hosts.
  - If a dependency is ambiguous, replace or document risk in PR.
- **README** (AC: #11)
  - Short subsection: PWA install notes, manifest, safe-area, manual checks.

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
- **Icons:** “pick **one** small set” — [Source: `ux-design-specification.md` — Implementation Approach]; reuse or add **Lucide-style tree-shaken** icons **only** if already aligned with demo reference in earlier stories.

### Previous story intelligence

- **1.2-web** explicitly deferred polished shell to **Story 1.6** (`/home` showed **“Home”** in English) — **replace** that debt here with Spanish + `AppShell`.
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

Unspecified — fill when implementing.

### Debug Log References

### Completion Notes List

### File List

## Story context generation

Epic 1 Story 1.6 — **web + PWA config**; `ready-for-dev`. Ultimate context engine analysis completed — comprehensive developer guide created.