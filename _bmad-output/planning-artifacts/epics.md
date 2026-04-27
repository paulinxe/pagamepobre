---
stepsCompleted:
  - step-01-validate-prerequisites
  - step-02-design-epics
  - step-03-create-stories
  - step-04-final-validation
workflowStatus: complete
inputDocuments:
  - _bmad-output/planning-artifacts/prd.md
  - _bmad-output/planning-artifacts/architecture.md
  - _bmad-output/planning-artifacts/ux-design-specification.md
epicStructureStatus: approved
finalValidation:
  date: "2026-04-18"
  frCoverage: pass
  uxDrCoverage: pass
  architectureStarters: pass
  incrementalSchema: pass
  storyDependencies: pass
  epicIndependence: pass
  notes: "Story 1.1 aligned with architecture: Java 25 LTS, Spring Initializr + Vite PWA starters, Actuator `/actuator/health` for liveness, container-only scaffold, Temurin/Node/nginx/postgres base images, multi-stage dev vs runtime Dockerfiles, non-root containers in dev and prod."
---

# pagamepobre - Epic Breakdown

## Overview

This document provides the complete epic and story breakdown for pagamepobre, decomposing the requirements from the PRD, UX Design, and Architecture into implementable stories.

## Requirements Inventory

### Functional Requirements

```
FR1: A visitor can create a logical identity in the system without providing an email address.
FR2: A person with a logical identity can use protected product capabilities when their client presents valid credentials according to product rules.
FR3: A person whose session is no longer valid can re-establish access using their logical identity reference and their chosen secret (when that reference is still available).
FR4: The product clearly explains when access cannot be recovered if the user loses their secret or identity reference.
FR5: An authenticated user can create a group with a human-readable name.
FR6: A group creator can obtain an invitation artifact (e.g. link) to share so others may request to join that group.
FR7: A person with a valid invitation can submit a membership request with a display name.
FR8: Any approved group member can see pending membership requests for their group inside the product (no push notification required in v1).
FR9: Any approved group member can approve a pending membership request.
FR10: Any approved group member can decline a pending membership request.
FR11: A group member can see who else belongs to a group they are in.
FR12: A group member can add an expense for the group, including amount, who paid, and who participates in the split.
FR13: A group member can view all expenses for a group they belong to.
FR14: A group member can edit an expense on the group ledger according to product-defined rules (who may edit what).
FR15: A group member can remove an expense from the group ledger according to product-defined rules.
FR16: A group member can see a total of recorded expenses for the group (aggregate figure).
FR17: A group member can view computed balances that show who owes whom within the group.
FR18: A group member can copy a structured text summary of balances to the system clipboard for sharing outside the app.
FR19: Any group member can mark the group as settled once real-world settlement is done (not restricted to the creator).
FR20: The system ends the usable lifetime of a group after a configured maximum duration, after which the group no longer appears in the product for members.
FR21: A user can complete primary flows using an interface in Spanish.
FR22: A user can open and use the product as a mobile web application from a URL on supported mobile browsers (per Web app requirements).
FR23: When network access is missing or the server refuses requests, the user can still perform or retain core actions according to product rules, with visible status and reconciliation when service is available again.
FR24: The product does not load third-party advertising or behavioral-analytics scripts in the client shell.
FR25: The system limits request volume for every exposed interface, with stricter or looser limits per operation type to reduce abuse and cost.
FR26: An authorized operator can inspect aggregate operational indicators for the running service (not individual user behavior tracking beyond what security requires).
```

### NonFunctional Requirements

```
NFR-P1: On a reference mid-tier phone over typical 4G, the first interactive use of the app after install/open (app shell + auth gate) completes within 5 seconds in the 95th percentile of internal test runs (method recorded in test notes).
NFR-P2: For groups within the intended size (small friend groups; exact caps in engineering spec), read-heavy views (group home, expense list, balance view) return in p95 ≤ 2 seconds server-side processing under reference load (not global scale).
NFR-P3: Client interactions that block the UI (e.g. heavy ledger recompute on device) must not freeze the UI thread for > 200 ms without a loading indicator (where client-side work exists).
NFR-S1: All client–server traffic in production uses TLS 1.2+ end-to-end.
NFR-S2: Secrets (session renewal material, API secrets, DB passwords) are not stored in source control and not logged in plaintext.
NFR-S3: Authentication cookies use Secure in production and SameSite policy consistent with the documented threat model for cookie-authenticated endpoints.
NFR-S4: Credential verification uses a modern slow password-hashing algorithm with per-user salt and parameters appropriate to the deployment (details in architecture).
NFR-S5: Every API endpoint participates in rate limiting with per-route policies (stricter for auth, join, and write-heavy operations).
NFR-S6: Authentication responses do not leak whether a logical identity reference exists vs wrong secret (uniform failure class + timing-safe verification discipline — specified in architecture).
NFR-SC1: The system is sized for ~10 concurrent humans and tens of active groups, not enterprise multi-tenant scale; behavior must remain correct at that scale, not globally elastic.
NFR-SC2: Database and API design avoid unbounded scans for common group operations (pagination or caps where lists could grow).
NFR-A1: Core flows (identity setup, create/join group, add expense, view balances, share, settle) are operable on mobile with system font scaling up to ~130% without broken layout.
NFR-A2: Target: meet WCAG 2.1 Level AA for those core flows where feasible; any known gaps are listed in a pre-launch accessibility note rather than silently shipped.
NFR-D1: Group-scoped data is automatically purged or made inaccessible after the configured maximum group lifetime (30 days) plus any short technical buffer defined in implementation (must be documented, not unbounded).
NFR-D2: Observability uses aggregate and operational signals; it does not build per-user behavioral profiles for marketing purposes.
```

### Additional Requirements

```
- **Epic 1 / first implementation story:** Repository layout per architecture tree — Docker Compose (db, api, web), **multi-stage** Dockerfiles (**dev** vs **runtime** targets / Compose profiles), **no JDK/Node on host** (container-only toolchain); default bases per `architecture.md`: **Eclipse Temurin 25** (API), **Node 22 LTS** + **nginx** (web build/runtime), official **postgres** (DB); **`api` and `web` run as non-root in both dev and prod** (see architecture *Non-root execution*).
- **Backend starter:** Spring Boot via Spring Initializr — Web, Security, JDBC, PostgreSQL, Validation, Actuator; **no JPA/Hibernate**; **Java 25** (LTS baseline); Maven; groupId `com.pagamepobre`, artifact `api` (or equivalent).
- **Frontend starter:** Vite PWA via `npm create @vite-pwa/pwa@latest` with **react-ts** template; vite-plugin-pwa / Workbox patterns for offline/installability.
- **Persistence:** PostgreSQL; **Flyway** as sole schema authority; **JDBC** via `NamedParameterJdbcTemplate` in `repository` package only — hand-written SQL, `RowMapper` → immutable `model` types; **no ORM**.
- **Balances:** **Materialized snapshot** updated inside the **same database transaction** as every expense create/update/delete; read paths use snapshot; one internal recompute routine invoked from all mutation paths.
- **Auth:** Signed JWT access (short TTL); **opaque refresh** stored hashed in PostgreSQL with **rotation** and reuse/theft detection per `docs/user-identification.md`; Argon2id (preferred) or bcrypt for passwords; **Bearer** on API; `credentials: 'include'` only for `POST /refresh`; uniform auth failure semantics (NFR-S6).
- **API:** REST + JSON under `/api/v1`; **OpenAPI 3** contract; errors as `{ code, message, details? }` with stable `code` values; **Idempotency-Key** on retriable writes (at minimum expense create) with server-side deduplication/TTL.
- **Layering:** `controller` → `service` → `repository` only; DTOs at HTTP boundary; `@Transactional` on service methods that write expenses or snapshots; controllers must not call repositories.
- **Naming:** DB snake_case, plural tables; JSON **camelCase**; dates ISO-8601 UTC in API.
- **Rate limiting:** Spring per-endpoint limits + optional nginx coarse limits; **every** endpoint participates (FR25 / NFR-S5).
- **Client data fetching:** No React Query/SWR — `fetch` + React built-ins + small hooks; shared `web/src/lib/http.ts` (Bearer, `ApiError` with `code`, credentials rules).
- **Offline:** IndexedDB queue for mutations; sync status UX per PRD/UX spec.
- **Observability:** Spring Boot Actuator + structured JSON logs (correlationId, userId when known, path, status — never passwords/tokens); aggregate metrics per NFR-D2.
- **Security transport:** HTTPS; Secure cookies; strict CORS for credentialed calls.
- **Testing:** JUnit 5 / Spring Boot Test; Vitest on web; Testcontainers PostgreSQL for integration tests touching SQL.
- **Deferred / story-level:** Exact Docker image digests; production host; optional CAPTCHA after abuse thresholds; invite token wire format and revocation details; expense edit/delete rules; member removal rules; exact snapshot table DDL and locking strategy; springdoc vs manual OpenAPI.
- **Starter template note (Epic 1 Story 1):** Scaffold Spring Initializr zip and Vite PWA **inside containers** per architecture host constraint.
```

### UX Design Requirements

```
UX-DR1: Integrate Tailwind CSS and Radix UI with thin in-repo wrappers under `web/src/components/ui/`; centralize Direction 1 (“calm slate + teal”) tokens in `tailwind.config` (colors, radii, spacing, max-width ~28rem phone column on wide viewports).
UX-DR2: Implement `EmptyHome`: when `GET /groups` returns `[]`, show full-width choice **Crear grupo** and **Unirse a grupo** (≥44px targets, `main` landmark, loading skeleton and error+retry states).
UX-DR3: Implement `GroupList` + `GroupListItem` for non-empty home; include **secondary** “Unirse…” affordance so users with groups can still join another group.
UX-DR4: Implement single `openInviteUrl(url)` (or equivalent) used by **deep link**, **QR success**, and **paste submit** so chat link, QR, and pasted URL share one join navigation path.
UX-DR5: Implement `QrJoinScanner`: user-gesture-started camera decode to invite URL; on permission denied or unsupported browser, surface **Pegar enlace** immediately; lazy-load scanner bundle to limit initial JS.
UX-DR6: Implement `PasteInviteField` with URL-shape validation before navigating to join flow.
UX-DR7: Implement `InviteShareActions` for creator: copy invite link, optional **show QR** encoding the **same URL**, optional Web Share API where available; fallback if copy fails (second tap, show full URL in sheet).
UX-DR8: Implement `PendingJoinBanner` on group hub: visible pending count for all approved members, tappable to pending list; paired Spanish labels (“pendiente”, “esperando aprobación”) and “what happens next” copy.
UX-DR9: Implement `ExpenseFormSheet` (sheet/dialog): amount, payer, participants, note; sticky primary save row; supports **queued/offline** submit state without contradicting server truth when shown as pending sync.
UX-DR10: Implement expense list with pull-to-refresh; skeleton/spinner for blocking work **> ~200 ms**; `QueuedExpenseRow` and optional `SyncStatusBar` for queue + retry (“reintentando” style copy, not idempotency jargon).
UX-DR11: Implement `BalancePanel` with tabular numeric alignment (`font-variant-numeric: tabular-nums`); `ShareSummaryButton` — one **Compartir resumen** control generates structured plain text for WhatsApp/Telegram + **clipboard confirmation** (toast and polite `aria-live`).
UX-DR12: Auth screens: distinguish **first visit** (password only) vs **returning** (`userId` + password); never auto-create a new UUID when `userId` exists; uniform messaging for bad password / unknown id on returning path; clear irrecoverable-loss copy (FR4).
UX-DR13: Implement **button hierarchy** per UX spec: one primary per view (hub → **Añadir gasto**; balances → **Compartir resumen**; empty home → stacked primaries); destructive actions only in titled dialogs with consequences.
UX-DR14: Map API stable `code` values to **short Spanish** strings in one module (e.g. `lib/errors.ts`); one recovery CTA per blocking error where possible; 429 → wait/retry without blamey tone.
UX-DR15: Accessibility: visible focus rings; Radix focus trap/restore on dialogs/sheets; labels visible (not placeholder-only); `aria-invalid` / `aria-describedby` on form errors; icon+text for pending/error/success (not color-only); verify Direction 1 contrast (including amber pending on white); manual smoke VoiceOver/TalkBack on core flows; optional axe/Lighthouse on key routes in CI.
UX-DR16: Responsive: mobile-first 320–430px; safe-area (`env(safe-area-inset-*)`) on sticky footers/sheets; prefer `dvh` with fallback for full-height sheets; validate **~130%** system font on core flows (NFR-A1).
UX-DR17: Settled flow: **Marcar grupo como liquidado** (or chosen i18n) with confirm dialog; **positive** settled visual/copy; **30-day** expiry foreshadowed at creation and gently before window ends — not only a surprise deletion modal.
UX-DR18: Motion: respect `prefers-reduced-motion`; keep transitions ≤200ms and no decorative motion on balance totals.
UX-DR19: Spanish-only visible strings from `locales/`; no hardcoded English in shared shells; Spanish decimal comma in display while API uses JSON numbers per architecture.
```

### FR Coverage Map

```
FR1: Epic 1 — Logical identity without email
FR2: Epic 1 — Protected capabilities with valid credentials
FR3: Epic 1 — Re-establish access with userId + password
FR4: Epic 1 — Clear unrecoverable-access messaging
FR5: Epic 2 — Create named group
FR6: Epic 2 — Invitation artifact for sharing
FR7: Epic 2 — Join request with display name
FR8: Epic 2 — Any approved member sees pending requests in-app
FR9: Epic 2 — Any approved member approves a pending request
FR10: Epic 2 — Any approved member declines a pending request
FR11: Epic 2 — View group roster
FR12: Epic 3 — Add expense (amount, payer, split)
FR13: Epic 3 — List expenses
FR14: Epic 3 — Edit expense per rules
FR15: Epic 3 — Remove expense per rules
FR16: Epic 3 — Aggregate expense total
FR17: Epic 4 — Who-owes-whom balances
FR18: Epic 4 — Structured clipboard summary
FR19: Epic 4 — Any member marks settled
FR20: Epic 5 — 30-day (configured) group end + removal from product
FR21: Epic 1 (+ongoing) — Spanish i18n foundation; all feature UIs consume locales
FR22: Epic 1 (+Epic 6) — PWA from URL / manifest; offline/SW depth in Epic 6
FR23: Epic 6 — Offline capture, visible status, reconciliation, rate-limit/refusal UX
FR24: Epic 1 — No third-party ad/behavioral analytics in client shell
FR25: Epic 6 — Universal rate limiting (Spring + nginx), per-route policies, client UX under 429/refusal
FR26: Epic 6 — Aggregate operational indicators for authorized operator
```

## Epic List

### Epic 1: Trusted identity and app shell

Users can create a password-based logical identity, stay signed in via refresh where possible, re-authenticate without forking their user, and understand when access is lost forever. The installable Spanish mobile shell loads without third-party trackers and establishes i18n, routing, and auth bootstrap patterns used by later features.

**FRs covered:** FR1, FR2, FR3, FR4, FR21 (foundation), FR22 (baseline PWA/manifest/install path), FR24

### Epic 2: Groups and member-managed membership

Authenticated users can create groups, share invites, request to join with a display name, and have any approved member approve or decline — all with in-app visibility of pending state (no push).

**FRs covered:** FR5, FR6, FR7, FR8, FR9, FR10, FR11

### Epic 3: Shared expense ledger

Members can add, list, edit, and remove expenses according to product rules, with correct split metadata and an aggregate total — backed by transactional persistence and balance snapshot updates per architecture.

**FRs covered:** FR12, FR13, FR14, FR15, FR16

### Epic 4: Balances, chat handoff, and closure

Members see authoritative who-owes-whom balances, copy a structured summary to the clipboard for chat apps, and any member can mark the group settled after real-world payments.

**FRs covered:** FR17, FR18, FR19

### Epic 5: Bounded group lifetime

The product enforces the configured maximum group duration: groups disappear from UI and storage after expiry, with client and server behavior aligned so vanished groups do not return.

**FRs covered:** FR20

### Epic 6: Resilience, limits, and operations

Under poor connectivity or server refusal, users retain intent with visible sync status and safe retries (idempotency-aware). Every API surface is rate-limited per policy; operators can inspect aggregate health without behavioral profiling.

**FRs covered:** FR23, FR25, FR26  
**Also satisfies:** deepening FR22 offline/SW behavior where required for queue/sync; NFR-P1–P3, NFR-S1–S6, NFR-SC1–SC2, NFR-A1–A2, NFR-D1–D2 are primarily implemented/verified across Epics 1–6 with concentration of rate-limit/ops/offline/a11y hardening in this epic.

## Epic 1: Trusted identity and app shell

Users can create a password-based logical identity, stay signed in via refresh where possible, re-authenticate without forking their user, and understand when access is lost forever. The installable Spanish mobile shell loads without third-party trackers and establishes i18n, routing, and auth bootstrap patterns used by later features.

### Story 1.1: Containerized monorepo and user session persistence schema

As a builder,
I want a Compose-based `db` + `api` + `web` stack with Flyway owning a minimal `users` and `refresh_tokens` schema,
So that all later identity work runs in the same reproducible environment without JDK/Node on the host.

**Acceptance Criteria:**

**Given** a clean checkout and only Docker on the machine,
**When** I run the documented Compose command,
**Then** PostgreSQL starts, the API exposes **Spring Boot Actuator** `GET /actuator/health` (JSON) for liveness, and the web dev server or container serves the Vite shell.

**And** the `api` artifact matches the **Spring Initializr** baseline from `architecture.md` (Web, Security, JDBC, PostgreSQL, Validation, Actuator; **no** JPA; **Java 25**), and the `web` artifact matches **`npm create @vite-pwa/pwa@latest` … `react-ts`**, with **scaffold/generation commands documented to run only inside Docker** (no JDK/Node on the host).

**And** `api` and `web` ship **multi-stage** Dockerfiles and Compose wiring per `architecture.md` (**Eclipse Temurin 25** JDK→JRE for API; **Node 22** build + **nginx** static runtime for web by default), with a documented **development** path (profiles or build targets) distinct from the **slim runtime** image.

**And** every **`api`** and **`web`** container used in **development** and **production-shaped** flows runs its **application process as a non-root user** (no UID 0), per `architecture.md`.

**And** Flyway `V1__…` creates only `users` and `refresh_tokens` (plus Flyway history) with columns sufficient for the next stories per `docs/user-identification.md` (no extra unrelated tables).

**And** `.env.example` documents required variables with no committed secrets (NFR-S2).

---

### Story 1.2: First-visit password registration (logical user, no email)

As a new visitor,
I want to choose a password and receive a logical `userId` with working credentials,
So that I can use the product without email signup (FR1, FR2).

**Acceptance Criteria:**

**Given** no `userId` in `localStorage`,
**When** I submit a valid password on the first-visit screen and the client calls the first-time `POST /register` path,
**Then** the API creates exactly one user row, returns `userId`, sets the HttpOnly refresh cookie per architecture, and returns a short-lived access token the client keeps in memory only.

**And** OpenAPI lists this operation; non-2xx responses use `{ code, message, details? }` with stable `code` values; returning-user and wrong-input cases do not reveal whether a `userId` exists (NFR-S6 discipline at the boundary this story owns).

**And** the UI stores `userId` in `localStorage` and shows Spanish copy from `locales/` (FR21 seed).

---

### Story 1.3: Silent refresh for a valid session

As a returning visitor with a still-valid refresh cookie,
I want the app to obtain a new access token without re-entering my password,
So that reopening the PWA feels continuous (FR2).

**Acceptance Criteria:**

**Given** a valid refresh cookie and an expired or missing in-memory access token,
**When** the client calls `POST /refresh` with `credentials: 'include'` and no `Authorization` header misuse,
**Then** the API returns a new access token, rotates the refresh token per reuse policy, and the client updates memory state.

**And** `web/src/lib/http.ts` (or equivalent) centralizes attaching `Authorization: Bearer` for API calls and only uses `credentials: 'include'` for `/refresh` (architecture).

---

### Story 1.4: Returning-user password re-authentication (no duplicate identity)

As a returning visitor whose refresh is dead but `userId` is still stored,
I want to enter my password and re-enter the app as the same logical user,
So that I never accidentally fork a second identity (FR3, FR2; UX-DR12).

**Acceptance Criteria:**

**Given** `userId` in `localStorage` and `POST /refresh` returns 401,
**When** I submit password on the **returning-user** path using `{ userId, password }` per `docs/user-identification.md`,
**Then** the API validates credentials and issues new tokens **without** creating a new UUID.

**And** the UI clearly distinguishes “volver a entrar” from first-visit setup; it never auto-creates a new user when `userId` is present (UX-DR12).

---

### Story 1.5: Honest loss-of-access messaging

As any user,
I want plain-language Spanish explanation when password or `userId` is lost,
So that I understand recovery is impossible through the product and what that means socially (FR4).

**Acceptance Criteria:**

**Given** flows where `userId` is missing and refresh fails, or returning-user credentials fail after retries,
**When** the client surfaces the dedicated copy for irrecoverable or blocked access,
**Then** the messaging matches approved Spanish strings in `locales/` and avoids blamey tone (UX spec).

**And** help text is reachable from auth screens without requiring authentication.

---

### Story 1.6: Spanish mobile shell, design tokens, PWA baseline, and tracker-free bundle

As a user,
I want a calm Spanish mobile layout I can install as a PWA without third-party trackers,
So that the shell matches product posture and later features plug into one design system (FR21, FR22, FR24; UX-DR1, UX-DR13, UX-DR15, UX-DR18, UX-DR19).

**Acceptance Criteria:**

**Given** the web app entry URL,
**When** I load the shell on a 375px-wide viewport,
**Then** Tailwind + Radix wrappers exist under `web/src/components/ui/`, Direction 1 tokens live in `tailwind.config`, content is capped near **~28rem** centered on wide screens, and primary actions respect **≥44px** touch targets.

**And** `manifest`, icons, and `vite-plugin-pwa` register a service worker with a minimal safe caching strategy (offline depth grows in Epic 6).

**And** the client bundle includes **no** third-party ad or behavioral-analytics scripts; `package.json` additions in this story are justified in the PR text (FR24).

**And** sticky footers/sheets respect `env(safe-area-inset-*)`; full-height sheets prefer `dvh` with fallback (UX-DR16 responsive notes where applicable to shell).

---

## Epic 2: Groups and member-managed membership

Authenticated users can create groups, share invites, request to join with a display name, and have any approved member approve or decline — all with in-app visibility of pending state (no push).

### Story 2.1: Create a named group

As an authenticated user,
I want to create a group with a human-readable name,
So that my friends and I have a shared ledger space (FR5).

**Acceptance Criteria:**

**Given** a valid access token,
**When** I submit a create-group request with a validated name,
**Then** the API persists a `groups` row (Flyway migration in this story only for group-related tables needed here), marks me as creator in `group_members`, and returns the group id.

**And** the Spanish UI validates name length/characters per product rules decided in this story (PRD brainstorm: document chosen limits in OpenAPI or README).

---

### Story 2.2: Home group list and empty-state entry points

As an authenticated user,
I want to see my groups or a clear choice to create or join,
So that I never land on a confusing blank screen (UX-DR2, UX-DR3; supports FR5/FR7 discovery).

**Acceptance Criteria:**

**Given** `GET /groups` returns an empty array,
**When** I open home after auth bootstrap,
**Then** `EmptyHome` shows two large actions: **Crear grupo** and **Unirse a grupo** with landmarks and loading/error states.

**Given** at least one group,
**When** I view home,
**Then** `GroupList` renders each group and exposes a **secondary** “Unirse…” control per UX spec.

---

### Story 2.3: Invitation artifact (shareable invite URL)

As a group creator,
I want a stable invite link I can copy for chat,
So that friends can request to join (FR6; UX-DR7 partial — copy path).

**Acceptance Criteria:**

**Given** I am the creator of a group,
**When** I open the invite action on the group hub,
**Then** I can copy a single URL that encodes the invite token (exact format documented in OpenAPI) to the clipboard, with Spanish confirmation or fallback sheet if copy fails (UX-DR7).

**And** the token is unguessable (cryptographically random with sufficient entropy); storage uses new Flyway columns/tables introduced only if needed for invites.

---

### Story 2.4: Request membership with display name via one invite entry path

As someone with a valid invite,
I want to enter a display name and request to join,
So that a group member can approve me into the group (FR7; UX-DR4, UX-DR6).

**Acceptance Criteria:**

**Given** an invite URL opened in the PWA (deep link route),
**When** I enter a display name and confirm join,
**Then** the API creates a **pending** membership row linked to my authenticated `userId` (or establishes the auth gate order explicitly in OpenAPI if pre-auth join is deferred).

**And** `openInviteUrl(url)` (or equivalent) is the single navigation handler used by the deep link route; `PasteInviteField` validates shape before navigation when used from **Unirse** (UX-DR4, UX-DR6).

---

### Story 2.5: Member pending inbox, approve, and decline

As an approved group member,
I want to see pending requests and approve or decline them in-app,
So that membership stays friend-gated without push notifications (FR8, FR9, FR10; UX-DR8).

**Acceptance Criteria:**

**Given** at least one pending membership for my group,
**When** I open the group hub as any approved member,
**Then** `PendingJoinBanner` shows a count and is tappable to a list with Spanish pending labels.

**When** any approved member approves or declines a request,
**Then** the API transitions membership state accordingly and roster reads stay consistent for all members.

---

### Story 2.6: Group member roster

As a group member,
I want to see who else is in the group,
So that I trust the social boundary of the ledger (FR11).

**Acceptance Criteria:**

**Given** I belong to a group,
**When** I open the members surface,
**Then** I see approved members with display names and roles (creator vs member) consistent with API DTOs.

**And** pending users are not shown as full members (honest states).

---

### Story 2.7: Invite share affordances including optional QR display

As a group creator,
I want to show a QR encoding the same invite URL for in-person sharing,
So that table-side joins match chat link joins (UX-DR7; Journey B/E).

**Acceptance Criteria:**

**Given** the invite URL from Story 2.3,
**When** I choose “mostrar QR” (label from locales),
**Then** the sheet renders a QR for the **exact same URL** the copy action uses (no parallel protocol).

**And** Web Share API is used when available with graceful fallback (UX-DR7).

---

## Epic 3: Shared expense ledger

Members can add, list, edit, and remove expenses according to product rules, with correct split metadata and an aggregate total — backed by transactional persistence and balance snapshot updates per architecture.

### Story 3.1: Add expense with payer, participants, and transactional balance snapshot

As a group member,
I want to record who paid and how the split works,
So that the group ledger stays authoritative and balances stay consistent (FR12; architecture snapshot rule; UX-DR9).

**Acceptance Criteria:**

**Given** Flyway adds `expenses`, `expense_participants`, and `balance_snapshots` only as needed,
**When** I submit a valid expense for my group,
**Then** the service persists the expense and recomputes the materialized snapshot **in the same `@Transactional` boundary** before commit.

**And** the API accepts `Idempotency-Key` on create, stores dedupe metadata with TTL, and returns the same outcome on safe retries (supports FR23 precursor server-side).

**And** the client uses `ExpenseFormSheet` patterns: labels visible, sticky primary save, Spanish errors from validation (UX-DR9).

---

### Story 3.2: Paginated expense list for a group

As a group member,
I want to scroll the expense history without unbounded load,
So that the app stays fast on phones (FR13; NFR-SC2; NFR-P2 spirit).

**Acceptance Criteria:**

**Given** many expenses exist for a group,
**When** I request the first page/cursor,
**Then** the API returns a capped page and optional `nextCursor` per architecture list shape.

**And** the list UI uses skeletons for loading and pull-to-refresh where appropriate (UX consistency patterns).

---

### Story 3.3: Edit expense per product rules

As a group member,
I want to correct an expense I am allowed to edit,
So that mistakes do not require deleting history when policy allows (FR14).

**Acceptance Criteria:**

**Given** product rules for **who may edit what** (documented in this story, e.g. creator-only within N hours — exact rule is implemented consistently in API + UI copy),
**When** I edit an allowed expense,
**Then** the change persists and the balance snapshot recomputes in the same transaction.

**And** forbidden edits return a stable `code` with Spanish mapping (prep for Epic 6).

---

### Story 3.4: Remove expense per product rules

As a group member,
I want to remove an expense when rules allow,
So that invalid entries can leave the ledger cleanly (FR15).

**Acceptance Criteria:**

**Given** documented delete rules aligned with Story 3.3,
**When** I delete an allowed expense,
**Then** the row is removed or tombstoned per chosen approach and the snapshot recomputes in the same transaction.

**And** destructive confirmation uses a Radix `Dialog` with explicit consequence copy (UX-DR13).

---

### Story 3.5: Group expense total

As a group member,
I want to see the summed amount of recorded expenses,
So that I can sanity-check activity at a glance (FR16).

**Acceptance Criteria:**

**Given** expenses exist,
**When** I open the totals surface (dedicated row or group hub module),
**Then** the figure matches the sum of persisted expense amounts for the group in Spanish number formatting (UX-DR19 display).

---

## Epic 4: Balances, chat handoff, and closure

Members see authoritative who-owes-whom balances, copy a structured summary to the clipboard for chat apps, and any member can mark the group settled after real-world payments.

### Story 4.1: Who-owes-whom balance view

As a group member,
I want to see computed balances from the authoritative snapshot,
So that I trust who should pay whom (FR17; UX-DR11).

**Acceptance Criteria:**

**Given** snapshot rows exist for the group,
**When** I open the balances screen,
**Then** amounts render with tabular figures and stable alignment; loading does not show placeholder numbers that contradict the eventual snapshot (ledger truth principle).

---

### Story 4.2: Structured clipboard summary for chat

As a group member,
I want one action to copy a paste-ready summary,
So that everyone sees the same numbers in WhatsApp/Telegram (FR18; UX-DR11).

**Acceptance Criteria:**

**Given** I am on the balances screen,
**When** I tap **Compartir resumen**,
**Then** structured plain text is placed on the clipboard and a short Spanish confirmation appears with polite `aria-live` support.

**And** on failure, I can retry or use “Copiar de nuevo” per UX patterns.

---

### Story 4.3: Any member can mark the group settled

As a group member,
I want to mark the group settled after we pay each other outside the app,
So that closure is symmetric, not creator-only (FR19; UX-DR17; UX-DR13).

**Acceptance Criteria:**

**Given** I am an approved member (not pending),
**When** I choose the settled action,
**Then** a confirmation `Dialog` explains consequences in Spanish and, on confirm, the API marks the group settled and the UI updates prominence of editing per rules from this story.

**And** settled is presented as a positive milestone; expiry reminders remain consistent with Epic 5 messaging hooks (UX-DR17).

---

## Epic 5: Bounded group lifetime

The product enforces the configured maximum group duration: groups disappear from UI and storage after expiry, with client and server behavior aligned so vanished groups do not return.

### Story 5.1: Configured maximum lifetime on groups (API + persistence)

As the system,
I want each group to carry a fixed maximum lifetime aligned to product config (30 days),
So that expiry is enforceable in data, not only copy (FR20; NFR-D1).

**Acceptance Criteria:**

**Given** a new group is created,
**When** persisted,
**Then** it stores `created_at` and `ends_at` (or equivalent) derived from configured duration; reads for members never return groups past `ends_at`.

**And** Spanish copy at creation (or settings surface) states the bounded lifetime policy (UX-DR17 foreshadowing).

---

### Story 5.2: Purge or hard-delete expired groups on a schedule

As an operator,
I want expired groups removed from storage after any short documented buffer,
So that retention matches the privacy story (FR20; NFR-D1).

**Acceptance Criteria:**

**Given** groups past `ends_at` plus configured buffer,
**When** the scheduled job runs,
**Then** related rows are deleted or rendered permanently inaccessible per chosen strategy, documented in README.

**And** the job is idempotent and observable via logs without leaking PII (NFR-D2 spirit).

---

### Story 5.3: Client behavior when a group vanishes

As a user,
I want a clear experience if a group expired or was purged,
So that I am not stuck on broken screens (FR20).

**Acceptance Criteria:**

**Given** I navigate to a group that no longer exists or expired,
**When** the API returns 404 or empty membership,
**Then** the client routes to a Spanish explanatory screen with a path back to home without infinite retry loops.

---

## Epic 6: Resilience, limits, and operations

Under poor connectivity or server refusal, users retain intent with visible sync status and safe retries (idempotency-aware). Every API surface is rate-limited per policy; operators can inspect aggregate health without behavioral profiling.

### Story 6.1: Offline write queue with safe retries

As a group member,
I want expenses I log while offline or throttled to persist later without duplicates,
So that the ledger stays trustworthy (FR23; FR22 depth; UX-DR10; UX-DR9).

**Acceptance Criteria:**

**Given** I submit an expense while offline or on 429/5xx,
**When** the client queues the mutation in IndexedDB with a stable `Idempotency-Key`,
**Then** automatic or manual retry reuses the same key until success, and UI shows queued vs synced states without contradicting server balances once synced.

---

### Story 6.2: Spring rate limiting on every API route

As the system,
I want per-endpoint rate limits with stricter policies on auth, join, and writes,
So that abuse and cost stay bounded (FR25; NFR-S5).

**Acceptance Criteria:**

**Given** the deployed API,
**When** a client exceeds configured thresholds,
**Then** it receives **429** with stable `code` suitable for Spanish mapping, and limits apply to **every** route including health-adjacent routes per policy table in this story.

---

### Story 6.3: Edge reverse-proxy coarse limits (nginx example)

As an operator,
I want optional edge limits mirroring production,
So that Spring limits and edge limits are tuned together (architecture).

**Acceptance Criteria:**

**Given** `deploy/nginx/api.conf.example`,
**When** I follow the doc to place it in front of the API container,
**Then** coarse per-IP zones complement Spring limits without blocking legitimate mobile usage patterns described in the story test notes.

---

### Story 6.4: Centralized Spanish mapping for API error codes

As a user,
I want short Spanish explanations for failures,
So that I know what to do next under stress (FR23 UX; UX-DR14).

**Acceptance Criteria:**

**Given** documented stable `code` values from OpenAPI,
**When** `ApiError` is thrown in the client,
**Then** `lib/errors.ts` maps to one short Spanish sentence + optional recovery CTA for 429, auth, and validation failures used in Epics 1–4 flows.

---

### Story 6.5: QR join scanner with paste fallback

As a user joining in person,
I want to scan a QR that encodes the same invite URL,
So that I land in the same join flow as tapping a chat link (UX-DR5; Journey B/E).

**Acceptance Criteria:**

**Given** I choose **Unirse con código QR** from **Unirse**,
**When** camera permission is granted,
**Then** a lazy-loaded scanner decodes URLs and calls `openInviteUrl` on success.

**And** if permission is denied or unsupported, **Pegar enlace** is immediately available without requiring camera (UX-DR5).

---

### Story 6.6: Aggregate operational visibility (no behavioral profiling)

As an authorized operator,
I want aggregate health signals,
So that I can run the service responsibly without per-user tracking dashboards (FR26; NFR-D2).

**Acceptance Criteria:**

**Given** secured access to Actuator (or documented operator endpoints),
**When** I inspect metrics/logs aggregates described in this story,
**Then** I see coarse counters and HTTP status class rates suitable for ~10 users, without marketing-style behavioral profiles.

---

### Story 6.7: Accessibility baseline automation for core routes

As a builder,
I want automated a11y checks on critical screens,
So that WCAG AA targets for core flows stay within reach (NFR-A2; UX-DR14, UX-DR15).

**Acceptance Criteria:**

**Given** CI runs axe or Lighthouse against a defined route list (auth, empty home, group hub, expense sheet, balances),
**When** violations above agreed severity appear,
**Then** the build fails with actionable output.

**And** a short manual checklist documents 130% font scaling spot-check on Android + iOS devices (NFR-A1).
