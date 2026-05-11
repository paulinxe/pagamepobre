# Story 2.8 Web: Ghost members — add offline participant and invite-link claim

Status: done

## Story

As an approved group member,
I want to add an offline participant by name and let them claim that slot via the invite link,
So that people without the app appear in the roster and can join later.

## Prerequisite

Story **2-8 API** must be deployed first (V8 and V9 migrations applied, new endpoints live).

## Acceptance Criteria

1. **Given** I am an approved member on the `MemberRosterPage`,
  **When** I tap "Añadir miembro",
   **Then** a bottom sheet opens with a display name input; on submit it calls `POST /api/v1/groups/{groupId}/members` and the roster refreshes showing the new ghost member.
2. **Given** the roster contains ghost members (no linked user),
  **When** I view the `MemberRosterPage`,
   **Then** ghost members are visually distinct from linked members (e.g. a "sin cuenta" badge and ghost-style avatar in muted tones), and all members — ghost and linked — render without errors.
3. **Given** a group has ghost members,
  **When** a new user opens the invite link and the preview loads,
   **Then** before the display name input they see a section "¿Eres uno de estos pobres?" listing ghost member names as selectable chips; selecting a chip and tapping "Unirme" calls `POST /api/v1/invites/{token}/claim` and navigates to an "approved" state (no pending wait).
4. **Given** the user prefers to join with a different name,
  **When** they skip the ghost chips and type in the name input,
   **Then** the existing flow (`POST /api/v1/invites/{token}/join`) runs unchanged and they see the "pending" confirmation.
5. **Given** no ghost members exist in the group,
  **When** a new user opens the invite link,
   **Then** the join page shows only the existing name input form with no ghost section.
6. **Given** the claim succeeds,
  **When** the API returns `{ status: "approved" }`,
   **Then** the user sees a success/approved state (not the "waiting for approval" pending state).
7. **Given** the expense form loads members,
  **When** the roster includes ghost members (`userId: null`),
   **Then** ghost members appear alongside linked members in the payer dropdown and participant checkboxes — `expenses.payer_id` is now a `group_members.id` FK (V9 migration), so ghost members are valid payers and participants.
8. **Given** the roster API now returns `id` (group_members PK) and `userId` (nullable),
  **When** the expense form sends `payerId`/`participantIds` to the API,
   **Then** it uses `member.id` (= `group_members.id`) — because `expenses.payer_id` is now a `group_members.id` FK after V9. `member.userId` is only used for the "Tú" label check (`member.userId === currentUserId`).

## Tasks / Subtasks

### Critical regression fix — expense forms (AC: #7, #8)

These changes MUST be applied before or alongside any new feature work. The V9 expense migration (delivered in story 2-8 API) moves `expenses.payer_id` from a `users.id` FK to a `group_members.id` FK. The web must now send `member.id` (= `group_members.id`) rather than `member.userId`. Ghost members appear in all expense forms as valid payers and participants.

- [x] `**api.ts`: update `RosterMember` interface** (AC: #7, #8)
  - `web/src/features/groups/api.ts`:
    ```typescript
    export interface RosterMember {
      id: string             // group_members.id — React key AND expense operations
      userId: string | null  // user UUID or null — ONLY for "Tú" label detection
      displayName: string
      joinedAt: string
    }
    ```
- [x] `**api.ts`: update `BalanceEntry` interface** (AC: #7)
   - `web/src/features/groups/api.ts` — the balance endpoint now returns `memberId` (group_members.id) instead of `userId`:
    ```typescript
    export interface BalanceEntry {
      memberId: string  // was userId — now group_members.id
      displayName: string
      netBalanceCents: number
    }
    ```
- [x] `**ExpenseFormSheet.tsx`: use `member.id` for expenses, allow ghost members** (AC: #7, #8)
   - `web/src/features/groups/ExpenseFormSheet.tsx` — **three changes**:
    1. `formatMemberLabel`: change `member.id === currentUserId` → `member.userId === currentUserId` (Tú detection uses userId, not group_members id)
    2. `fetchMembers` default payer logic:
      ```typescript
       // OLD (broken after roster change — m.id is now group_members.id, not a userId):
       const defaultPayer = list.find((m) => m.id === userId)?.id ?? list[0]?.id ?? ''
       // NEW (find current user by userId, use member.id as the payer value; no ghost filter):
       const defaultPayer = list.find((m) => m.userId === userId)?.id ?? list[0]?.id ?? ''
       setPayerId(defaultPayer)
       setParticipantIds(defaultPayer ? [defaultPayer] : [])
      ```
    3. Member list rendered in payer select and participant checkboxes: **no ghost filter** (ghost members are valid), use `m.id` as `value`:
      - Payer `<select>`:
      - Participant checkboxes:
        ```tsx
        const isPayer = m.id === payerId
        const checked = participantIds.includes(m.id)
        onChange={() => toggleParticipant(m.id)}
        ```
    4. `toggleParticipant` and `handlePayerChange` — their `id` parameter is now a `group_members.id` string; no change to logic needed.
- [x] `**EditExpenseSheet.tsx`: use `member.id` for expenses, allow ghost members** (AC: #7, #8)
   - `web/src/features/groups/EditExpenseSheet.tsx` — same three-point fix:
    1. `formatMemberLabel`: `member.userId === currentUserId` (Tú detection — `member.id` is not a userId anymore)
    2. Members in payer `<select>`: no ghost filter, use `value={m.id}` and `key={m.id}`
    3. Members in participant checkboxes: no filter, use `m.id` for `isPayer` and `checked` comparisons
  - Note: `payerId` initial value comes from `expense.payerId` — after V9 this is a `group_members.id` UUID (not a user UUID). The select's `value={payerId}` will match `m.id` correctly. ✓
- [x] `**BalancesPage.tsx`: update `BalanceEntry` key** (AC: #7)
   - `web/src/features/groups/BalancesPage.tsx` — balance entries now carry `memberId` instead of `userId`:
    - React list `key`: `key={entry.memberId}` (was `key={entry.userId}`)
    - No other semantic use of `userId` in this component — `displayName` and `netBalanceCents` are unchanged.

### New locale strings (all ACs)

- [x] `**es.json`: add ghost member strings**
  - `web/src/locales/es.json` — add under `"roster"`:
    ```json
    "addMember": "Añadir miembro",
    "addMemberTitle": "Añadir participante al grupo",
    "addMemberHint": "Esta persona podrá reclamar su perfil cuando se una por el enlace de invitación.",
    "addMemberSubmit": "Añadir",
    "addMemberSuccess": "Miembro añadido",
    "addMemberError": "No se pudo añadir el miembro. Intenta de nuevo.",
    "ghostBadge": "Sin cuenta",
    "ghostMembersCount": "{count} sin cuenta"
    ```
  - Add under `"join"`:
    ```json
    "claimTitle": "¿Eres uno de estos pobres?",
    "claimHint": "Alguien del grupo te añadió. Selecciona tu nombre para unirte directamente.",
    "claimButton": "Unirme como {name}",
    "orSeparator": "o escribe tu nombre",
    "claimSuccess": "¡Bienvenido al grupo!",
    "claimError": "No se pudo completar. Intenta de nuevo."
    ```

### `api.ts`: new functions (AC: #1, #3)

- [x] `**addGhostMember()**`
   - `web/src/features/groups/api.ts`:
    ```typescript
    export async function addGhostMember(
      token: string,
      groupId: string,
      displayName: string,
    ): Promise<{ id: string; displayName: string }> {
      return request<{ id: string; displayName: string }>(
        `/api/v1/groups/${groupId}/members`,
        { method: 'POST', token, body: { displayName } },
      )
    }
    ```
- [x] `**postClaimGhostMember()**`
  - ```typescript
  export async function postClaimGhostMember(
    inviteToken: string,
    memberId: string,
    accessToken: string,
  ): Promise<{ status: string }> {
    return request<{ status: string }>(`/api/v1/invites/${inviteToken}/claim`, {
      method: 'POST',
      token: accessToken,
      body: { memberId },
    })
  }
  ```
- [x] **Update `getInvitePreview()` return type**
  - ```typescript
  export async function getInvitePreview(
    inviteToken: string,
    accessToken: string,
  ): Promise<{
    groupId: string
    groupName: string
    unlinkedMembers: Array<{ id: string; displayName: string }>
  }> {
    return request<{ groupId: string; groupName: string; unlinkedMembers: Array<{ id: string; displayName: string }> }>(
      `/api/v1/invites/${inviteToken}`,
      { method: 'GET', token: accessToken },
    )
  }
  ```

### `MemberRosterPage.tsx`: ghost member UI + add-member sheet (AC: #1, #2)

- [x] `**MemberRosterPage.tsx**`
   - Add `AddMemberSheet` component (inline or in a new file) that renders as a Radix `Sheet`:
    - Input: display name (2–50 chars, same rules as join)
    - On submit: calls `addGhostMember(accessToken, groupId, displayName)`, shows toast on success, calls `setFetchKey(k => k + 1)` to reload roster
    - Errors: `DISPLAY_NAME_TAKEN` → show field error (reuse `t.roster.displayNameTaken` or map via `resolveApiErrorMessage`)
  - Add "Añadir miembro" button in the page header (right of title or below the member count):
    ```tsx
    <button onClick={() => setAddSheetOpen(true)} className="text-sm text-primary font-medium">
      {t.roster.addMember}
    </button>
    ```
  - Ghost member visual in the roster list: members with `userId === null` get a muted avatar (no color — bg-muted, text-muted-foreground) and a small inline badge `t.roster.ghostBadge` ("Sin cuenta") next to the display name.
  - Keep `key={member.id}` (group_members PK) for React list key — do not use `member.userId` since it's nullable.

### `JoinPage.tsx`: ghost member claim flow (AC: #3, #4, #5, #6)

- [x] `**JoinPage.tsx**`
   - Update `StateData` to include the unlinked members from preview:
    ```typescript
    interface StateData {
      groupName: string
      groupId: string
      displayName: string
      fieldError: string | null
      unlinkedMembers: Array<{ id: string; displayName: string }>
      selectedGhostId: string | null
    }
    ```
  - Add `'approved'` state to `JoinState` union.
  - In `useEffect`: populate `unlinkedMembers` from `getInvitePreview()` response.
  - In the `'form'` render state:
    - **If `unlinkedMembers.length > 0`**: render a section above the name input:
      ```tsx
      <p className="text-sm font-semibold text-foreground mb-2">{t.join.claimTitle}</p>
      <p className="text-xs text-muted-foreground mb-3">{t.join.claimHint}</p>
      <div className="flex flex-wrap gap-2 mb-4">
        {data.unlinkedMembers.map((m) => (
          <button
            key={m.id}
            type="button"
            onClick={() => setData(d => ({ ...d, selectedGhostId: d.selectedGhostId === m.id ? null : m.id }))}
            className={`px-3 py-1.5 rounded-full text-sm border transition-colors ${
              data.selectedGhostId === m.id
                ? 'bg-primary text-primary-foreground border-primary'
                : 'bg-background border-border text-foreground'
            }`}
          >
            {m.displayName}
          </button>
        ))}
      </div>
      <p className="text-xs text-muted-foreground mb-4 text-center">{t.join.orSeparator}</p>
      ```
    - Name input and submit button remain unchanged (for the "write a new name" path).
    - Submit logic: if `selectedGhostId !== null`, call `postClaimGhostMember(token!, selectedGhostId, accessToken!)` → on success `setJoinState('approved')`; on error `GHOST_MEMBER_ALREADY_CLAIMED` → show toast/error and deselect the chip. Otherwise run existing `postJoin()` logic.
  - Add `'approved'` render branch (similar to `'alreadyMember'` but with success copy):
    ```tsx
    if (joinState === 'approved') {
      return (
        <AppShell bottomSlot={<Button onClick={() => navigate(`/groups/${data.groupId}`)}>
          {t.join.goToGroup}
        </Button>}>
          <div className="pt-10 flex flex-col items-center gap-6 text-center">
            <CheckCircle className="w-7 h-7 text-primary" />
            <p className="text-base font-semibold">{t.join.claimSuccess}</p>
            {data.groupName && <GroupBadge name={data.groupName} />}
          </div>
        </AppShell>
      )
    }
    ```
  - When `unlinkedMembers` is empty, the ghost section is not rendered — existing form unchanged (AC: #5).

## Dev Notes

### The `RosterMember.id` vs `userId` split

**This is the most important change in this story.** The API now returns two IDs per roster member:

- `id` = `group_members.id` — use as React list `key` AND for all expense operations (`payerId`, `participantIds`)
- `userId` = user UUID or `null` — use ONLY for the "Tú" label check (`member.userId === currentUserId`)

Before this story, `RosterMember.id` was the user UUID. After this story, it is the `group_members` PK — which is now also what the expense API expects (the V9 migration moved `expenses.payer_id` to a `group_members.id` FK). Ghost members have `userId = null` but a valid `id`, so they appear fully in expense forms as valid payers and participants.

**Checklist for the regression fix:**

- `ExpenseFormSheet`: `formatMemberLabel` uses `m.userId` (Tú detection); default payer init, select `value`, checkbox `onChange` all use `m.id`
- `EditExpenseSheet`: same three points
- `BalancesPage`: `entry.userId` → `entry.memberId` (React key) + `BalanceEntry` interface in `api.ts`
- No other file conflates `member.id` with a user UUID (search `member.id`, `m.id` in expense-related code)

### Ghost members and `userId` in auth context

`useAuth().userId` is the user's UUID stored in localStorage. `member.userId === userId` correctly identifies "you" in the expense form label (shows "Tú"). Ghost members (`member.userId === null`) never match this check, so they display their `displayName` only. Ghost members DO appear in expense forms — they are valid payers and participants after the V9 migration.

### Chip deselect behavior in `JoinPage`

Tapping a selected chip again deselects it (sets `selectedGhostId = null`), re-enabling the name input path. This is important for the case where the user initially taps a chip but changes their mind and wants to join with their own name instead.

### `GHOST_MEMBER_ALREADY_CLAIMED` on claim attempt

If two users race to claim the same ghost chip, one will get 409. Handle this in `JoinPage` by:

1. Showing a non-modal error message near the chip ("Este nombre ya fue reclamado")
2. Refreshing the invite preview to update the unlinked members list (the chip should disappear)

### Adding the locale keys

Add new keys to `es.json` at the specific paths (`roster.`*, `join.*`). Do not add them at the top level — the existing structure maps `t = es.roster` and `t = es.join` in respective components.

### Scope of changes beyond the expense forms

- `BalancesPage` — update `entry.userId` → `entry.memberId` (React key) and `BalanceEntry` interface in `api.ts` (see tasks above)
- `BalancePanel` — unchanged: uses balance snapshot totals, not individual member IDs
- `ExpenseListItem` — unchanged: renders `payerName` (display name from expense list, not an ID)
- `PendingListPage` — unchanged: `PendingMember.id` was always `group_members.id`

### Sheet for adding ghost members

Use the existing `Sheet` / `SheetContent` / `SheetTitle` components from `web/src/components/ui/Sheet` — already used in `ExpenseFormSheet`. Follow the same sticky-footer pattern with primary submit button.

### Display name validation for adding ghost members

Use the same client-side rules as `JoinPage`: 2–50 characters. The `DISPLAY_NAME_TAKEN` API error (409) maps through the existing `resolveApiErrorMessage()` in `lib/errors.ts` if it covers `DISPLAY_NAME_TAKEN`. Check `lib/errors.ts` — if it doesn't have this code, add the Spanish string: `"Ese nombre ya está en uso en este grupo."`.

## Dev Agent Record

### Agent Model Used

kimi-k2.6 (opencode-go/kimi-k2.6)

### Completion Notes List

- Updated `RosterMember` interface in `api.ts` to include `userId: string | null` and changed `BalanceEntry` to use `memberId` instead of `userId`.
- Fixed critical regression in `ExpenseFormSheet.tsx` and `EditExpenseSheet.tsx`: `formatMemberLabel` now checks `member.userId === currentUserId` for "Tú" detection; default payer selection also uses `m.userId` to find the current user, then selects `m.id` (group_members PK) as the payer value. All expense form value/comparison logic already correctly used `m.id`.
- Updated `BalancesPage.tsx` React list key from `entry.userId` to `entry.memberId`.
- Added new locale strings to `es.json` under `roster` (add-member sheet labels, ghost badge) and `join` (claim flow labels).
- Added `DISPLAY_NAME_TAKEN` mapping to `lib/errors.ts`.
- Added `addGhostMember()`, `postClaimGhostMember()`, and updated `getInvitePreview()` return type in `api.ts`.
- Implemented `AddMemberSheet` inline in `MemberRosterPage.tsx` with Radix Sheet, display name validation (2-50 chars), toast on success, and roster refresh. Added ghost member visual distinction (muted avatar + "Sin cuenta" badge).
- Updated `JoinPage.tsx` with ghost claim flow: `unlinkedMembers` chips with toggle selection, `approved` state render branch, claim vs join submit logic, `GHOST_MEMBER_ALREADY_CLAIMED` error handling with toast and chip deselection.
- Full TypeScript build (`tsc -b && vite build`) passes successfully.

### File List

- `web/src/features/groups/api.ts` (modified)
- `web/src/features/groups/ExpenseFormSheet.tsx` (modified)
- `web/src/features/groups/EditExpenseSheet.tsx` (modified)
- `web/src/features/groups/BalancesPage.tsx` (modified)
- `web/src/features/groups/MemberRosterPage.tsx` (modified)
- `web/src/features/groups/JoinPage.tsx` (modified)
- `web/src/locales/es.json` (modified)
- `web/src/lib/errors.ts` (modified)

## Change Log

- 2026-05-11: Implemented all tasks for ghost member web features — API interfaces, expense form regression fixes, locale strings, AddMemberSheet, JoinPage claim flow. Build passes successfully.
- 2026-05-11: Post-implementation polish: fixed duplicate toast keys (`Date.now()` → `crypto.randomUUID()`), moved "Añadir miembro" button from header to sticky footer, aligned AddMemberSheet layout/spacing with ExpenseFormSheet. Story marked done.

