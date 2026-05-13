# Deferred work

## Deferred from: code review of 1-1-containerized-monorepo-and-user-session-persistence-schema.md (2026-04-28)

- `SecurityConfig` enables HTTP Basic and disables CSRF for all routes while only `/actuator/health` is public — acceptable bootstrap for 1.1 but should be revisited with cookie-based `/refresh` in 1.2+ per `docs/user-identification.md`. [api/src/main/java/com/pagamepobre/api/config/SecurityConfig.java]

## Deferred: 4-3 — any member can mark the group settled

Feature idea: any approved member can trigger a "settled" state on the group after real-world payments are done, presenting closure as a positive milestone and reducing edit prominence.

**Why deferred:** The irreversible nature of the action creates a UX trap — a member who forgets to log an expense before marking settled has no way back. The product journey is already complete through 4-1 (who-owes-whom) and 4-2 (clipboard share to chat): users share the structured summary to WhatsApp, settle outside the app, and the group expires automatically via Epic 5. The settled state adds ceremony without clear incremental value given that constraint.

**What would be needed if revisited:**
- Rethink as a soft label (visual only, no lockout) — but then the value proposition is weaker
- Or model as a "record a payment" transaction (Splitwise style) that brings balances to zero without locking the group
- A rollback mechanism would also address the trap, but undermines the "positive milestone" framing

## Deferred: 6-1 — offline write queue with safe retries

Feature: IndexedDB queue for expense mutations while offline or under 429/5xx, with stable `Idempotency-Key` reuse on retry and sync-status UX (`QueuedExpenseRow`, optional `SyncStatusBar`, "reintentando" copy).

**Why deferred:** Post-MVP. The target use case is ~10 concurrent users on a stable connection; the complexity of an IndexedDB queue + background sync + merged optimistic/server state in the expense list is disproportionate to the offline risk at that scale. The server-side idempotency for expense creation (Idempotency-Key deduplication) is already implemented in 3.1 and will prevent duplicates if a user manually retries after a failure.

**What would be needed if revisited:**
- `web/src/lib/offlineQueue.ts` — IndexedDB module: enqueue pending creates with a stable key, dequeue on success, expose queue state
- `web/src/lib/connectivity.ts` — `useOnline()` hook wrapping `navigator.onLine` + online/offline events
- `ExpenseFormSheet` changes — generate idempotency key at intent-creation time (not at submit time); detect offline and enqueue instead of calling the API; show "guardado localmente" state
- `QueuedExpenseRow` — visual variant of `ExpenseListItem` for unsynced items (pending indicator, "reintentando" copy on retry)
- `ExpenseList` changes — merge queued (IndexedDB) items with server items; flush queue when online resumes; do not show stale balances while unsynced items are pending
- Locale strings under `es.expense` / `es.expenseList`: queued, syncing, retry copy

**Note on current `ExpenseFormSheet` bug:** `crypto.randomUUID()` is called inside `handleSubmit()` (line 148 of `ExpenseFormSheet.tsx`), so each manual retry gets a different key. Fix this when implementing the queue: generate the key when the user opens the form (or when the intent is first created) and keep it stable for the lifetime of that submission attempt.

## Deferred: 6-4 — centralized Spanish mapping for API error codes

User story: short Spanish explanations for failures so the user knows what to do next under stress.

**Why deferred from MVP:** Error-message mapping to Spanish is a localization polish task. The API already returns stable `code` values; the client already handles `ApiError` with English fallback text. The Spanish mapping can be added via a simple `Record<code, message>` lookup table post-MVP without architectural impact.

**What would be needed if revisited:**
- `web/src/lib/errors.ts` — map documented stable `code` values to one short Spanish sentence + optional recovery CTA for 429, auth, and validation failures used in Epics 1–4 flows
- Locale strings under `es.errors` for each mapped code

## Deferred: 6-5 — QR join scanner with paste fallback

User story: scan a QR encoding the same invite URL to land in the join flow; paste fallback when camera unavailable.

**Why deferred from MVP:** Joining via shared chat link (WhatsApp, etc.) already works through Epic 2. QR scanning requires camera permission handling, lazy-loaded scanner bundle, and platform-specific quirks (iOS/Android camera APIs). The paste fallback is already partially available through `PasteInviteField` from 2-4. QR adds complexity disproportionate to MVP value.

**What would be needed if revisited:**
- `web/src/components/QrJoinScanner.tsx` — lazy-loaded component using `navigator.mediaDevices.getUserMedia` or a lightweight library like `@yudiel/react-qr-scanner`; decode URLs and call `openInviteUrl`
- Camera permission handling with immediate **Pegar enlace** fallback on denial/unsupported
- Lazy-load the scanner bundle (dynamic `import()`) to keep initial JS small per UX-DR5
- A/B integration into the join/unirse entry point screen
- Locale strings under `es.join` for scanner prompts and permission-denied messaging

## Deferred: 6-6 (post-MVP) — secured Actuator metrics endpoint for operators

**What was deferred:** The original 6-6 plan included a secured `/actuator/metrics` endpoint with HTTP Basic auth for an operator role, so aggregate HTTP status class rates could be inspected without connecting to the VM. Implementation would have required:

- **`ActuatorSecurityConfig.java`** — `@Order(1)` `SecurityFilterChain` with `securityMatcher("/actuator/**")` requiring `OPERATOR` role via HTTP Basic for `/actuator/metrics` and `/actuator/info`, while keeping `/actuator/health` public.
- **`UserDetailsService` bean** — `InMemoryUserDetailsManager` with a single operator user; credentials from env vars `OPERATOR_USERNAME` / `OPERATOR_PASSWORD`; password BCrypt-encoded via the existing `PasswordEncoder` bean from `SecurityConfig`.
- **`application.yml`** — `management.endpoints.web.exposure.include: health, metrics, info`; `app.operator.username/password` config keys wired to `${OPERATOR_USERNAME}` / `${OPERATOR_PASSWORD}`.
- **`docker-compose.yml` + `.env.example`** — expose `OPERATOR_USERNAME` / `OPERATOR_PASSWORD` env vars.
- **`ActuatorVisibilityTest`** — functional test covering: health is public, metrics returns 401 without credentials, 200 with credentials, `http.server.requests` metric names present, no `userId` tag in available tags (NFR-D2 invariant).
- **Structured logging** — `logging.structured.format.console: ecs` (Spring Boot 4.0 native, no new dependency) for machine-readable log lines.

**Why deferred from MVP:** ~10-user deployment — SSH + `docker compose logs` or `tail -f` on the log file is sufficient. The metrics endpoint adds an auth surface and operator credential management overhead that isn't justified at this scale. Micrometer is already on the classpath via `spring-boot-starter-actuator` and auto-registers `http.server.requests` with no code; the endpoint just needs to be exposed and secured when the time comes.

**Micrometer / Observation API notes (answered, not deferred):**
- **Micrometer**: already included, auto-registers HTTP metrics. No code needed to collect data — only to expose it.
- **Observation API**: not needed unless custom business-level instrumentation (e.g. `expense.created` counter with custom tags) is added in a future story.

---

## Deferred: 6-7 — accessibility baseline automation for core routes

User story: automated axe/Lighthouse CI checks against 5 core routes (auth, empty home, group hub, expense sheet, balances) that fail the build on WCAG AA violations above an agreed severity threshold; plus a manual checklist for 130% font scaling spot-check on Android + iOS (NFR-A1, NFR-A2).

**Why deferred from MVP:** ~10-user deployment on stable connections — mechanical a11y regressions are unlikely to compound before a public launch. NFR-A2 explicitly provides the fallback: "any known gaps are listed in a pre-launch accessibility note rather than silently shipped." The CI gate adds pipeline complexity (frontend must be navigable in CI) disproportionate to the risk at this scale.

**What would be needed if revisited:**
- Add `@axe-core/playwright` (or Lighthouse CI) to the frontend dev dependencies
- CI step that navigates each of the 5 routes and asserts zero critical/serious violations
- `playwright/a11y.spec.ts` (or equivalent) with the route list and severity threshold config
- Short manual checklist doc for 130% font scaling spot-check on Android + iOS

## Deferred general
- Use a static syntax analyzer
