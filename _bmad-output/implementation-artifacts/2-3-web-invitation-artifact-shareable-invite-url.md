# Story 2.3-web: Invitation artifact — PWA (`InviteShareActions` on group hub)

Status: done

## Story

As a group member,
I want to open the group hub and copy a shareable invite link to my clipboard,
So that I can paste it in chat and friends can request to join (FR6; UX-DR7 partial — copy path only; QR display is Story 2.7).

## Split note

- **This file** owns the **`postInvite` API function**, **`InviteShareActions` component**, **Toast UI wrapper**, **fallback sheet** for copy failures, **`GroupHubPage` update** (replaces the invite placeholder section with the real invite section), and new locales.
- **Backend** (V3 migration, `invite_tokens` table, `role` column, `POST /api/v1/groups/{groupId}/invites`) lives in `**2-3-api-invitation-artifact-shareable-invite-url.md`**.
- **Order:** Implement against **2.3-api** `done` (stable invite endpoint contract).

## Acceptance Criteria

1. **Given** I open `/groups/:id` as an **approved group member**,
   **When** the group hub loads,
   **Then** the **invite section** renders `InviteShareActions` with a **"Copiar enlace"** button (replaces the "Próximamente" placeholder from 2.1-web).

2. **Given** I tap **"Copiar enlace"**,
   **When** the Clipboard API (`navigator.clipboard.writeText`) **succeeds**,
   **Then** the invite URL (`window.location.origin + '/join/' + token`) is placed in the OS clipboard and a **toast** shows **"Enlace copiado"** (short duration, polite `aria-live` region).

3. **Given** I tap **"Copiar enlace"**,
   **When** the Clipboard API **fails** (permission denied, insecure context, browser refusal),
   **Then** a **fallback bottom sheet** opens showing the full invite URL as selectable text, with Spanish instructions and a **"Intentar de nuevo"** copy button.

4. **And** the invite URL is fetched **lazily** (only when the user taps "Copiar enlace" for the first time); it is **not** fetched on group hub load. Subsequent taps reuse the cached URL within the session.

5. **And** the **group hub** shows the group name as a heading; if `GET /api/v1/groups/:id` returns `403` or `404`, the PWA navigates to home with a brief Spanish error message (behavior unchanged from 2.1-web — verify it still works after this story's changes).

6. **And** a **manual verification checklist** is added to the README `web` section:
   (a) Any approved member opens group hub → invite "Copiar enlace" button is visible;
   (b) Member taps "Copiar enlace" → pasting in any text field shows `http://localhost:5173/join/{token}`;
   (c) After copying, toast "Enlace copiado" appears and disappears automatically.

## Tasks / Subtasks

- [x] **Web: `postInvite` API function** (AC: #4)
  - In `web/src/features/groups/api.ts`: add `postInvite(groupId: string): Promise<{ token: string }>`
  - Uses `apiFetch` from `http.ts` with `method: 'POST'`
  - Endpoint: `POST /api/v1/groups/{groupId}/invites`
  - Maps `ApiError` codes (especially `403`) to Spanish strings; `403` should never be seen if the UI guards correctly, but handle defensively

- [x] **Web: Toast UI wrapper** (AC: #2)
  - `web/src/components/ui/Toast.tsx`: wrap Radix UI Toast primitives (`@radix-ui/react-toast`)
  - Expose: `useToast()` hook + `<Toaster />` provider component
  - Props: `{ message: string; duration?: number }` (default ~2500ms)
  - Render with `role="status"` and `aria-live="polite"` (per UX-DR7, UX-DR11 clipboard confirmation)
  - Direction 1 styling: muted teal accent for success, no color-alone reliance
  - Add `<Toaster />` to `web/src/main.tsx` so it's globally available

- [x] **Web: `InviteShareActions` component** (AC: #1–#4)
  - `web/src/features/groups/InviteShareActions.tsx`
  - Props: `{ groupId: string }`
  - Internal state: `{ inviteUrl: string | null; copying: boolean; showFallback: boolean }`
  - **"Copiar enlace"** button behavior:
    1. If `inviteUrl` is null: call `postInvite(groupId)`, construct `window.location.origin + '/join/' + data.token`, cache in state
    2. Call `navigator.clipboard.writeText(inviteUrl)`
    3. On success: show toast (`useToast()` hook) with `t('groups.invite.copied')`; set `copying = false`
    4. On failure: set `showFallback = true` to open fallback sheet
  - **Fallback sheet**: Radix `Dialog` styled as a bottom sheet (or a `Sheet` component from `components/ui/`) — shows the full URL as a `<p>` with `user-select: all` styling + a secondary "Intentar de nuevo" button that retries `navigator.clipboard.writeText`
  - Button style: secondary/outline (not primary — the section-level primary on the hub is reserved for "Añadir gasto" in Story 3.1)
  - Accessibility: `aria-label="Copiar enlace de invitación"` on button; `aria-live="polite"` on copy status; focus restored to "Copiar enlace" button when fallback sheet closes

- [x] **Web: update `GroupHubPage`** (AC: #1, #5)
  - `web/src/features/groups/GroupHubPage.tsx`
  - Replaced the invite placeholder section with `<InviteShareActions groupId={id!} />`
  - All approved members see `InviteShareActions` — no membership-role guard needed in the component or page.

- [x] **Web: locales** (AC: #1–#3, #6)
  - Added to `web/src/locales/es.json` under `groups.invite.*`
  - The key `groups.hub.inviteSection` and `groups.hub.comingSoon` kept from 2.1-web

- [x] **README** (AC: #6)
  - Added manual verification subsection to `web/README.md` (items a–g)

## Dev Notes

### Invite URL construction — web side

```typescript
// In InviteShareActions, after receiving the token from postInvite:
const inviteUrl = window.location.origin + '/join/' + data.token;
```

`window.location.origin` gives `http://localhost:5173` in dev and the real domain in prod. This requires no configuration — the web always knows its own origin.

The `/join/:token` route is a placeholder from 2.2-web (`JoinPlaceholderPage`). In Story 2.4-web it will become the real join flow. The URL format must stay consistent across 2.3, 2.4, and 2.7.

### `postInvite` API function

```typescript
export async function postInvite(groupId: string): Promise<{ token: string }> {
  return apiFetch<{ token: string }>(`/api/v1/groups/${groupId}/invites`, {
    method: 'POST',
  });
}
```

Uses the existing `apiFetch` from `web/src/lib/http.ts`. The `apiFetch` wrapper converts HTTP errors to `ApiError` instances with a `code` field.

### `InviteShareActions` — lazy fetch and caching

The invite token should be fetched **only when needed**, not on hub load:

```typescript
const [inviteUrl, setInviteUrl] = useState<string | null>(null);
const [copying, setCopying] = useState(false);
const [showFallback, setShowFallback] = useState(false);

async function handleCopy() {
  setCopying(true);
  let url = inviteUrl;
  if (!url) {
    try {
      const data = await postInvite(groupId);
      url = window.location.origin + '/join/' + data.token;
      setInviteUrl(url); // cache for subsequent taps
    } catch {
      // show error inline or reuse showFallback
      setCopying(false);
      return;
    }
  }
  try {
    await navigator.clipboard.writeText(url);
    showToast(t('groups.invite.copied'));
  } catch {
    setShowFallback(true);
  }
  setCopying(false);
}
```

### Fallback sheet — Radix Dialog as bottom sheet

Use the Radix `Dialog` primitive styled as a bottom sheet for the clipboard fallback. If a `Sheet` component does not yet exist in `components/ui/`, create a minimal one for this story:

```tsx
// web/src/components/ui/Sheet.tsx (minimal for 2.3)
// Wrap Radix Dialog with bottom-anchored positioning
```

The fallback content:
```tsx
<Sheet open={showFallback} onClose={() => setShowFallback(false)}>
  <h2>{t('groups.invite.fallbackTitle')}</h2>
  <p>{t('groups.invite.fallbackInstructions')}</p>
  <p style={{ userSelect: 'all', wordBreak: 'break-all' }}>{inviteUrl}</p>
  <Button onClick={retryClipboard}>{t('groups.invite.retryButton')}</Button>
  <Button variant="secondary" onClick={() => setShowFallback(false)}>
    {t('groups.invite.close')}
  </Button>
</Sheet>
```

`word-break: break-all` is important — the invite URL is long and must not overflow on 320px screens.

### Clipboard API — browser behavior notes

- `navigator.clipboard.writeText()` requires a **secure context** (HTTPS or `localhost`). In dev, `localhost` counts as secure.
- It also requires a **user gesture** to initiate (the button tap satisfies this).
- On Safari iOS, the API may fail if called **asynchronously** after an `await` (the user gesture context is lost). To mitigate: minimize async work before calling `writeText`. If the `inviteUrl` is already cached (subsequent taps), `writeText` can be called immediately without any `await` before it.
- The fallback sheet is the safety net for all clipboard failures; it must always be reachable.

### Toast component — Radix Toast

Install `@radix-ui/react-toast` if not already in `package.json` (it's part of the Radix UI family; justify in PR text per architecture rule on new dependencies). Wrap as a thin in-repo component:

```tsx
// web/src/components/ui/Toast.tsx
// Export: useToast() hook + <Toaster /> provider
// Toaster renders a RadixToast.Viewport anchored to bottom-center on mobile
```

Add `<Toaster />` to `web/src/app/providers.tsx` (or the AppShell root) so toasts are globally available.

### Architecture compliance

- Feature folder: `web/src/features/groups/` — all new components here
- UI wrappers: `web/src/components/ui/Toast.tsx` and `web/src/components/ui/Sheet.tsx`
- No new npm dependencies needed **except** `@radix-ui/react-toast` (if not already present — check `package.json` before adding)
- `apiFetch` from `web/src/lib/http.ts` — do **not** write a new fetch wrapper
- No `react-query` or `swr` — plain `useState` / `useEffect` per architecture

### Previous story intelligence

- **`GroupHubPage.tsx`** (from 2.1-web): exists with placeholder sections. Replace the invite placeholder section with `<InviteShareActions groupId={id} />` — rendered for all approved members. The rest of the hub (header, back nav, members/expenses placeholders) remains unchanged.
- **Locales** (from 2.1-web and 2.2-web): add new keys under `groups.invite.*`. The `groups.hub.inviteSection` key already exists — no change needed there.
- **`Button` from `components/ui/`** — use it; do not import raw Radix primitives in feature code.
- **`web/src/components/ui/`** already has `Button`, `Input`, `Label` (from 1.6-web). Add `Toast` and `Sheet` as new wrappers in the **same folder**.

### UX references

- **Design mockup**: see `docs/designs/GroupHub.png` — shows the "Compartir" (share/invite) button at the bottom of the group hub alongside the primary "Añadir gasto" button. The invite action is rendered as a secondary button in the bottom action bar.
- **UX-DR7** (partial): `InviteShareActions` implements the "copy invite link" path of UX-DR7. The "show QR" path (`InviteQrSheet`) is **deferred to Story 2.7** — do not implement QR in this story.
- **UX-DR7**: "Copy invite link, optional show QR (encode same URL for display), optional Web Share API where available; fallback if copy fails (second tap, show full URL in sheet)." → This story implements copy + fallback sheet. Web Share API and QR are out of scope for 2.3.
- Button hierarchy: the invite "Copiar enlace" button is **secondary/outline** — the primary action on the group hub is "Añadir gasto" (Story 3.1). Do not make the copy button primary-styled.
- Toast duration: ~2500ms is appropriate; do not auto-dismiss faster than 2000ms (accessibility consideration for users with screen magnification who may need time to read it).

### References

- [Design: `docs/designs/GroupHub.png` — Group hub mockup showing "Compartir" secondary button alongside "Añadir gasto" primary]
- [Source: `_bmad-output/planning-artifacts/epics.md` — Epic 2 Story 2.3]
- [Source: `_bmad-output/planning-artifacts/ux-design-specification.md` — UX-DR7, Component Strategy InviteShareActions, Button Hierarchy, Feedback Patterns, Accessibility Strategy]
- [Source: `_bmad-output/planning-artifacts/architecture.md` — Client fetch patterns, Web feature folders]
- [Source: `_bmad-output/planning-artifacts/prd.md` — FR6]
- [Source: `_bmad-output/implementation-artifacts/2-3-api-invitation-artifact-shareable-invite-url.md` — API contract: POST /invites returns { token }]
- [Source: `_bmad-output/implementation-artifacts/2-1-web-create-a-named-group.md` — GroupHubPage structure, getGroup pattern, locales pattern, auth context]
- [Source: `_bmad-output/implementation-artifacts/2-2-web-home-group-list-and-empty-state-entry-points.md` — GroupListItem, apiFetch pattern, JoinPlaceholderPage at /join]

## Dev Agent Record

### Agent Model Used

claude-sonnet-4-6

### Debug Log References

None — implementation was straightforward.

### Completion Notes List

- Installed `@radix-ui/react-toast@1.2.15` (new dependency, justified by Toast requirement).
- `postInvite` follows the same `request()` pattern as all other API functions in `groups/api.ts`; takes `token` as first arg consistent with `getGroup` / `createGroup`.
- `Toaster` wraps the full React tree in `main.tsx` (outermost, above `AuthProvider`) so `useToast()` works on all routes including unauthenticated ones.
- Fallback Sheet uses existing `Sheet` / `SheetContent` / `SheetTitle` / `SheetDescription` wrappers from 2.2-web — no new primitives needed.
- Focus is restored to the "Copiar enlace" button when the fallback sheet closes via `copyButtonRef`.
- GroupHubPage invite section heading removed as per story spec (just `<InviteShareActions>` inside the section, no `<h2>`).
- Locale key `groups.invite.copyAriaLabel` added (not in original spec but needed for accessibility).

### File List

- `web/package.json` — added `@radix-ui/react-toast`
- `web/package-lock.json` — updated lockfile
- `web/src/features/groups/api.ts` — added `postInvite`
- `web/src/components/ui/Toast.tsx` — new: `useToast()` hook + `Toaster` provider
- `web/src/components/ui/index.ts` — exported `useToast`, `Toaster`
- `web/src/main.tsx` — wrapped tree with `<Toaster>`
- `web/src/features/groups/InviteShareActions.tsx` — new component
- `web/src/features/groups/GroupHubPage.tsx` — replaced invite placeholder with `<InviteShareActions>`
- `web/src/locales/es.json` — added `groups.invite.*` keys
- `web/README.md` — added Story 2.3-web manual verification section

## Change Log

- 2026-05-05: Initial implementation of Story 2.3-web — `InviteShareActions` component, Toast UI wrapper, `postInvite` API function, locale keys, README verification checklist.

## Story context generation

Split from Epic 2 Story 2.3 — PWA slice only; `ready-for-dev`.
