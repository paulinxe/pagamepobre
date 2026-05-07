# Story 2.7-web: Invite share affordances — PWA (QR display)

Status: done

## Split note

- **This file** is the **entire** Story 2.7 — it is a **pure PWA story** with **zero backend changes**.
- **No backend counterpart** exists because the invite URL is already produced by Story 2.3 (`POST /groups/{groupId}/invites` → `{ token }`, client constructs `window.location.origin + '/join/' + token`). The QR encodes that same URL; no new API is needed.
- **Depends on:** 2.3-web (`InviteShareActions`, `postInvite`, `inviteUrl` cache), 2.3-api (`POST /invites` endpoint), 2.1-web (`GroupHubPage` bottom action bar), `Sheet` from `components/ui/`, auth context from Epic 1.

## Story

As a group member,  
I want to show a QR encoding the same invite URL for in-person sharing,  
So that table-side joins match chat link joins (UX-DR7; Journey B/E).

## Acceptance Criteria

1. **Given** the invite URL from Story 2.3 (already cached in `InviteShareActions` as `inviteUrl`),
  **When** I tap **"Mostrar QR"** (label from locales) inside the group hub bottom action bar,
   **Then** a `Sheet` opens rendering a QR code image that encodes **the exact same URL** the copy action uses (`window.location.origin + '/join/' + token`). No parallel protocol.
2. **And** if the `inviteUrl` is not yet cached (the user taps "Mostrar QR" before "Copiar enlace"), the component calls `postInvite()` first, caches the result, and then renders the QR — same lazy-fetch pattern as the copy flow (AC #4 from 2.3-web).
3. **And** while the QR image is being generated (library computation), a loading state (spinner or skeleton) is shown inside the sheet.

4. **And** the QR sheet has a "Cerrar" button that dismisses the sheet.

5. **And** the QR image is **cached** in component state so reopening the sheet does not regenerate the QR.

6. **And** a **manual verification checklist** is added to the README `web` section:
   (a) Open group hub as any approved member → "Mostrar QR" button visible in bottom action bar.
   (b) Tap "Mostrar QR" → bottom sheet opens with QR code.
   (c) Scan the QR with a phone camera → opens the same URL as `origin/join/{token}`.
   (d) Tap "Mostrar QR" before "Copiar enlace" → QR still renders (lazy fetch works).
   (e) Reopen the QR sheet → QR displays instantly (cached, no re-fetch).
   (f) QR sheet → tap "Cerrar" → sheet dismisses.

## Tasks / Subtasks

### QR library dependency (AC: #1, #3)

- [x] Install a QR code generation library as a new npm dependency.
  - **Recommendation:** `qrcode` (npm package `qrcode`, ~zero dependencies, generates data-URI or canvas). Avoid `qrcode.react` (React-specific renderer) — a plain JS library + React wrapper in-repo keeps the dependency surface minimal.
  - Add `"qrcode": "^1.5.x"` to `package.json` dependencies (check latest stable at time of implementation).
  - **Justify** the new dependency in the PR description per architecture rule ("Avoid new npm dependencies without story-level justification").
- [x] Create a thin in-repo wrapper (no new `components/ui/` entry for the QR itself — keep it feature-local):
  - In `web/src/features/groups/InviteQrCode.tsx`:
    ```tsx
    import { useEffect, useRef, useState } from 'react'
    import QRCodeLib from 'qrcode'

    interface Props {
      url: string
    }

    export function InviteQrCode({ url }: Props) {
      const canvasRef = useRef<HTMLCanvasElement>(null)
      const [error, setError] = useState(false)

      useEffect(() => {
        let cancelled = false
        QRCodeLib.toCanvas(canvasRef.current, url, {
          width: 256,
          margin: 1,
          color: { dark: '#1e293b', light: '#ffffff' },
          errorCorrectionLevel: 'M',
        }).catch(() => {
          if (!cancelled) setError(true)
        })
        return () => { cancelled = true }
      }, [url])

      if (error) {
        return <p className="text-sm text-destructive">{/* locale key */}</p>
      }

      return (
        <div className="flex justify-center bg-white rounded-lg p-4">
          <canvas ref={canvasRef} className="w-64 h-64" aria-label="Código QR de invitación" />
        </div>
      )
    }
    ```
  - QR colors: use Tailwind tokens from Direction 1 (`neutral-800` dark, `white` light) — not hardcoded hex in production, but the `qrcode` library requires CSS-style color strings.
  - `errorCorrectionLevel: 'M'` (~15% damage tolerance) provides a balance between density and scannability on phone screens.
  - `margin: 1` keeps the quiet zone compact for mobile display.
  - `width: 256` produces a clean square on mobile; the canvas is sized via CSS `w-64 h-64`.

### Update `InviteShareActions` — QR display (AC: #1–#5)

- [x] Modify `web/src/features/groups/InviteShareActions.tsx`:
  - Add new state: `showQrSheet` (boolean), `qrUrl` (string | null, cached QR target).
  - `handleCopy` should also cache the URL as `qrUrl` so QR reuses the same cached URL (one fetch, both features):
    ```tsx
    setInviteUrl(url)
    setQrUrl(url)   // <-- add this line in handleCopy after url is set
    ```
  - Add `handleShowQr()` function:
    ```tsx
    async function handleShowQr() {
      if (qrUrl) {
        setShowQrSheet(true)
        return
      }
      // Lazy fetch if not yet cached
      try {
        const data = await postInvite(accessToken!, groupId)
        const url = window.location.origin + '/join/' + data.token
        setInviteUrl(url)
        setQrUrl(url)
        setShowQrSheet(true)
      } catch (err) {
        setFetchError(err instanceof ApiError && err.status === 403 ? t.error : t.error)
      }
    }
    ```
  - Add a **"Mostrar QR"** button in the return JSX, between the "Copiar enlace" button and the fallback Sheet:
    ```tsx
    <Button
      variant="outline"
      size="lg"
      className="w-full gap-2"
      onClick={handleShowQr}
      aria-label={t.qrButtonAriaLabel}
    >
      <QrCode className="w-4 h-4 shrink-0" />
      {t.qrButton}
    </Button>
    ```
    - Import `QrCode` from `lucide-react` (already in the project; already imported in `GroupHubPage`).
  - Add the QR `Sheet` component:
    ```tsx
    <Sheet open={showQrSheet} onOpenChange={(open) => { if (!open) setShowQrSheet(false) }}>
      <SheetContent>
        <SheetTitle>{t.qrTitle}</SheetTitle>
        <SheetDescription className="mt-1">{t.qrDescription}</SheetDescription>
        {qrUrl && (
          <div className="mt-4 flex justify-center">
            <InviteQrCode url={qrUrl} />
          </div>
        )}
        {showQrSheet && !qrUrl && (
          <div className="mt-4 flex justify-center">
            <p className="text-sm text-muted-foreground">{t.qrLoading}</p>
          </div>
        )}
        <Button variant="secondary" className="w-full mt-4" onClick={() => setShowQrSheet(false)}>
          {t.close}
        </Button>
      </SheetContent>
    </Sheet>
    ```
  - Import `QrCode` from `lucide-react` (already in the project; already imported in `GroupHubPage`).

### Remove placeholder "Ver QR" from GroupHubPage (AC: #1)

- [x] In `web/src/features/groups/GroupHubPage.tsx`, remove the placeholder "Ver QR" button (lines 186-194):
  ```tsx
  // REMOVE these lines:
  <Button variant="outline" size="lg" className="w-full gap-2" onClick={() => showToast(t.comingSoon)}>
    <QrCode className="w-4 h-4 shrink-0" />
    {t.verQr}
  </Button>
  ```
  - The QR action is now part of `InviteShareActions`, which is already mounted in the same section. Keep `InviteShareActions` where it is.
  - Do **not** remove the `QrCode` import from `GroupHubPage` — it may still be used elsewhere; the linter will warn if unused.

### Locales (AC: #1–#8)

- [x] Add to `web/src/locales/es.json` under `groups.invite`:
  ```json
  "qrButton": "Mostrar QR",
  "qrButtonAriaLabel": "Mostrar código QR de invitación",
  "qrTitle": "Código QR de invitación",
  "qrDescription": "Tus amigos pueden escanear este código para unirse al grupo.",
  "qrLoading": "Generando código QR…",
  "qrError": "No se pudo generar el código QR."
  ```
  - All strings in Spanish.
  - Follow existing locale pattern: import `es` directly, destructure with `const t = es.groups.invite`.
  - `shareTitle` and `shareText` are used as `navigator.share({ title, text, url })` params — the OS shows them in the share sheet preview.

### README (AC: #9)

- [x] Add manual verification subsection to README under the `web` section (items a–g from AC #9).

## Dev Notes

### No backend changes — this is pure PWA

The invite URL is already returned by `POST /api/v1/groups/{groupId}/invites` (2.3-api) and constructed in the client as `window.location.origin + '/join/' + token` (2.3-web). The QR simply encodes that same URL. Zero new API endpoints, migrations, or model changes.

### QR library: `qrcode` (npm)

Use `qrcode` (not `qrcode.react`, not `react-qr-code`). It is a mature, dependency-light library that generates QR codes to canvas or data-URI. No React-specific wrapper is needed — wrap it in a thin feature-local component (`InviteQrCode` in `features/groups/`).

The `toCanvas()` method is used rather than `toDataURL()` because a canvas element gives the browser more control over rendering and avoids a large base64 string in the DOM.

**Lazy loading (optional optimization):** If bundle size concerns arise, the QR library can be dynamically imported: `const QRCodeLib = await import('qrcode')`. However, `qrcode` is ~33KB gzipped and is acceptable for initial bundle given the PWA is already ~300KB+. This optimization can be deferred to a later story.

### One URL, all paths — no parallel protocol

The QR encodes `window.location.origin + '/join/' + token` — the **exact same URL** that the clipboard copy action uses. The `/join/:token` route is handled by `JoinPage` (2.4-web). When someone scans the QR with their phone camera, the OS opens the URL in their browser, which loads the PWA, which routes to the join flow. This is the same behavior as tapping a chat link.

### QR generation in `useEffect` — cleanup

The `InviteQrCode` component generates the QR in a `useEffect` with a `cancelled` flag. If the component unmounts before `QRCodeLib.toCanvas()` resolves, the cancelled flag prevents state updates on an unmounted component. Follow the same pattern used in `GroupHubPage` (cancelled boolean in `useEffect`).

### Architecture compliance

- **Feature folder:** `web/src/features/groups/` — `InviteQrCode.tsx` lives here (not in `components/ui/`).
- **Modify**, don't create: `InviteShareActions.tsx` already exists — extend it, don't replace it or create a second share component.
- **Layering:** `InviteShareActions` → `postInvite` (from `api.ts`) → `apiFetch` (from `lib/http.ts`). No new fetch wrappers.
- **No `react-query` or `swr`** — plain `useState` + `useEffect` per architecture.
- **One new npm dependency:** `qrcode` — justify in PR text. No other new packages.
- **Button variant:** "Mostrar QR" is `variant="outline"` (secondary) — the primary action "Añadir gasto" (Story 3.1) is reserved for the main hub action.
- **No raw Radix primitives** in feature code — use `Sheet`, `SheetContent`, `SheetTitle`, `SheetDescription` from `components/ui/Sheet`.

### Previous story intelligence

- `**InviteShareActions.tsx`** (2.3-web, 119 lines): handles clipboard copy, fallback sheet, lazy fetch of `inviteUrl`. Extend this file — add QR button and QR sheet. Do NOT create `InviteShareActionsV2` or similar.
- `**GroupHubPage.tsx**` (2.1-web, extended in 2.3, 2.5, 2.6-web): has placeholder "Ver QR" button (lines 186–194). Remove it — the QR action now lives in `InviteShareActions`. The bottom action bar layout: `InviteShareActions` section is already rendered; it will now contain two buttons (Copiar enlace + Mostrar QR) instead of one.
- `**Sheet` from `components/ui/Sheet**`: wraps Radix Dialog, positioned at bottom. Already used for clipboard fallback sheet in the same component. Reuse for QR display.
- `**useToast**` (2.3-web): context-based Radix Toast. Use for clipboard copy success only — do not toast on QR open or close.
- `**Button**` (1.6-web): variants `outline`, `secondary`, `ghost`; sizes `default`, `sm`, `lg`. Use `variant="outline" size="lg"` for "Mostrar QR".
- `**apiFetch` and `ApiError**` (`http.ts`, 1.3-web): handles Bearer + `ApiError { code, message }`. `postInvite` already uses it.
- **Locales pattern** (2.1-web+): `import es from '../../locales/es.json'`, destructure `const t = es.groups.invite`. Add new keys under `groups.invite`. No i18next.
- `**lucide-react`** icons: `QrCode`, `Link`, `Copy` all available.

### UX references

- **UX-DR7**: "Implement `InviteShareActions` for creator: copy invite link, optional **show QR** encoding the **same URL**, optional Web Share API where available; fallback if copy fails (second tap, show full URL in sheet)." — The optional Web Share API is intentionally omitted from this story: the "Copiar enlace" button already covers remote sharing via clipboard paste into chat, and the QR sheet is for in-person scanning only.
- **UX-DR4**: Single `openInviteUrl(url)` used by deep link, QR success, and paste submit → one join navigation path.
- **UX-DR13**: One primary per view; destructive only in titled dialogs. QR is a secondary affordance — outline button.
- **UX-DR16**: Mobile-first 320–430px. `Sheet` already uses `pb-safe` for notched devices.
- **UX-DR19**: Spanish-only visible strings from `locales/`.
- **Journey A (Creator flow)**: "Share link or show QR for in-person join" — the QR is an alternative to the copy button for table-side sharing.
- **Journey B (Invited member flow)**: "QR-specific UX: primary label e.g. Unirse con código QR; camera permission only after short rationale" — this is for the scanner side (Story 6.5), not the display side.
- **Journey E**: "QR payload is exactly the shareable invite URL — no parallel join protocol."

### References

- [Source: `_bmad-output/planning-artifacts/epics.md` — Epic 2 Story 2.7]
- [Source: `_bmad-output/planning-artifacts/prd.md` — FR6]
- [Source: `_bmad-output/planning-artifacts/ux-design-specification.md` — UX-DR4, UX-DR7, Journey A, Journey B, Journey E, Component Strategy InviteShareActions]
- [Source: `_bmad-output/planning-artifacts/architecture.md` — Web feature folders, lib/ helpers, minimal client fetch pattern, dependency policy]
- [Source: `_bmad-output/implementation-artifacts/2-3-api-invitation-artifact-shareable-invite-url.md` — API contract: `POST /invites` returns `{ token }`, URL-safe base64]
- [Source: `_bmad-output/implementation-artifacts/2-3-web-invitation-artifact-shareable-invite-url.md` — `InviteShareActions` component, `postInvite` API function, Toast wrapper, clipboard fallback Sheet, `inviteUrl` construction]
- [Source: `_bmad-output/implementation-artifacts/2-1-web-create-a-named-group.md` — `GroupHubPage` structure, locales pattern, auth context]

## Dev Agent Record

### Agent Model Used

{{agent_model_name_version}}

### Debug Log References

### Completion Notes List

- Installed `qrcode` npm package and `@types/qrcode` dev dependency for TypeScript support.
- Created `InviteQrCode.tsx` feature-local wrapper component using `qrcode.toCanvas()` with cleanup flag pattern.
- Extended `InviteShareActions.tsx` with QR button, lazy-fetch `handleShowQr()`, and QR Sheet — reuses existing `postInvite` and `Sheet` patterns.
- Cached QR URL in component state alongside `inviteUrl` so both copy and QR share one fetch.
- Removed placeholder "Ver QR" button from `GroupHubPage.tsx`; QR action now lives inside `InviteShareActions`.
- Added Spanish locale strings for QR button, sheet title, description, loading, and error states.
- Added manual verification checklist to README.md under Web section.
- TypeScript build passes; all new code is lint-free. Pre-existing lint errors in `Dialog.tsx`, `Sheet.tsx`, `Toast.tsx`, `JoinPage.tsx`, and `PendingListPage.tsx` are unchanged.

### File List

- `web/package.json` — added `qrcode` dependency and `@types/qrcode` devDependency
- `web/src/features/groups/InviteQrCode.tsx` — new QR canvas wrapper component
- `web/src/features/groups/InviteShareActions.tsx` — added QR button, QR sheet, `qrUrl` state, and `handleShowQr()`
- `web/src/features/groups/GroupHubPage.tsx` — removed placeholder QR button
- `web/src/locales/es.json` — added QR-related locale keys under `groups.invite`
- `README.md` — added Story 2.7 manual verification checklist

## Change Log

- 2026-05-07 — Story file created from Epic 2 Story 2.7. Pure PWA story — no backend counterpart needed (invite URL already exists from 2.3). `ready-for-dev`.
- 2026-05-07 — Implementation complete. All tasks/subtasks finished, build passes, status updated to `review`.

## Story context generation

Epic 2 Story 2.7 — PWA-only slice (no API changes required); `ready-for-dev`.