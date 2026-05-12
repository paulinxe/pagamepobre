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

## Deferred general
- Use a static syntax analyzer
- For observability, check Micrometer and Observation API
