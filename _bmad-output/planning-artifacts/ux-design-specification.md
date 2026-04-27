---

## stepsCompleted:
  - 1
  - 2
  - 3
  - 4
  - 5
  - 6
  - 7
  - 8
  - 9
  - 10
  - 11
  - 12
  - 13
  - 14
lastStep: 14
status: complete
completedAt: "2026-04-17"
workflowType: ux_design
inputDocuments:
  - _bmad-output/planning-artifacts/prd.md
  - _bmad-output/planning-artifacts/architecture.md
  - _bmad-output/planning-artifacts/implementation-readiness-report-2026-04-16.md
  - docs/user-identification.md
  - docs/friendly-ready.txt

# UX Design Specification pagamepobre

**Author:** God
**Date:** 2026-04-17

---



## Executive Summary

### Project Vision

pagamepobre is a friend-first progressive web app for small groups who already trust each other: create a group, share an invite, approve joins, log expenses together, see who owes whom, copy a structured balance summary into chat apps, then mark the group settled. Groups are deliberately short-lived (30-day maximum lifetime) and then removed—aligned with trips and ad-hoc splits rather than a permanent social ledger. The experience is Spanish-only, mobile-first, usable offline with later sync, and ships without third-party advertising or behavioral analytics in the PWA client.

### Target Users

Primary users are people in existing friend networks who want Splitwise-class clarity without native install pressure, email-based signup, or tracker-heavy consumer apps. They are typically smartphone-first, use chat apps for coordination, and value fairness (everyone can contribute expenses; any member can drive settlement). A secondary stakeholder is the builder-operator, who needs aggregate observability, universal rate limiting, and demonstrably correct settlement math—constraints that show up in UX as clear error states, sync status, and resilient flows under server refusal or poor connectivity.

### Key Design Challenges

- **Identity and session UX:** Hybrid Bearer + HttpOnly refresh requires careful first-visit vs returning-user flows, explicit handling when `/refresh` fails, and honest messaging when password or stored userId is lost (no email recovery).
- **Trust in the ledger:** Users must believe balances and edits; offline capture, rate limits, and retries must surface **what is queued, what is live, and what failed** without contradictory numbers.
- **Membership without push:** Creators must notice pending join requests through in-app affordances alone; invited users need understandable pending vs approved states.
- **Lifecycle and closure:** Thirty-day group expiry and “Settled” must be understandable and emotionally acceptable—no surprise data loss without prior mental model.
- **Mobile-only density:** Core flows (auth, create/join, expenses with splits, balances, share, settle) must remain usable on small screens with accessible touch targets and font scaling (baseline ~130%).

### Design Opportunities

- **Chat-native settlement:** Optimize for “show the same text in the group chat” via structured clipboard export, reducing screenshot friction and aligning with where money actually moves.
- **Bounded trust product narrative:** Pair member-approved join with a hard retention ceiling as a coherent story: small circle, explicit gate, limited cloud footprint—differentiated from “forever ledger” competitors.
- **Minimal-PII clarity as polish:** Fewer steps than email-account apps; if copy and visual hierarchy are strong, the unconventional auth model can feel intentional and modern rather than fragile.

## Core User Experience

### Defining Experience

The core loop is maintaining a **shared, trusted ledger** for a small friend group: **log expenses** (who paid, who participates), **review computed balances** (“who owes whom”), **export a structured summary to the clipboard** for the group chat, then **mark the group settled** after real-world payments. Around that loop sit **group creation**, **invite link sharing**, **join with display name**, **member approval** of pending members (any approved member may act), and **session continuity** (silent refresh when possible; password re-entry when the session is dead—without creating a duplicate identity). If one interaction must be nailed for the product to feel “real,” it is **trust in balances and membership state** on a phone, in Spanish, often in messy, bursty social moments.

### Platform Strategy

**Progressive web app**, **mobile-only** as the design target: last two major versions of **Chrome, Firefox, and Safari** on **Android and iOS**. Interaction is **touch-first**; wide viewports, if encountered, get at most a **centered phone-width column**—no dedicated desktop UX. **Spanish-only** copy in v1 (no runtime language switch). **Offline-tolerant** usage and **universal rate limiting** on the API imply client UX for **queued writes**, **retries with idempotency**, and **stable error codes** mapped to clear Spanish messaging. **Hybrid auth:** short-lived **Bearer access token in memory**, long-lived **refresh in an HttpOnly cookie** on `**POST /refresh`** with `credentials: 'include'`; `**userId` in localStorage** for returning-user re-auth. **No third-party advertising or behavioral analytics scripts** in the PWA shell. **Accessibility:** core flows usable with larger system text (~130% target) and baseline keyboard/focus/contrast expectations, with WCAG 2.1 AA as stretch where feasible.

### Effortless Interactions

- **Reload while still “logged in”:** when the refresh cookie is valid, the user lands back in the app **without re-entering a password**.
- **Join flow:** open invite link → **display name** → **Join** → clear **pending** state until approved.
- **Share:** from the balance view, **one primary action** copies a **structured, paste-ready** summary for WhatsApp/Telegram.
- **Competitor steps removed:** no email verification, no app-store install requirement, no push dependency for v1 pending-join awareness (replaced by **clear in-app surfacing** for the creator).
- **Under failure:** capture **expense intent locally** when the network or server refuses work; show **sync status** and safe retry without duplicate ledger entries (server idempotency supports this).

### Critical Success Moments

- **Pending join is noticed:** the creator discovers “someone is waiting” **inside the app** without notifications.
- **First shared truth in chat:** the pasted balance summary matches what everyone sees on screen—**no screenshot gymnastics**.
- **Balances feel right:** small-group math matches manual checks; errors here are product failure.
- **Session recovery is intelligible:** after a dead refresh, the user understands **password again** vs **first-time setup** and never accidentally **forks** their identity when `userId` exists.
- **Closure:** marking **Settled** and understanding **30-day group lifetime** feel **fair and expected**, not like silent data loss.
- **First-time success:** a new visitor completes **password → working app → create group** on a mid-tier phone within the product’s performance envelope.

### Experience Principles

1. **Ledger truth first** — UI states, copy, and sync indicators must never contradict authoritative balances or membership.
2. **Meet users in chat** — optimize for **clipboard handoff** to the channels where money actually moves.
3. **Honest minimal identity** — fewer steps than email-based apps; **explicit** tradeoffs when passwords or `userId` are lost.
4. **Mobile calm under stress** — thumb-friendly layouts, **loading** for >200 ms client work, and **actionable** handling of offline, **429**, and auth errors.
5. **Bounded social scope** — member-approved membership and **time-bounded groups** are a coherent story, reflected consistently in IA and messaging.

## Desired Emotional Response

### Primary Emotional Goals

Users should feel **calmly in control** of money-adjacent information: the app reads as a **small, serious tool for friends**, not a noisy consumer product. The dominant affect is **trust**—in balances, in who is in the group, and in what will happen when connectivity or sessions fail. A close second is **relief**: fewer hoops than “real” finance apps (**no email**, **no install pressure**), so using it feels **proportionate** to a weekend trip or ad-hoc split. When things go well, people should feel **fairness and closure** (“we’re square,” “the thread can stop being the ledger”). A story-worthy moment is **paste-ready clarity in chat**—the emotional payoff of **everyone seeing the same numbers** without screenshots or arguments about who wrote what.

### Emotional Journey Mapping

- **First open (cold start):** **Curious and lightly cautious**—password-only identity should feel **clear and intentional**, not sneaky. Copy and layout should reduce **“is this sketchy?”** before the first successful action.
- **During the core loop (expenses + balances):** **Focused and confident**—dense information should feel **legible**, not overwhelming; loading and sync states should prevent **free-floating doubt** about whether totals are current.
- **Invite / pending / approve:** Invited users feel **welcome but visibly “not in yet”** (pending is honest, not humiliating). Creators feel **responsible but not nagged**—pending is easy to notice **without push**, without guilt-trippy urgency.
- **Share to chat:** **Satisfied and slightly proud**—one tap to a **clean block of text** that matches the screen; this is a **micro-triumph** worth mentioning to friends.
- **After Settled / near expiry:** **Closure**, not dread—**Settled** reads as **done together**; the **30-day boundary** reads as **by design**, aligned with a bounded trip, not as punishment or “gotcha” deletion.
- **When something goes wrong (offline, 429, dead session):** **Grounded, not abandoned**—short, plain Spanish explanations and **one obvious next step** (retry, wait, re-enter password) to avoid **shame** or **“I broke it”** panic.
- **Returning visits:** **Familiar and low-friction**—silent refresh when possible so the product feels **remembered**, not like starting a new relationship each time.

### Micro-Emotions

- **Confidence over confusion** on balances, pending states, and sync—**highest leverage** for this product category.
- **Trust over skepticism** on identity and cookies—supported by **consistent outcomes**, **uniform auth errors**, and **no dark patterns**.
- **Accomplishment over frustration** on settlement—**Share** and **Settled** should feel like **crossing a finish line**, not filing taxes.
- **Calm over anxiety** on money-adjacent screens—typography, spacing, and progressive disclosure keep **arousal low** while staying precise.
- **Belonging over isolation** in small groups—roster, approvals, and shared ledger reinforce **“we’re in this together”** without social-network noise.
- **Delight is optional and small-scale** (e.g. successful clipboard confirmation); **satisfaction and fairness** matter more than novelty.

### Design Implications

- **Calm control** → default to **quiet surfaces**, **predictable placement** of primary actions, **restraint** in color/motion; use **emphasis only** for money totals and blocking errors.
- **Trust in numbers** → always pair totals with **freshness cues** where useful (e.g. last sync), **non-contradictory** states between list and balance views, and **explicit** outcomes after edits.
- **Honest identity** → **up-front** plain language on **password / `userId` loss**; **no blamey** tone; returning-user vs new-user paths **visually distinct** to prevent **identity fork anxiety**.
- **Pending without push** → **badge or section prominence** on group home for creators; invited state uses **clear labels** (“pendiente”, “esperando aprobación”) and **what happens next**.
- **Failure without shame** → map API `**code`** to **short Spanish strings**; avoid raw jargon; **429** explains **wait / try again** without implying wrongdoing.
- **Closure** → **Settled** is a **positive milestone** (copy + visual treatment); **expiry** is explained **early** (group creation or settings) and **again** gently as the window shortens—never only as a surprise modal at deletion.

### Emotional Design Principles

1. **Trust is the product** — if the UI ever “feels faster” than the data, you have lost the room.
2. **Calm is a feature** — especially around balances, auth, and errors; avoid casino-like energy.
3. **Fairness is felt, not argued** — everyone can contribute; anyone can drive settlement; states are **symmetric** across roles where the PRD allows.
4. **Honesty beats cleverness** — especially on retention, identity limits, and failure; users forgive limits they **understand**.
5. **Small delight, big reliability** — optional polish on success (clipboard, approve); **never** trade reliability or clarity for whimsy.

## UX Pattern Analysis & Inspiration

### Inspiring Products Analysis

**1. WhatsApp / Telegram (coordination layer, not the ledger)**  
Users already **live** here: **threads, forwards, paste blocks, @mentions**, and **low ceremony** entry. UX lessons: **paste-first mental models**, **scannable vertical lists**, **obvious primary actions** at the bottom of the thumb zone, and **minimal chrome** so content (numbers, names) stays central. The product should feel like something you **drop into chat**, not a separate social universe.

**2. Splitwise / Tricount (adjacent ledger category)**  
They **validated** the mental model: **expense list → detail → who paid / split → balances → settlement**. They also show what to **avoid for this v1**: **email-centric accounts**, **long-lived archive anxiety**, **notification-heavy** nudges, and **consumer growth** patterns (ads/tracking) that conflict with pagamepobre’s posture.

**3. Strong mobile utilities (e.g. Google Keep, system Clock/Calculator)**  
Useful pattern: **fast open → one job → leave**. **Clear typography**, **large tap targets**, **predictable toolbars**, and **no onboarding theater**. Fits the **solo-builder** need for **shippable** UI without a dedicated design org—**utility clarity** over marketing splash.

**4. Calm financial-adjacent surfaces (e.g. bank “activity” lists)**  
Borrow **numeric hierarchy**: **amounts that read at a glance**, **stable column alignment**, **subdued chrome**, **serious but not intimidating** tone. Avoid **trading-app density** and **gamified** visuals—they fight **calm trust** defined in Step 4.

### Transferable UX Patterns

**Navigation**  

- **Home = group list** with **last activity** or **time-to-expiry** cue; **group detail** as hub for **Expenses | Balances | Members | (creator) Pending**.  
- **Deep link from invite** lands on **join** flow with **back** to a minimal shell if not authenticated.  
- **Single-column stack**; modals/sheets only when they reduce **steps** (e.g. add expense, approve member).

**Interaction**  

- **Primary “Add expense”** always reachable from group hub (FAB or sticky bar).  
- **Pull-to-refresh** on lists; **explicit “Share”** on balance view with **clipboard confirmation** (haptic optional on supported devices).  
- **Pending joins** visible to **all approved members**: **badge + section** on group home, not buried in settings.  
- **Offline / 429:** **queued row** pattern (subtle state on list items) + **single retry** affordance; align with **idempotent** writes from architecture.

**Visual**  

- **Quiet neutrals** + **one accent** for primary actions and **semantic** colors only for success/warn/error.  
- **Monospace or tabular figures** for currency columns if available in chosen stack.  
- **Restrained motion**—short fades, no playful physics on money screens.

### Anti-Patterns to Avoid

- **Surprise account creation** when the user meant to **re-auth** (breaks trust and identity model).  
- **Conflicting totals** between expense list and balance view without **sync/freshness** explanation.  
- **Hidden pending members** or **unclear “you are not in yet”** states.  
- **Settlement buried** behind multiple menus—**Share** and **Settled** must stay **discoverable**.  
- **Dark patterns** around retention, **fake urgency**, or **nagging notifications** (push is out of scope anyway).  
- **Tracker-laden** or **ad-stuffed** shells—explicit product constraint.  
- **Desktop-first** density, **tiny hit targets**, or **low-contrast** “fintech cool” that fails **~130% font** scaling.

### Design Inspiration Strategy

**Adopt**  

- **Chat-shaped export** (structured plain text, line breaks that read well in WhatsApp).  
- **Utility-app clarity** for lists, forms, and errors.  
- **Splitwise-class information architecture** for **expense → balance** without copying their **account friction**.

**Adapt**  

- **Onboarding**: replace email flows with **password + honest loss-of-access** copy (unique to this product).  
- **Notifications**: replace push with **in-app prominence** for pending approvals.  
- **Lifecycle**: surface **30-day** context as a **feature story**, not fine print—competitors rarely do this; it becomes **differentiation**.

**Avoid**  

- **Growth-hack engagement** patterns, **behavioral analytics UI**, and **permanent-archive** assumptions that contradict bounded groups and privacy stance.

**Open item (optional refinement):** If you name **2–3 concrete apps** your friends use daily, this section can be rewritten with **first-party** inspiration notes (screenshots references, specific micro-interactions).

## Design System Foundation

### 1.1 Design System Choice

**Confirmed for v1:** **Tailwind CSS** plus **Radix UI** primitives, composed into **in-repo** React components (thin wrappers under e.g. `web/src/components/ui/`), following the **themeable utility + accessible primitives** approach described in the UX workflow.

**Alternative (deferred):** **CSS Modules** (or vanilla CSS with tokens) for visuals, adding only targeted primitives for dialogs—revisit only if bundle or dependency audits justify it.

**Explicit non-choice for v1:** default **full Material Design** chrome without heavy customization—risks **generic** fintech aesthetics misaligned with **calm, friend-bounded** positioning.

### Rationale for Selection

- **Platform fit:** Mobile-first PWA with **lists, forms, sheets, and sticky actions** maps cleanly to **Tailwind** constraints; **Radix** supplies **focus management, ARIA, and escape behavior** for overlays used in auth, approvals, and expense editing.
- **Accessibility:** Supports the PRD’s **WCAG 2.1 AA** stretch for core flows by reducing **hand-rolled modal** failure modes.
- **Maintenance:** Fits **solo builder + AI** delivery—patterns are **widely documented**; primitives are added **incrementally** per feature, matching the architecture note to **justify new dependencies** at story level.
- **Emotional alignment:** **Design tokens** (quiet neutrals, one accent, semantic states) implement **calm trust** from Step 4 without a proprietary design-team stack.

### Implementation Approach

- Integrate **Tailwind** with **Vite**; centralize **tokens** in `tailwind.config` (color ramp, spacing, radii, type scale, **max width** for the phone column on wide screens).
- Wrap **Radix** primitives in **owned components** (Dialog, Select, Tabs if needed, VisuallyHidden where helpful)—**no** scattered raw primitive imports across features.
- **Icons:** pick **one** small set or SVG approach in the first UI story and **stick to it**.
- **Copy:** Spanish from `**locales/`**; components accept **labels as props** or use i18n helpers—no hardcoded English in shared UI shells.

### Customization Strategy

- **Typography:** comfortable **body** size for Spanish, **clear hierarchy** for amounts vs metadata; enable **tabular figures** for currency columns when supported.
- **Touch & density:** meet **comfortable** target sizes; re-check layouts at **~130%** system font scaling.
- **Motion:** short, functional transitions only; **no** decorative motion on balance totals.
- **Theming:** **light** mode first; **dark** mode only if added deliberately with the same token system.

### Stakeholder confirmation

**God (stakeholder)** confirmed **Tailwind + Radix with in-repo composed components** as the v1 design system direction (2026-04-17).

## 2. Core User Experience

### 2.1 Defining Experience

**The sentence users might repeat:** *“We kept the trip money straight in one place, then **pasted the totals into the group chat**.”*

**The one interaction that must be perfect:** **authoritative “who owes whom” that becomes the same structured text outside the app**—tap **Share**, paste in WhatsApp/Telegram, and **nobody argues about the numbers** because the screen and the message **match**. Everything else (password, groups, invites, expenses) exists to **feed that moment with trusted data**.

Secondary defining beat: **everyone can log expenses** so the ledger feels **shared**, not “the treasurer’s spreadsheet.”

### 2.2 User Mental Model

- **Today:** friends use **chat + voice notes + screenshots**; mental model is **“the thread remembers”** even when it does not. Expectation is **low ceremony** and **socially safe** (“I’m not signing up for a bank”).
- **With pagamepobre:** mental model shifts to **“the app is the receipt + calculator; chat is where we agree to pay.”** Users bring expectations from **Splitwise-like** apps for **expense rows** and **splits**, but want **less account friction** and **faster handoff to chat**.
- **Confusion risks:** thinking **Settled** moves money in-app; thinking **pending** means broken access; thinking **clipboard** is optional decoration rather than **the** output; **forking identity** after a bad reload; **not noticing** someone is waiting on approval.

### 2.3 Success Criteria

- **“It just works”** when **three people** compare **balance view**, **pasted text**, and **rough mental math**—no reconciliation heroics.
- **Users feel smart** when they **Share once** and the message is **complete** (who pays whom, amounts, group name/context as agreed in implementation).
- **Right feedback:** visible **“copiado al portapapeles”** (or chosen Spanish string) + **non-destructive** retry paths for offline/**429**.
- **Speed:** balance view feels **immediate** for small groups within NFR spirit; **Share** is **one obvious control**, not buried.
- **Automation:** silent `**/refresh`** when valid so **returning** feels **continuous**; **queued writes** pick up without user micromanaging **idempotency** (they see **status**, not keys).

### 2.4 Novel UX Patterns

- **Mostly established:** **list → detail**, **FAB/sticky add**, **modal/sheet forms**, **roster + approve/decline**, **pull-to-refresh**.
- **Differentiated combination (education-light):** **UUID + password** continuity, **member-gated join** without push, **30-day bounded** groups, and **clipboard as first-class settlement output**—not a single novel gesture, but a **novel package**. Teach through **short copy at decision points** (first password, pending banner, expiry reminder) rather than **tutorial decks**.

### 2.5 Experience Mechanics

**A. Initiation (get to a trustworthy balance)**  

- User opens **group hub** from **group list** or **deep link** after auth bootstrap.  
- **Primary:** **Añadir gasto** (or chosen Spanish label)—always visible on the hub.  
- Secondary entry: **pull to refresh** to **reconcile** with server after offline edits.

**B. Interaction (build and verify ledger)**  

- **Add/edit expense:** sheet or dialog with **amount, payer, participants**; **save** runs optimistic UI only if it **cannot contradict** server truth—otherwise show **pending sync** row.  
- **Balances:** dedicated **Balances / Quién debe a quién** surface; numbers use **stable layout** (tabular alignment).  
- **Share:** single **Compartir** action; **generates plain-text** structured for chat.

**C. Feedback**  

- **Success:** toast or inline **clipboard confirmation**; optional light haptic on supported devices.  
- **Progress:** skeletons or spinners on **> ~200 ms** blocking work (per NFR-P3 spirit).  
- **Errors:** map `**code`** to **one short Spanish sentence** + **one action** (reintentar, iniciar sesión de nuevo, esperar).  
- **Auth:** uniform messaging for **bad password / unknown id** on returning path—**no** different emotional blame.

**D. Completion**  

- **Social completion:** message **pasted**; conversation can move to **real payments**.  
- **Product completion:** **Marcar grupo como liquidado** (final label TBD in i18n) with **confirm** if needed; UI moves group to **settled** state and **reduces prominence** of editing where rules say so.  
- **Next:** user may **leave** or **continue logging** until expiry; **expiry** is always **foreshadowed**, never a single surprise wall.

**E. Defining “done” for the core interaction**  
If **Share → paste → consensus** works **without** screenshots, arguments about arithmetic, or “which app is right,” the defining experience has landed; other screens polish around that spine.

## Visual Design Foundation

### Color System

**v1 direction: “calm utility” (light mode first)**  

- **Canvas:** soft **cool-neutral** page background (e.g. very light slate/gray), **white** or near-white **surfaces** for cards/sheets, **hairline** borders for separation—**low chroma** so **currency numbers** stay the visual anchor.  
- **Text:** **near-black** primary body, **mid-gray** secondary/metadata—avoid **pure #000** on white for slightly softer reading on OLED.  
- **Primary accent:** **muted teal / cyan-blue** for primary buttons, key links, and focus—**confident but not “crypto/trading”** neon; one accent only.  
- **Semantic:** **restrained** success (e.g. muted green) for **copied / saved**, **amber** for **pending / needs attention** (including sync queue), **red** for **blocking errors**—always paired with **text + icon**, never color alone.  
- **Money display:** default to **same text color** as body for balances; use semantic color **only** when signaling **error**, **stale**, or **invalid** state (per implementation rules).  
- **Contrast:** target **WCAG 2.1 AA** for **body text** on backgrounds (≥ **4.5:1**); verify **accent on hover/disabled** states, not just default.  
- **Dark mode:** **out of scope** for initial visual tokens unless explicitly added later—define tokens so **dark** can be a **drop-in** extension without renaming primitives.

### Typography System

**Tone:** **modern, friendly-neutral, serious about numbers**—closer to **bank activity clarity** than **social app playfulness**.  
**Reading load:** mostly **short labels**, **list rows**, and **numeric summaries**—not long-form reading. Prioritize **scannability** and **numeric alignment** over display typography.

**Font strategy (v1 default)**  

- **System UI stack** first (`system-ui`, platform sans) for **zero extra font bytes**, fast first paint, and alignment with **no third-party** client dependencies.  
- **Optional upgrade (story-gated):** **self-hosted** Latin font (e.g. **Inter** or **Source Sans 3**) with **subset** for Spanish + ASCII—only if system rendering feels too inconsistent across Android vendors.

**Scale (mobile-first, Tailwind-mappable)**  

- **Body:** **16px minimum** on primary reading surfaces (adjust for Spanish line length).  
- **Metadata / captions:** **14px** max for secondary lines in lists.  
- **Screen title:** **22–24px** semibold; **section title:** **18–20px** medium.  
- **Amounts:** **semibold** with **tabular lining figures** (`font-variant-numeric: tabular-nums`) wherever columns of money align.  
- **Line height:** **1.45–1.5** body, **1.2–1.3** titles; **avoid** tight leading on **wrapped Spanish** strings.

### Spacing & Layout Foundation

**Density:** **comfortable utility**—airy enough for **thumb reach** and **error-free taps**, not spreadsheet-tight.  
**Base unit:** **4px** grid; common steps **8 / 12 / 16 / 24 / 32**.  
**Screen gutters:** **16px** minimum horizontal padding; **20px** where visual breathing room helps (e.g. auth, empty states).  
**Phone column on wide viewports:** cap content **~28rem (448px)** centered with **neutral** page margin (per PRD non-desktop target).  
**Touch targets:** **minimum 44×44px** for primary controls; list rows **48–56px** height where possible.  
**Layout model:** **single-column** stacks; use **bottom sheets / dialogs** for focused tasks (add expense, approve) instead of deep multi-page hierarchies early in v1.

### Accessibility Considerations

- **Focus:** always-visible **focus rings** on keyboard/tabbing and Radix-managed traps in dialogs.  
- **Scaling:** validate **core flows** at **~130% system font** (NFR-A1)—no clipped amounts, no overlapping FAB.  
- **Motion:** respect `**prefers-reduced-motion`**; keep default motion **subtle** anyway.  
- **Errors:** **icon + text + code mapping** (not color-only).  
- **Safe areas:** respect **notch / home indicator** on iOS with **padding-bottom** on sticky bars.  
- **Localization:** Spanish strings may run **longer** than English placeholders—design **flex layouts**, avoid **fixed-width** buttons for copy.

**Optional artifact:** a small **HTML color token preview** page can be added in a UI story if you want side-by-side theme comparison; the **source of truth** for implementation remains `**tailwind.config`** tokens synced with this section.

## Design Direction Decision

### Design Directions Explored

Six static directions are documented in `**_bmad-output/planning-artifacts/ux-design-directions.html**`. Each uses the same skeleton—**group header** with **pending** pill, **two expense rows**, **balance summary**, and **Compartir resumen** + **Añadir**—with different **color temperature**, **accent hue**, **radius**, **shadow**, and **density**:


| ID    | Label               | Intent                                                |
| ----- | ------------------- | ----------------------------------------------------- |
| **1** | Calm slate + teal   | Default “calm utility” aligned with Visual Foundation |
| **2** | Warm paper + forest | Warmer canvas, ledger-on-paper feel                   |
| **3** | High-contrast mono  | Maximum edge clarity; sharp geometry                  |
| **4** | Soft violet         | More branded “product” energy                         |
| **5** | Compact             | More information per viewport                         |
| **6** | Soft round + depth  | Friendlier radii/shadow                               |


### Chosen Direction

**Stakeholder selection (God, 2026-04-17):** **Direction 1 — Calm slate + teal** — cool-neutral surfaces, **muted teal** primary, **comfortable** padding, **moderate** radii.

### Design Rationale

- **Trust-first:** low-chroma backgrounds keep **currency** as the focal point; semantic **amber** for **pending** reads as “needs attention,” not alarm.  
- **Differentiation without gimmicks:** avoids **generic Material** default and **high-chroma** “fintech hype” while still feeling like a **2020s** product.  
- **Implementation fit:** maps cleanly to **Tailwind** semantic tokens (`primary`, `muted`, `destructive`, `warning`, `card`, `border`) and **Radix**-styled components.

### Implementation Approach

- Encode **Direction 1** as the default theme in `**tailwind.config`** (`theme.extend.colors`, `borderRadius`, optional `boxShadow`).  
- Keep **Direction 2–6** as **optional alternates** in the HTML explorer only unless a future story revisits theme.  
- Keep **clipboard / plain-text** settlement structure **independent** of visual theme.

## User Journey Flows

PRD narratives define **who** and **why**; these flows define **how** screens, branches, and recovery behave on mobile, in Spanish, under **Direction 1** visual language. **Stakeholder refinement:** when `GET /groups` returns **no groups**, **home** becomes a **focused empty state** with two large actions—**Crear grupo** and **Unirse a grupo** (QR-first join, same URL as invite). When the user **already has groups**, **Unirse** remains available from the **normal group list** (e.g. secondary control in header or list footer) so they can join **another** group without a dead end.

### Journey A — Creator: first visit → group live → settlement handoff

**Goal:** Host gets a **real group** with an **invite**, sees **pending joins**, approves, logs expenses, drives **Share → chat**, then **Settled**.

```mermaid
flowchart TD
  A[Open PWA URL] --> B{userId stored?}
  B -->|No| C[Screen: set password]
  C --> D[POST register with password only]
  D --> E[Store userId access in memory refresh cookie]
  E --> F[GET groups]
  F --> G{Any groups?}
  G -->|No| H[Empty home: Crear grupo / Unirse a grupo]
  G -->|Yes| I[Group list]
  H --> J[Tap Crear grupo]
  J --> K[Create group name]
  K --> L[Group hub with invite action]
  I --> L
  L --> M[Copy invite link to OS clipboard]
  M --> N[Share link or show QR for in-person join]
  N --> O[Return to app later]
  O --> P{Pending requests?}
  P -->|Yes| Q[Prominent pending section or badge]
  Q --> R[Review request]
  R --> S{Approve?}
  S -->|Yes| T[Member active in roster]
  S -->|No| U[Decline per product rules]
  T --> V[Add expenses flow]
  V --> W[Balances view]
  W --> X[Tap Compartir resumen]
  X --> Y[Structured text on clipboard plus confirmation]
  Y --> Z[Mark group Settled when agreed]
```



**Friction guards:** if **register** fails, show **one** Spanish error + retry; never silently drop password. If **invite copy** fails, offer **second tap** and show **full URL** fallback in a sheet.

### Journey B — Invited member: deep link, QR scan, or pasted link → pending → contribute

**Goal:** Invitee reaches **join** through **chat link**, **QR** (same URL encoded), or **paste**; then **display name** → **pending** → **approved** → same **Share** path as other members.

```mermaid
flowchart TD
  A[Entry: tap deep link OR scan QR OR paste URL] --> B[Normalize to same invite URL]
  B --> C{Already authenticated?}
  C -->|No| D[Auth gate password per policy]
  C -->|Yes| E[Join flow]
  D --> E
  E --> F[Enter display name]
  F --> G[Tap Solicitar unirse]
  G --> H[State pendiente de aprobación]
  H --> I[Check back in app no push]
  I --> J{Creator approved?}
  J -->|Yes| K[Group hub as member]
  J -->|No| L[Still pending or declined message]
  K --> M[Add expenses]
  M --> N[Balances and Share same as host]
```



**QR-specific UX:** primary label e.g. **Unirse con código QR**; **camera permission** only after short rationale; if denied or unsupported, surface **Pegar enlace** immediately. After successful decode, **reuse the same router path** as opening the invite URL.

### Journey C — Returning session: reload → silent refresh or password again

**Goal:** After memory cleared, user **does not fork** identity when `userId` exists.

```mermaid
flowchart TD
  A[App shell loads] --> B[POST refresh with credentials include]
  B --> C{200 new access token?}
  C -->|Yes| D[Continue to last route or home]
  C -->|401| E{userId in localStorage?}
  E -->|Yes| F[Screen enter password returning user]
  F --> G[POST register with userId and password]
  G --> H{Success?}
  H -->|Yes| D
  H -->|No| I[Uniform error check password try again]
  E -->|No| J[First visit password flow]
```



**Critical:** UI copy distinguishes **volver a entrar** vs **crear cuenta nueva**; **never** auto-create a new UUID when `userId` present.

### Journey D — Operator / friend under stress: rate limit or offline

**Goal:** align with **FR23** / success criteria—**intent preserved**, no silent data loss.

```mermaid
flowchart TD
  A[User submits write e.g. expense] --> B{Network OK?}
  B -->|No| C[Queue locally show queued state]
  B -->|Yes| D[POST with Idempotency-Key]
  D --> E{429 or 5xx?}
  E -->|Yes| C
  E -->|2xx| F[Refresh list and balances from server]
  C --> G[When online retry with same key]
  G --> F
```



### Journey E — Home: empty vs non-empty and join entry points

**Goal:** **Friendly first screen** when the user belongs to **no** groups; **no lock-out** when they already have groups but want **another**.

```mermaid
flowchart TD
  A[Home loads after auth bootstrap] --> B[GET groups]
  B --> C{Response empty array?}
  C -->|Yes| D[Empty home full width two large buttons]
  D --> E[Crear grupo]
  D --> F[Unirse a grupo]
  F --> G{User picks QR or paste?}
  G -->|QR| H[Request camera scan QR]
  H --> I[Decode URL same as invite deep link]
  I --> J[Navigate to join flow Journey B]
  G -->|Paste| K[Input field paste URL]
  K --> J
  E --> L[Create group flow]
  C -->|No| M[Standard group list]
  M --> N[Secondary Unirse affordance always visible]
  N --> G
```



**Implementation notes (UX-level):** QR requires **HTTPS** and typically a **user gesture**; plan **feature detection** and **graceful fallback** to paste. **QR payload** is **exactly** the shareable invite URL—no parallel join protocol.

### Journey Patterns

- **Hub-and-spoke:** **Group list** → **Group hub** (expenses, balances, members, pending) → **modal/sheet** for focused edits.  
- **Deep link entry:** invite lands in **join** subflow with **escape** back to auth or home.  
- **Single URL contract:** **chat link**, **QR**, and **paste** converge on **one** join navigation handler.  
- **Empty-home clarity:** when `GET /groups` is empty, **no** ambiguous blank list—only **Crear** vs **Unirse**.  
- **Honest states:** **pending**, **queued**, **camera denied** always **pair copy + one next action**.  
- **Uniform auth failure:** returning **register** path—**one** outcome class for bad credentials.

### Flow Optimization Principles

1. **Minimize steps to first group** — password → home → **Crear grupo** (or **Unirse**) should fit **one short session** on 4G.
2. **Progressive disclosure** — advanced split options only if needed; default **equal split** if product allows.
3. **Never surprise-delete context** — **30-day** and **Settled** consequences appear **before** and **during** use, not only at deletion.
4. **One recovery action per error screen** when possible—**retry**, **re-auth**, **paste link**, or **wait**.
5. **Clipboard is success** — optimize copy for **zero edit** paste into WhatsApp/Telegram.
6. **In-person parity with chat** — QR join gives **table-side** onboarding equal to **link in message**.

## Component Strategy

### Design System Components

**From Tailwind + Radix (in-repo wrappers):**

- **Layout & typography:** stack, grid, spacing, type scale, focus rings, responsive **max-width** phone column.  
- **Primitives:** **Button**, **Input**, **Textarea**, **Label**, **Checkbox / Radio** (splits), **Separator**, **ScrollArea** (long expense lists).  
- **Overlays:** **Dialog** (confirm settle, destructive), **Sheet / Drawer** (add/edit expense on mobile), **Popover** (overflow menus), **Toast** (clipboard success, generic errors).  
- **Feedback:** **Progress** / **Skeleton** for loading; **Badge** for pending counts.  
- **Forms:** Radix **Select** or native **select** where simpler; pair with **field-level validation** messaging at the HTTP boundary.

**Gap:** Radix does **not** ship a **QR scanner**, **pull-to-refresh**, or **PWA install** flow—these are **custom** or thin wrappers around **browser / platform APIs**.

### Custom Components

#### `EmptyHome`

**Purpose:** When `GET /groups` returns **[]**, replace the list with a **calm full-screen** choice: **Crear grupo** / **Unirse a grupo**.  
**States:** default; **loading** skeleton while fetching groups; **error** with retry.  
**Accessibility:** landmark **main**, headings hierarchy, both actions **≥44px** targets.

#### `GroupList` + `GroupListItem`

**Purpose:** Standard home when user has ≥1 group; includes **secondary “Unirse…”** affordance (toolbar or footer link) so **join another group** is never blocked.

#### `InviteShareActions`

**Purpose:** Copy link, optional **show QR** (encode **same URL** for display—may be `InviteQrSheet` using a QR library), optional Web Share API where available.

#### `QrJoinScanner`

**Purpose:** **User gesture**-started camera stream, live decode, on success **navigate** to the **same join route** as deep link.  
**States:** permission prompt, **denied** → show **Pegar enlace**; **unsupported** → paste only; **scanning**; **success**; **invalid QR** (not our URL).  
**Accessibility:** explain why camera is needed; provide **non-camera** path always.

#### `PasteInviteField`

**Purpose:** Fallback for QR; validates URL shape before navigation.

#### `PendingJoinBanner`

**Purpose:** Any approved member sees **pending** count on **group hub** without push; tappable to list.

#### `ExpenseFormSheet`

**Purpose:** Amount, payer, participants, note; supports **offline queued** submit state.

#### `BalancePanel` + `ShareSummaryButton`

**Purpose:** Tabular amounts + **Compartir** triggers structured clipboard + toast.

#### `QueuedExpenseRow` / `SyncStatusBar`

**Purpose:** Surface **local queue** and **retry** aligned with idempotency keys.

### Component Implementation Strategy

- **Compose up:** keep **feature folders** (`features/groups`, `features/join`, `features/expenses`) importing **only** `components/ui/*` primitives.  
- **Tokens first:** all visuals reference **Tailwind theme** (Direction 1); **no** hard-coded hex in feature code.  
- **Join URL handler:** one function `**openInviteUrl(url)`** used by **deep link**, **QR success**, and **paste submit**.  
- **Camera isolation:** lazy-load QR module to **reduce initial bundle**; dynamic `import()` when justified in story.

### Implementation Roadmap

**Phase 1 — Shell & trust**

- `AppShell`, auth screens, `**EmptyHome`**, `**GroupList**`, `**PasteInviteField**`, basic `**QrJoinScanner**` (happy path + paste fallback).  
- `PendingJoinBanner`, approve/decline list.

**Phase 2 — Ledger**

- `ExpenseFormSheet`, expense list row, `BalancePanel`, `ShareSummaryButton`, `QueuedExpenseRow`.

**Phase 3 — Lifecycle & polish**

- Settle confirm, **30-day** / expiry messaging surfaces, `InviteShareActions` + optional **QR display** for host, haptics where supported.

**Cross-cutting:** map API `**code` → Spanish string** table once in `lib/errors.ts` (or equivalent); reuse in toasts and inline alerts.

## UX Consistency Patterns

Cross-screen rules so **Direction 1**, **Spanish copy**, and **mobile-first** behavior stay predictable. Patterns assume **Tailwind + Radix** wrappers from the Component Strategy.

### Button Hierarchy

- **One primary per view** (or per sticky footer region): the action that advances the **defining experience**—on **group hub** → **Añadir gasto**; on **balances** → **Compartir resumen**; on **empty home** → split between **Crear grupo** and **Unirse…** (both **primary-styled** but **stacked**; **Crear** first if product bias is “host flow”).  
- **Secondary:** outline or ghost—**Cancelar**, **Cerrar**, **Atrás** in sheets.  
- **Tertiary:** text button for **low-risk** actions (**Pegar enlace**, **Copiar de nuevo**).  
- **Destructive:** only in **dialogs** with **explicit title + consequence** (e.g. remove expense if allowed).  
- **Touch:** min **44×44px**; **full-width** primary on narrow screens when a single decisive action is expected.

### Feedback Patterns

- **Success:** **toast** (short duration) for **clipboard**, **saved**, **approved**—no toast for **every** trivial navigation.  
- **Error:** **non-blocking** → toast or **inline** under field; **blocking** (cannot continue) → **dialog** or full inline alert with **one** recovery CTA.  
- **Warning:** **amber** treatment for **pending**, **queued**, **rate limited**—always **text + icon**, never color alone.  
- **Info / empty:** **illustration optional**; prefer **one sentence + primary CTA** (empty expenses list → “Aún no hay gastos” + **Añadir**).  
- **Loading:** **skeleton** for lists; **spinner** inside **primary button** only for **short** submits; **pull-to-refresh** on lists where platform feels natural.

### Form Patterns

- **Labels always visible** (no placeholder-only labels).  
- **Validation on submit** for long forms; **on blur** only where early feedback helps (e.g. amount format).  
- **Errors:** Spanish string under field + `aria-invalid`; focus **first** error on submit failure.  
- **Amounts:** numeric keyboard hints, **locale-aware** formatting display, **tabular** alignment in lists.  
- **Splits:** default **equal** if product allows; advanced split behind **“Detalles”** disclosure.  
- **Sheets:** **sticky** primary row at bottom of **ExpenseFormSheet**; dismiss via **swipe down** where Radix supports + **Cancelar** always visible.

### Navigation Patterns

- **Back** returns within **feature stack** (sheet closes to underlying hub); **system back** on Android should not exit app from mid-flow without confirmation if there is **dirty state**.  
- **Deep links** resolve through `**openInviteUrl`** then join stack; **clear escape** to home if link invalid.  
- **Tabs** (if used) limited to **2–3** on group hub; prefer **single scroll** sections + **anchors** if tabs add weight.  
- **Header:** **group name** + **contextual** actions (invite, pending badge)—avoid **hamburger** unless multiple rare destinations exist.

### Additional Patterns

- **Modals vs sheets:** **Sheets** for **create/edit** on mobile; **Dialogs** for **short confirmations** and **destructive** actions.  
- **Empty states:** `**EmptyHome`** for **no groups**; within a group, **contextual** empty modules (no expenses yet).  
- **Join:** **QR** and **paste** are **peers** under **Unirse**—never require camera.  
- **Offline / queue:** **row-level** subtle badge + **global** slim **sync bar** optional; **retry** never spawns duplicate without **idempotency** key (user-visible as “reintentando” not technical).  
- **Copy / share:** after **Compartir**, always **confirm** clipboard; offer **“Copiar de nuevo”** on failure.  
- **Language:** **Spanish only** in v1; no mixed **English** in system strings.  
- **Motion:** respect `**prefers-reduced-motion`**; default transitions **≤200ms**.

## Responsive Design & Accessibility

### Responsive Strategy

- **Mobile-first (primary):** All layouts are designed for **320–430px** width first; **thumb reach** drives **primary actions** toward the **bottom** (sticky bars, FAB, sheet CTAs).  
- **Wide viewports (non-target):** If the PWA is opened on tablet/desktop, **do not** design a separate desktop product—use a **centered max-width column (~28rem)** with **neutral** page margins so the experience remains **phone-shaped** (per PRD).  
- **Desktop / Edge:** **not** a PRD support target—no dedicated QA matrix beyond “column does not break.”  
- **Tablet:** treat like **large phone**—same patterns, slightly more whitespace; **no** multi-pane ledger layout in v1 unless a story explicitly adds it.  
- **Safe areas:** respect **notch** and **home indicator** (`env(safe-area-inset-*)`) on **sticky** footers and full-bleed sheets.  
- **Dynamic viewport:** avoid **100vh** bugs on mobile browsers for full-height sheets—prefer `**dvh`** where supported with fallback.

### Breakpoint Strategy

- **Tailwind defaults** are acceptable: **sm ~640px** only for **optional** tweaks (e.g. slightly wider gutters), not for **layout re-architecture**.  
- **Single-column** is the **default at all breakpoints** for v1.  
- **No desktop-specific** navigation patterns (sidebar, mega-menu).

### Accessibility Strategy

- **Target:** **WCAG 2.1 Level AA** for **core flows** (auth, empty home, create/join, expenses, balances, share, settle, pending approval)—per PRD stretch; document **known gaps** in a short **pre-launch a11y note** if any remain.  
- **Contrast:** **≥ 4.5:1** normal text on backgrounds; **≥ 3:1** large text / UI components where applicable; verify **primary** and **disabled** button states.  
- **Focus:** visible **focus rings** on all interactive elements; **Radix** focus management in dialogs/sheets; **no** `outline: none` without replacement.  
- **Screen readers:** **semantic landmarks** (`header`, `main`, `nav` where used), **live region** for **clipboard success** (polite), meaningful `**aria-label`** on icon-only buttons (share, scan QR, back).  
- **Touch:** **minimum 44×44px** hit targets; adequate **spacing** between destructive and primary actions.  
- **Motion:** honor `**prefers-reduced-motion`** for non-essential transitions.  
- **Forms:** associated **labels**, `**aria-invalid`** + `**aria-describedby**` for errors; **announce** async errors where inline text might be missed.  
- **Color:** never rely on **color alone** for **pending / error / success**—pair with **text and/or icon**.

### Testing Strategy

**Responsive**

- **Physical devices:** at least **one Android** + **one iPhone** on **Chrome/Safari** (matrix from PRD).  
- **Widths:** 320, 375, 390, 414, **428**; verify **empty home**, **long Spanish strings**, and **tabular amounts**.  
- **Network:** spot-check on **throttled 4G** for **NFR-P1** spirit (first interactive).

**Accessibility**

- **Automated:** **axe** or **Lighthouse** in CI on **key routes** (auth, home, group hub, expense sheet, balances).  
- **Manual:** **VoiceOver** (iOS) + **TalkBack** (Android) smoke on **core flows**; **keyboard** where applicable (external keyboard on tablet / desktop-in-column).  
- **Contrast:** token audit on **Direction 1** colors (especially **amber** pending on **white**).

**User validation (lightweight)**

- **1–2 friend sessions** focused on **Spanish clarity** and **Share** paste quality (per PRD)—not a formal lab.

### Implementation Guidelines

**Responsive (developer)**

- Prefer `**rem`** / **Tailwind spacing scale**; avoid magic **px** except **1px** hairlines.  
- **Images / icons:** **SVG** where possible; **no** layout shift on **async** data (reserve space).  
- **QR / camera:** gate behind **feature detection**; **lazy** load scanner bundle.

**Accessibility (developer)**

- **Heading order** without skips; **one** `h1` per screen where feasible.  
- **Route announcements** on major navigation if SPA **title** updates are insufficient—use **live region** pattern sparingly.  
- **Modal/sheet:** **trap focus**, **restore focus** on close, **Escape** closes non-destructive sheets.  
- **Password fields:** **allow paste**; **do not** block password managers.  
- **Locale:** Spanish **decimal comma** in display; keep **API** numeric formats per architecture (JSON numbers / ISO dates).

**Documentation**

- Maintain a **short checklist** in the repo (or story template): contrast, focus, labels, SR smoke, **130%** font test—run before **friend-ready** invite.

