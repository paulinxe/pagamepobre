# Story 3.1-web: Add expense with payer, participants, and transactional balance snapshot — PWA (ExpenseFormSheet)

Status: done

## Story

As a group member,
I want to record who paid and how the split works using a mobile-friendly Spanish sheet,
So that the group ledger stays authoritative and balances stay consistent (FR12; UX-DR9).

## Split note

- **This file** owns `ExpenseFormSheet` (sheet/dialog for expense entry), `createExpense` API function (with Idempotency-Key header), GroupHubPage integration to replace the placeholder "Añadir gasto" button, new locale keys, and the route registration (if a separate route is needed for the sheet).
- **Backend** (Flyway V5, `POST /api/v1/groups/{groupId}/expenses`, balance snapshot recompute, idempotency dedup, functional endpoint tests) lives in `**3-1-api-add-expense-with-payer-participants-and-transactional-balance-snapshot.md`**.
- **Order:** Implement against **3.1-api** `done` (stable contract required).
- **Depends on:** `GroupHubPage` from 2.1-web (replaces the placeholder "Añadir gasto" button), auth context from Epic 1, `apiFetch` from `lib/http.ts`, `getGroupMembers` from 2.6-web (for participant selector).

## Acceptance Criteria

1. **Given** an authenticated approved group member viewing the group hub (`/groups/:groupId`),
   **When** they tap **"Añadir gasto"** (currently a placeholder toast button),
   **Then** an `ExpenseFormSheet` opens as a bottom sheet with:
   - **Amount field:** labeled "Importe", numeric keyboard hint, value in euros with 2 decimal places (converted to integer cents on submit)
   - **Payer selector:** a dropdown or picker labeled "Pagado por" showing all approved group members (fetched from `GET /api/v1/groups/{groupId}/members`); defaults to the current user but the user can change it to any approved member — this supports recording expenses on behalf of members who may not have the app
   - **Participant selector:** a multi-select list (checkboxes or toggle chips) showing all approved group members; the selected payer is pre-selected and **non-removable** (payer always participates in their own expense); at least one other participant must be selected
   - **Description field:** labeled "Descripción" (optional, max 200 chars after trim)
   - **Sticky primary save row:** a full-width "Añadir gasto" button, disabled during submit (shows spinner), visible at the bottom of the sheet

2. **And** the sheet has visible labels on all fields (no placeholder-only labels); a "Cancelar" button in the header or sheet handle area that closes the sheet without saving; the sheet can be dismissed by swipe-down where the OS/platform supports it.

3. **And** client-side validation runs before API submission:
   - Amount: must be > 0 €; formatted with comma as decimal separator (Spanish locale) for display but converted to integer cents (e.g. 10,50 → 1050) for the API
   - Payer: must be selected (cannot be null/undefined)
   - Participants: at least 2 total (payer + ≥1 other); show inline Spanish error if only the payer is selected
   - Description: if provided, trimmed length 1–200 characters
   - Validation errors appear inline under the respective fields in Spanish

4. **Given** the form passes client-side validation,
   **When** the user submits,
   **Then** the client:
    - Generates a stable `Idempotency-Key` (UUID v4 string via `crypto.randomUUID()`) identifying this distinct expense. The same key must be sent on retries of the same logical expense. Once the API accepts the key, it is permanently consumed — subsequent attempts with the same key receive the idempotent `201` replay.
   - Sends `payerId` (UUID of selected payer), `amountCents` (integer), `description` (trimmed), `participantIds` (array of UUID strings, must include the payer's userId)
   - Shows the primary button in loading state (disabled + spinner)
   - On `201` success: shows a brief toast "Gasto añadido" (or similar Spanish confirmation), closes the sheet, and triggers a refresh of the group hub (re-fetch expenses and balances — placeholder for now until Story 3.2, but structure the callback so the hub can later reload data)
   - On API `400` / `401` / `403` / `404` / network error: re-enables the form button, shows the error message from `resolveApiErrorMessage` inline below the form (or as a toast)
   - **Does not** show technical idempotency jargon ("reintentando" or generic retry copy) — keeps error copy in plain Spanish per UX-DR14

5. **And** the `ExpenseFormSheet` fetches the member roster on open (using existing `getGroupMembers` from `web/src/features/groups/api.ts`); shows a loading skeleton for the participant list while fetching; shows an inline error + "Reintentar" button if the roster fetch fails.

6. **And** when the sheet is closed and reopened, all form fields reset to their defaults (no stale state).

7. **And** the `http.ts` `request<T>` function (or a new `requestWithHeaders` variant) is extended to accept an optional `headers?: Record<string, string>` parameter so that the `Idempotency-Key` header can be passed through. This is a non-breaking addition — existing callers are unaffected.

8. **And** a **manual verification checklist** is added to the README `web` section:
   (a) Open group hub as an approved member → tap "Añadir gasto" → sheet opens with payer pre-selected as current user
   (b) Enter amount, select participants, submit with payer = authenticated user → toast "Gasto añadido", sheet closes
   (c) Open sheet again, change payer to a different approved member, submit → 201, verify in DB that `payer_id` is the selected member (not the authenticated user)
   (d) Verify in DB: `expenses` row, `expense_participants` rows, `balance_snapshots` rows exist and net balances sum to 0
   (e) Submit with only payer selected → inline validation error prevents submit
   (f) Submit with amount 0 → inline validation error
   (g) Open sheet → see all approved members in participant and payer selectors; pending members are NOT shown
   (h) Close and reopen sheet → fields are blank/reset (payer resets to current user)

## Tasks / Subtasks

- [x] **Web: extend `http.ts` for custom headers** (AC: #7)
  - [x] Add optional `headers?: Record<string, string>` to `RequestOptions` type in `web/src/lib/http.ts`
  - [x] Merge `headers` into the existing headers object (after Bearer is set, so custom headers can coexist)
  - [x] Ensure all existing callers continue to compile — no breaking change

- [x] **Web: API function `createExpense`** (AC: #4)
  - [x] Add to `web/src/features/groups/api.ts`:
    ```typescript
    export interface CreateExpenseResponse {
      id: string;
      groupId: string;
      amountCents: number;
      description: string;
      payerId: string;
      participantIds: string[];
      createdAt: string;
    }

    export async function createExpense(
      token: string,
      groupId: string,
      idempotencyKey: string,
      body: { payerId: string; amountCents: number; description: string; participantIds: string[] },
    ): Promise<CreateExpenseResponse> {
      return request<CreateExpenseResponse>(`/api/v1/groups/${groupId}/expenses`, {
        method: 'POST',
        token,
        body,
        headers: { 'Idempotency-Key': idempotencyKey },
      });
    }
    ```

- [x] **Web: `ExpenseFormSheet` component** (AC: #1, #2, #3, #4, #5, #6)
  - [x] `web/src/features/groups/ExpenseFormSheet.tsx`
  - [x] Uses existing `Sheet`, `SheetTrigger`, `SheetContent`, `SheetTitle` from `web/src/components/ui/Sheet.tsx`
  - [x] State management (use `useState` + `useReducer` or multiple `useState`):
    - `payerId: string` — selected payer UUID (initially the authenticated user's userId)
    - `amount: string` — raw user input as string (e.g. "10,50" for Spanish decimal comma)
    - `participantIds: string[]` — selected participant UUIDs (initially includes payerId)
    - `description: string` — optional, trimmed before submit
    - `members: RosterMember[]` — from `getGroupMembers`
    - `loadingMembers: boolean`
    - `membersError: string | null`
    - `submitting: boolean`
    - `error: string | null` — API or validation error to display
  - [x] On mount/open: call `getGroupMembers(token, groupId)`; default `payerId` to `authenticatedUserId`; pre-select payer in `participantIds`.
  - [x] **Payer selector UI:**
    ```tsx
    <div>
      <Label htmlFor="payer">{t('expense.payerLabel')}</Label>
      <select
        id="payer"
        value={payerId}
        onChange={(e) => {
          const newPayerId = e.target.value;
          setPayerId(newPayerId);
          setParticipantIds(prev => {
            // Replace old payer with new payer in participantIds
            const filtered = prev.filter(id => id !== payerId);
            return [...new Set([...filtered, newPayerId])];
          });
        }}
      >
        {members.map(m => (
          <option key={m.id} value={m.id}>
            {m.displayName}{m.id === authenticatedUserId ? ` (${t('expense.you')})` : ''}
          </option>
        ))}
      </select>
    </div>
    ```
  - [x] **Participant selector UI:**
    ```tsx
    <fieldset>
      <legend>{t('expense.participantsLabel')}</legend>
      {members.map(member => (
        <label key={member.id}>
          <input
            type="checkbox"
            checked={participantIds.includes(member.id)}
            disabled={member.id === payerId}
            onChange={...}
          />
          <span>{member.displayName}{member.id === payerId ? ` (${t('expense.you')})` : ''}</span>
        </label>
      ))}
    </fieldset>
    ```
    Alternatively, use toggle chips or a simpler list with checkboxes. The payer's entry should be visually distinct (e.g. "Tú" label, grayed out, non-toggleable).
  - [x] **Amount input:** numeric keyboard (`inputMode="decimal"`), format display as euros. Convert to `amountCents` for API: `Math.round(parseFloat(amount.replace(',', '.')) * 100)`.
  - [x] **Client-side validation** before `onSubmit`:
    ```typescript
    const amountEuros = parseFloat(amount.replace(',', '.'));
    if (isNaN(amountEuros) || amountEuros <= 0) → error
    if (participantIds.length < 2) → error
    const trimmedDesc = description.trim();
    if (trimmedDesc.length > 200) → error
    ```
    Display errors inline using `<p role="alert">` or `aria-describedby`.
  - [x] **Submit logic:**
    ```typescript
    const onSubmit = async () => {
      // 1. Client-side validation
      // 2. setSubmitting(true)
      // 3. const idempotencyKey = crypto.randomUUID()
      // 4. const amountCents = Math.round(parseFloat(amount.replace(',', '.')) * 100)
      // 5. try { await createExpense(token, groupId, idempotencyKey, { payerId, amountCents, description: trimmedDesc, participantIds }) }
      //    catch (err) { setError(resolveApiErrorMessage(err)); setSubmitting(false) }
      // 6. On success: toast, reset form, close sheet, call onCreated() callback for hub refresh
    }
    ```
  - [x] **Sticky footer in the sheet:**
    ```tsx
    <div className="sticky bottom-0 bg-white border-t border-border pt-3 pb-safe px-4">
      <Button
        className="w-full"
        disabled={submitting}
        onClick={onSubmit}
      >
        {submitting ? <Spinner /> : t('expense.submit')}
      </Button>
      <p className="text-xs text-muted-foreground mt-2 text-center">
        {t('expense.footerNote')}
      </p>
    </div>
    ```
  - [x] **Member roster loading & error states:** while `loadingMembers` → 3 skeleton rows. On error → `<p>No se pudieron cargar los miembros. <button onClick={retry}>Reintentar</button></p>`.

- [x] **Web: update `GroupHubPage`** (AC: #1)
  - [x] `web/src/features/groups/GroupHubPage.tsx`:
    - [x] Replace the "Añadir gasto" placeholder button (which currently calls `showToast(t.comingSoon)`) with a new button that opens the `ExpenseFormSheet`
    - [x] The "Añadir gasto" button becomes the `SheetTrigger`:
      ```tsx
      <ExpenseFormSheet
        groupId={id!}
        onCreated={() => {
          // Refresh hub data — for now, optionally re-fetch; Story 3.2 will add expense list
          showToast('Gasto añadido');
        }}
      />
      ```
    - [x] The "Compartir gastos" button stays as a placeholder (handled in Story 4.2)
    - [x] Remove the `showToast(t.comingSoon)` call for the add expense button only
    - [x] The `ExpenseFormSheet` accesses `useAuth()` internally for `accessToken` and `userId` — no need to pass them as props

  - **NOTE on userId:** `useAuth()` provides `{ userId, accessToken }`. The `ExpenseFormSheet` uses `accessToken` for the Bearer token and `userId` as the **default** payer selection. The user can change the payer to any approved group member via the dropdown.

- [x] **Web: locales** (AC: #1–#4)
  - [x] Add to `web/src/locales/es.json`:
    ```json
    "expense": {
      "title": "Añadir gasto",
      "amountLabel": "Importe",
      "amountPlaceholder": "0,00",
      "payerLabel": "Pagado por",
      "descriptionLabel": "Descripción",
      "descriptionPlaceholder": "Ej. Cena del viernes",
      "participantsLabel": "Participantes",
      "participantsHint": "Selecciona quiénes comparten este gasto",
      "you": "Tú",
      "submit": "Añadir gasto",
      "cancel": "Cancelar",
      "success": "Gasto añadido",
      "errorAmountInvalid": "El importe debe ser mayor que 0.",
      "errorPayerRequired": "Selecciona quién pagó.",
      "errorNoParticipants": "Selecciona al menos un participante.",
      "errorDescriptionTooLong": "La descripción no puede superar 200 caracteres.",
      "errorLoadMembers": "No se pudieron cargar los miembros.",
      "retry": "Reintentar",
      "footerNote": "El gasto se divide a partes iguales."
    }
    ```
  - [x] The `t('expense.you')` label is appended to the current user's name in both the payer dropdown and participant selector

- [x] **Web: router** (AC: #1)
  - [x] No new route needed — the sheet is a modal overlay on the existing `/groups/:id` route

- [x] **README** (AC: #8)
  - [x] Add manual verification subsection under the web section (items a–h from AC #8)

## Dev Notes

### `crypto.randomUUID()` for Idempotency-Key

Use the browser-native `crypto.randomUUID()` to generate a UUID that uniquely identifies a distinct expense. This key is sent as the `Idempotency-Key` HTTP header. If the network fails and the user retries the **same** form submission, reuse the **same** key so the API returns the idempotent `201` replay instead of creating a duplicate expense. A new form submission (different values) gets a new key — it represents a different expense.

### Extending `http.ts` for custom headers

The `RequestOptions` type in `web/src/lib/http.ts` currently accepts `{ method, token, body }`. Add an optional `headers` field:

```typescript
type RequestOptions = {
  method?: string
  token?: string | null
  body?: unknown
  headers?: Record<string, string>  // NEW
}
```

In the `request<T>` function, merge extra headers after the Bearer is set:

```typescript
if (options.headers) {
  Object.assign(headers, options.headers)
}
```

This preserves backward compatibility — all existing callers still work without changes.

### Participant selector — payer is pre-selected and non-removable; payer can be changed via the payer selector

The **selected payer** is always included in `participantIds`. In the participant selector:
- The payer's checkbox is pre-checked and disabled (grayed out, non-toggleable)
- Labeled with display name + " (Tú)" if the payer is the current user
- When the user changes the payer via the payer selector dropdown, the participant list is updated: the old payer is removed from participants (unless also selected separately), and the new payer is added automatically

The `participantIds` array sent to the API always includes `payerId`:
```typescript
const bodyParticipantIds = Array.from(new Set([...participantIds, payerId]))
```

The payer's `userId` defaults to `authenticatedUserId` from `useAuth().userId` but the user can change it to any approved group member.

### Amount conversion — Spanish decimal comma to integer cents

The amount input accepts the Spanish decimal format (comma as separator). Conversion:

```typescript
function parseAmount(raw: string): number | null {
  const normalized = raw.replace(',', '.').trim()
  const num = parseFloat(normalized)
  if (isNaN(num) || num <= 0) return null
  return Math.round(num * 100)  // integer cents
}
```

For display purposes, format integer cents back to Spanish style where needed (e.g. `(10050 / 100).toFixed(2).replace('.', ',')`).

### No optimistic UI for expense creation

Per the UX spec, do NOT optimistically add expenses to the list before the API confirms. The expense is only shown after a successful `201` response. After Story 3.2 (expense list), the `onCreated` callback will trigger a list refresh. For now, the callback can simply show a toast and close the sheet.

### Sheet vs separate route

`ExpenseFormSheet` is a Radix-based sheet overlay that renders inside the existing `/groups/:id` route. No new route registration is needed. The `Sheet` component from `web/src/components/ui/Sheet.tsx` provides the overlay, focus trap, and escape handling.

### No new npm dependencies

All UI primitives (Sheet, Button, Input, Label, Toast) already exist in `web/src/components/ui/`. No new packages are needed for this story.

### Architecture compliance

- Feature folder: `web/src/features/groups/ExpenseFormSheet.tsx`
- `createExpense` goes in the existing `web/src/features/groups/api.ts`
- Locales: `web/src/locales/es.json` — add expense keys to the existing object; do **not** introduce i18next
- UI components: use existing `Button`, `Input`, `Label`, `Sheet`, `Toast` from `web/src/components/ui/` — do **not** scatter raw Radix imports in feature code
- `http.ts`: extend `request<T>` with optional `headers` — do **not** write a new fetch wrapper
- No `react-query` or `swr` — plain `useState` + `useEffect` per architecture
- Spanish-only strings from `locales/` — no hardcoded English in shared UI
- The payer defaults to the current user but can be changed to any approved group member — both the payer selector and participant selector use the roster fetched via `getGroupMembers`

### Previous story intelligence

- **`GroupHubPage.tsx`** (2.1-web, extended in 2.5-web, 2.6-web): has the "Añadir gasto" button in the sticky bottom action bar. Replace its `onClick={() => showToast(t.comingSoon)}` with the Sheet trigger. Keep "Compartir gastos" as a placeholder.
- **`getGroupMembers`** (2.6-web): `web/src/features/groups/api.ts` exports `getGroupMembers(token, groupId): Promise<{ members: RosterMember[] }>` — use it to populate the participant selector.
- **`RosterMember`** (2.6-web): `{ id: string; displayName: string; joinedAt: string }` — use `id` for participantIds and `displayName` for labels.
- **`Sheet`** component (`web/src/components/ui/Sheet.tsx`): wraps Radix Dialog with bottom-sheet positioning. Import `Sheet`, `SheetTrigger`, `SheetContent`, `SheetTitle` from there.
- **`useAuth()`** (`web/src/app/providers.tsx`): provides `userId` and `accessToken`. Use `accessToken` for the Bearer token and `userId` as the **default** payer selection.
- **`resolveApiErrorMessage`** (`web/src/lib/errors.ts`): already maps API error codes to Spanish strings. Use it for server error display.
- **`Button`** (`web/src/components/ui/Button.tsx`): supports `variant`, `size`, `disabled`, `className`. Use for submit button.
- **Locales pattern** (2.1-web+): manual object + `t()` helper; add expense keys to the existing `es.json`. Do **not** introduce i18next.

### UX references

- **UX-DR9**: `ExpenseFormSheet` (sheet/dialog): amount, payer, participants, note; sticky primary save row; supports **queued/offline** submit state without contradicting server truth when shown as pending sync. (Offline queue is Epic 6 / Story 6.1; for this story, just handle standard API errors.)
- **UX-DR13**: Button hierarchy — "Añadir gasto" is the primary action on the group hub.
- **UX-DR19**: Spanish-only visible strings from `locales/`; Spanish decimal comma in display while API uses JSON numbers per architecture.
- **UX-DR15**: Accessibility: visible focus rings; Radix focus trap/restore on sheets; labels visible (not placeholder-only); `aria-invalid` / `aria-describedby` on form errors; icon+text for error (not color-only).
- **UX-DR16**: Responsive: mobile-first 320–430px; safe-area (`env(safe-area-inset-*)`) on sticky footers; prefer `dvh` with fallback for full-height sheets.
- **Journey A** (UX flows): "Add expenses flow" → member taps "Añadir gasto" from group hub, enters amount/payer/participants, saves.
- **Component Strategy**: `ExpenseFormSheet` — Amount, payer, participants, note; supports offline queued submit state.

### References

- [Source: `_bmad-output/planning-artifacts/epics.md` — Epic 3 Story 3.1]
- [Source: `_bmad-output/planning-artifacts/prd.md` — FR12]
- [Source: `_bmad-output/planning-artifacts/ux-design-specification.md` — UX-DR9, UX-DR13, UX-DR15, UX-DR16, UX-DR19, Journey A, Component Strategy]
- [Source: `_bmad-output/planning-artifacts/architecture.md` — Web feature folders, lib/ helpers, minimal client fetch pattern, Idempotency header]
- [Source: `_bmad-output/implementation-artifacts/3-1-api-add-expense-with-payer-participants-and-transactional-balance-snapshot.md` — API contract: POST /groups/{groupId}/expenses, CreateExpenseRequest, CreateExpenseResponse]
- [Source: `_bmad-output/implementation-artifacts/2-6-web-group-member-roster.md` — `getGroupMembers`, `RosterMember`, MemberRosterPage patterns]
- [Source: `_bmad-output/implementation-artifacts/2-1-web-create-a-named-group.md` — `GroupHubPage` structure, action bar pattern, api.ts patterns]
- [Source: `_bmad-output/implementation-artifacts/2-5-web-creator-pending-inbox-approve-and-decline.md` — Sheet usage, toast patterns, error handling]

## Dev Agent Record

### Agent Model Used

kimi-k2.6

### Debug Log References

### Completion Notes List

- Extended `web/src/lib/http.ts` with optional `headers?: Record<string, string>` in `RequestOptions`, merged after Bearer authorization. Verified zero breaking changes — all existing callers compile unchanged.
- Added `createExpense` API function and `CreateExpenseResponse` interface to `web/src/features/groups/api.ts`, sending `Idempotency-Key` header via the new `headers` option.
- Created `ExpenseFormSheet` component (`web/src/features/groups/ExpenseFormSheet.tsx`) with full form state, client-side validation (amount > 0, payer selected, ≥2 participants, description ≤200 chars), member roster fetching with skeleton/error/retry states, payer selector with automatic participant list update, and sticky submit footer.
- Updated `GroupHubPage` to replace the placeholder "Añadir gasto" button with `ExpenseFormSheet`, keeping the "Compartir gastos" placeholder.
- Added all `expense.*` locale keys to `web/src/locales/es.json`.
- Verified no new route registration is required — the sheet renders as a modal overlay inside `/groups/:id`.
- Added comprehensive manual verification checklist (items a–h) to `README.md` under the web section.
- Updated `web/src/lib/errors.ts` to support slug-based translation: added expense-specific slugs to `ERROR_MESSAGES` and updated `resolveApiErrorMessage` to look up `err.message` before falling back to `err.code`. This enables the PWA to show specific Spanish messages for each `VALIDATION_ERROR` instead of a generic one.
- **Bug fix:** `GroupRepository.findApprovedMembers()` was selecting `group_members.id` (join-table row UUID) instead of `group_members.user_id` (actual user UUID). This caused payer pre-selection to fail and all expense submissions to be rejected. Fixed by selecting `user_id`, renaming `RosterEntry.id` → `userId`, and updating `MembershipService` mapping. All 100 API tests pass.
- Build passes (`npm run build`) with zero TypeScript errors.

### File List

- `web/src/lib/http.ts`
- `web/src/lib/errors.ts`
- `web/src/features/groups/api.ts`
- `web/src/features/groups/ExpenseFormSheet.tsx`
- `web/src/features/groups/GroupHubPage.tsx`
- `web/src/locales/es.json`
- `README.md`
- `api/src/main/java/com/pagamepobre/api/expense/service/CreateExpense.java`
- `api/src/main/java/com/pagamepobre/api/expense/controller/ExpenseController.java`
- `api/src/main/java/com/pagamepobre/api/group/model/RosterEntry.java`
- `api/src/main/java/com/pagamepobre/api/group/repository/GroupRepository.java`
- `api/src/main/java/com/pagamepobre/api/group/service/MembershipService.java`

## Change Log

- Extended `http.ts` `request<T>` with optional custom headers (non-breaking)
- Added `createExpense` API function with `Idempotency-Key` header support
- Implemented `ExpenseFormSheet` component with payer/participant selectors, validation, and sticky footer
- Integrated `ExpenseFormSheet` into `GroupHubPage` replacing placeholder button
- Added Spanish locale strings for expense form
- Added manual verification checklist to README
- Updated `errors.ts` with slug-based translation for API validation errors (`err.message` lookup)
- Retroactively updated `CreateExpense.java` and `ExpenseController.java` to throw slug messages instead of English sentences
- Fixed `GroupRepository.findApprovedMembers()` bug: selected `user_id` instead of `id` so roster returns actual user UUIDs (not join-table row IDs); updated `RosterEntry` field name and `MembershipService` mapping accordingly. All 100 tests pass.

## Story context generation

Split from Epic 3 Story 3.1 — PWA slice only; `ready-for-dev`.
