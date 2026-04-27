---
stepsCompleted:
  - step-01-init
  - step-02-discovery
  - step-02b-vision
  - step-02c-executive-summary
  - step-03-success
  - step-04-journeys
  - step-05-domain
  - step-06-innovation
  - step-07-project-type
  - step-08-scoping
  - step-09-functional
  - step-10-nonfunctional
  - step-11-polish
  - step-12-complete
classification:
  projectType: web_app
  domain: general
  complexity: medium
  projectContext: greenfield
inputDocuments:
  - docs/friendly-ready.txt
  - docs/user-identification.md
  - _bmad-output/brainstorming/brainstorming-session-2026-04-15-122025.md
workflowType: prd
briefCount: 0
researchCount: 0
brainstormingCount: 1
projectDocsCount: 2
---

# Product Requirements Document - pagamepobre

**Author:** God
**Date:** 2026-04-16

## Executive Summary

**pagamepobre** is a **friend-first progressive web app** with a **Java** backend for **small groups** who already trust each other: **create a group, share an invite link, approve joins, log expenses together, see who owes whom, copy a structured balance summary to chat apps, then mark the group settled.** Groups are **short-lived by design (30-day maximum lifetime)** and then **removed from storage and UI**, aligning product scope with real trips and ad-hoc splits rather than permanent social infrastructure. The client is **Spanish-only**, **usable offline with later sync**, and ships **without third-party analytics/tracking** on the PWA. The owner targets a **single friend-ready v1** (not a staged public MVP roadmap) before inviting real users.

**Primary users:** people in **existing friend networks** who want a **Splitwise/Tricount-class ledger** without **native app install pressure**, **email-based signup**, or **ad/tracker-heavy** consumer apps. **Secondary stakeholder:** the builder, who wants **production-grade Java**, **observability**, **rate limiting**, and **demonstrable correctness** (especially settlement math) for learning and portfolio narrative.

**Problem solved:** informal groups still coordinate money in **messy chat threads and screenshots**; this product gives a **shared source of truth** for **who paid for whom** and **net balances**, with **explicit join gating** and a **deliberate data-retention boundary**.

### What Makes This Special

- **Peer trust model:** **Invite link + member approval** (any existing approved member) before someone is a full member — oriented to **real-world friends**, not open rooms.
- **Identity without “create an account with email”:** **Server-issued user id**, **password-based auth**, **short-lived access token in memory**, **HttpOnly refresh cookie**, **`userId` in localStorage** for continuity; **no email recovery** — users are told **loss of password / id means loss of access** to that logical user (see `docs/user-identification.md`).
- **Privacy and posture:** **No third-party visibility stack** on the PWA; **aggregate-oriented** server observability acceptable per brainstorm.
- **Engineering bar:** **Relational SQL**, **Docker-oriented** deployment, **free/low-cost hosting** where possible, with explicit attention to **abuse, rate limits, and secrets handling** despite small expected scale.

**Versus typical alternatives:** fewer **install and account frictions** than mainstream apps; **narrower scope** (friends, **30-day groups**, **in-app pending-join visibility** without push in v1); **builder-controlled** stack for **Java learning** and **shipping with real users**.

## Project Classification

| Field | Value |
|--------|--------|
| **Project type** | **Web app** (PWA client + HTTP API backend) |
| **Domain** | **General software** — **non-custodial** peer expense / IOU tracking (no in-app movement of funds, no KYC/AML product scope as defined in inputs) |
| **Complexity** | **Medium** — ledger **correctness**, **session/cookie security**, **offline/sync**, and **abuse** matter; regulatory surface is **lower** than banking/custodial fintech |
| **Project context** | **Greenfield** — new product; existing artifacts are **specs and brainstorm**, not a legacy production system to extend |

## Traceability & source inputs

| Artifact | Role in this PRD |
|----------|------------------|
| `docs/friendly-ready.txt` | Canonical **v1 user flow** (12 steps) and **30-day** group lifetime |
| `docs/user-identification.md` | Canonical **session and identity** model; security posture for tokens and cookies |
| `_bmad-output/brainstorming/brainstorming-session-2026-04-15-122025.md` | **Discovery** input: questions, risks, and options that shaped scope — items not expressed as FR/NFR appear under **Brainstorming reconciliation** |

## Success Criteria

### User Success

- A **new visitor** can reach a **working PWA** from a URL, complete **first-time identity setup** (password path per `docs/user-identification.md`), and **create a group** without email signup.
- A **second participant** can **join via invite link**, pick a **display name**, and see **pending state** until **any approved member approves them**; after approval, they can **add expenses** on par with other members.
- **Any member** can drive **settlement**: open **who owes whom**, use **Share** to get a **structured summary on the clipboard**, and after real-world settlement **mark the group Settled**.
- **Spanish UI** is usable for the full flow above; **no third-party trackers** on the PWA.
- **Offline:** users can still **capture intent** (per brainstorm: local capture when rate-limited or offline) with **clear sync / error messaging** when the server is unavailable — exact UX to be specified in functional requirements.
- **Trust moment:** group **balance math matches manual checks** for representative scenarios (small N, typical split patterns) — wrong totals are treated as **product failure**.

### Business Success

- **Shipped:** backend and PWA **deployed to production** on **free or low-cost** hosting where practical.
- **Real use:** **at least one genuine group** (e.g. trip or shared costs) run by **you and friends** without abandoning the app for chat-only bookkeeping.
- **Narrative:** you can credibly describe **Java in production** with **real users**, **tests**, and **operational basics** (logs/metrics aggregates, rate limits) in hiring conversations.
- **Sustainability:** hosting and abuse patterns stay **within acceptable cost/risk** for a **~10 active users** scale assumption from brainstorm.

### Technical Success

- **Settlement and expense logic** covered by **automated tests** (unit depth on math; API/contract tests for critical paths per brainstorm).
- **Auth/session model** implemented consistently with **`docs/user-identification.md`** (Bearer access, HttpOnly refresh, rotation policy as specified there).
- **Rate limiting:** **all API endpoints** are rate-limited; **per-endpoint policies** differ (tighter where abuse or cost is higher, looser where appropriate), with **no unprotected routes**.
- **Secrets** not in repo / not plaintext in runtime config (secret manager or equivalent where available).
- **Observability:** aggregate signals (e.g. 2xx/5xx, rate-limit hits, coarse activity counts) **without** per-user behavioral tracking beyond what the security model requires.
- **30-day group lifetime** enforced in **API and persistence** so removed groups **do not reappear** in UI.

### Measurable Outcomes

| Outcome | Target / definition |
|--------|----------------------|
| End-to-end friend flow | **≥1** real group completes: create → invite → approve → **≥3** expenses from **≥2** members → balance view → clipboard share → **Settled** |
| Correctness | **Zero known P0** math defects in settlement for covered test matrix at ship |
| Availability (proportionate) | Service **usable** for the friend test window; no formal SLA — **no sustained accidental self-DoS** from misconfigured limits |
| Security hygiene | No **critical** known issues in auth/cookie/CORS configuration at launch review |

## Product Scope

### Friend-ready v1 (single complete release before inviting friends)

Everything currently described as in-scope: **PWA + Java API**, **relational SQL**, **group + invite + member approval**, **peer expenses**, **balances + clipboard share**, **settled state**, **30-day group expiry**, **Spanish-only**, **offline-capable usage with sync**, **in-app pending join visibility (no push in v1)**, **identity model per `docs/user-identification.md`**, **rate limits + observability aggregates + no PWA trackers**.

### Growth features (optional — not required to invite friends)

Examples only if you later choose: **push notifications**, **email-based flows**, **export beyond clipboard**, **multi-currency**, **longer retention**, **richer admin roles**.

### Vision (not planned as a separate product line)

No committed **“V2 product”**; **maintenance and small fixes** after the friend-ready v1 are assumed. Larger pivots would be a **new decision**, not an implied roadmap.

## User Journeys

### Journey 1 — Ana (group creator): “Weekend trip, happy path”

**Opening:** Ana’s friends always split petrol and dinners in chaotic WhatsApp voice notes. She wants one place that everyone trusts before the trip starts.

**Rising action:** She opens the PWA from the shared URL, sets a **password** on first visit, lands in the app with a **new logical user** (`userId` stored locally per `docs/user-identification.md`). She **creates a group** for the trip, copies the **invite link**, and drops it in the group chat.

**Climax:** Her friends join; she **sees pending joins in-app** (no push) and **approves** Bruno (any existing member could do this). During the trip, **both** add expenses as they happen. When they’re home, **any member** opens **who owes whom**, taps **Share**, and pastes the **structured summary** into WhatsApp. After they pay each other in the real world, someone marks the group **Settled**.

**Resolution:** The thread stops being the ledger; the PWA was the **source of truth** for four days, then the group is **done** — and within the **30-day window** the data disappears from the product as designed, which Ana accepts because it was a **bounded trip**, not a forever archive.

**Traceability:** User-visible capabilities for this journey are specified in **Functional requirements** and **Non-functional requirements**; API and UI details belong in architecture and implementation stories.

### Journey 2 — Bruno (invited member): “Join, contribute, settle”

**Opening:** Bruno gets Ana’s link on mobile. He does not want another native app or email signup.

**Rising action:** He opens the link, picks a **display name**, taps **Join**. He sees he is **pending** until an existing member approves him — he checks back later **in the PWA** (still no push). Once approved, he adds **his** dinner and petrol entries so he is not “the guy who never logs anything.”

**Climax:** When the group agrees it is time to close out, he opens the **balances** screen, confirms the numbers match his gut, and uses **Share** so everyone has the same text in chat before they Venmo/cash each other.

**Resolution:** He feels the tool was **fair** because **everyone could log** and **anyone** could drive settlement — not a single “treasurer” bottleneck.

**Traceability:** As Journey 1 — **Functional requirements** and **Non-functional requirements**; architecture for deep links and session handling.

### Journey 3 — Ana: “Cold start after the browser ate my session”

**Opening:** Ana’s phone browser was cleared or she switched devices. She still has **`userId` in localStorage** (or she doesn’t — worst case is a **new** logical user; that’s a product-truth moment).

**Rising action:** She reopens the PWA. The client tries **`POST /refresh`** with cookies; if it **401s**, the UI explains she must **enter her password again** and uses the **returning-user** `POST /register` path with `{ userId, password }` per `docs/user-identification.md` — **not** creating a duplicate UUID.

**Climax:** She is back in with a **new access token** without losing her groups — **or** she learns that without **password + userId** she cannot recover (documented tradeoff).

**Resolution:** She either continues seamlessly or accepts **social recovery** (friends re-invite, new user id) — both outcomes must be **clear, not silent failures**.

**Traceability:** Session recovery and failure semantics align with **`docs/user-identification.md`** and **FR1–FR4**, **NFR-S6**; client flows in architecture.

### Journey 4 — You (builder / operations): “Ship it and sleep”

**Opening:** You deployed Java + PWA to a **small free/low-cost** stack and invited the first real group.

**Rising action:** You watch **aggregate** metrics: **2xx/5xx**, **rate-limited request counts** (every endpoint participates; stricter limits on expensive/abusable routes), coarse counters for groups/expenses — **not** per-user tracking dashboards.

**Climax:** A friend hits a **rate limit** during a bad script or bug; the API rejects safely, the PWA still **records intent locally** (per success criteria) and shows **what to do next**, without you doing emergency SSH at 2am.

**Resolution:** The weekend proves **correctness + limits + observability** — enough to tell a credible **production Java** story.

**Traceability:** **FR25–FR26**, **NFR-S5**, **NFR-D2**, and Success criteria / Domain sections on operations and abuse.

### Journey Requirements Summary

| Area | Journeys that demand it |
|------|-------------------------|
| **Identity & session** | 1, 2, 3 — register / refresh / re-auth flows; clear loss-of-access messaging |
| **Groups & membership** | 1, 2 — create group; invite URL; pending join; creator approve; peer members |
| **Ledger** | 1, 2 — add/list/edit expenses (exact rules TBD in functional reqs); settlement math |
| **Settlement UX** | 1, 2 — balances view; **Share → clipboard**; **Settled** transition; any member can drive |
| **i18n** | 1, 2 — Spanish-only UI strings |
| **Reliability / abuse** | 4 (+ edge of 2) — **all-endpoint** rate limits; client under limits/offline |
| **Lifecycle** | 1 — **30-day** removal; settled + expiry semantics |
| **Privacy** | 1, 4 — no third-party trackers on PWA; aggregate observability only |

## Domain-Specific Requirements

This product is **not** a **payment institution**: it does **not** move money, hold customer funds, or provide regulated financial services. Domain pressure comes from **peer trust**, **money-adjacent correctness**, **privacy**, and **proportionate security** — aligned with **medium** complexity in the PRD classification.

### Compliance & regulatory

- **No in-scope PCI DSS / PSD2 / licensing** as defined for this v1: no card vault, no settlement rails inside the app; users settle **outside** the product (cash, bank apps, etc.).
- **EU / UK personal data (likely):** processing may include **pseudonymous user ids**, **display names**, **expense descriptions**, and **amounts** tied to small social groups. Plan for **GDPR-aligned** practices where applicable: **lawful basis** (typically consent/contract with the user), **data minimization**, **retention** aligned with the **30-day group lifecycle** and post-settled deletion, and a **clear path** for users to understand what is stored (even without email accounts — e.g. in-product copy + export of “what we hold” if required).
- **No special clinical, employment, or children’s-product regime** is assumed unless you later target those contexts; **friend-only positioning** is the default scope boundary.

### Technical constraints

- **Ledger integrity:** balances and settlement outputs must be **consistent** with stored expenses under defined rules (see tests in Success / Technical criteria).
- **Security:** follow **`docs/user-identification.md`** for **tokens, cookies, CORS, rotation, and rate limits**; treat **`userId` as non-secret** but **credential stuffing** as in-scope abuse.
- **Abuse / cost:** **every API endpoint** is rate-limited with **per-endpoint** thresholds; protect **join**, **auth**, and **write** paths especially.
- **Observability:** **aggregate** signals only for product v1 stance on privacy; avoid building **behavioral analytics** that contradict the “no trackers” client posture.

### Integration requirements

- **None mandatory for v1** beyond **hosting**, **relational DB**, and **optional** CAPTCHA / edge provider (e.g. Cloudflare) if chosen. **No required bank or wallet integrations.**

### Risk mitigations

| Risk | Mitigation direction |
|------|----------------------|
| Users treat app as “bank-grade safe” when it is not | **Clear copy:** IOU tracker; **no custody**; **you** settle money elsewhere |
| Wrong balances destroy trust | **Heavy automated testing**; visible “last updated / sync” where helpful |
| GDPR complaints / data subject requests | **Short retention** by design; document **what** is stored; define **operator response** (even if mostly “data aged out”) |
| Session / cookie incidents | **SameSite / Secure / rotation** per identity doc; **security review** before friend invite |
| Invite link leaks | **Unguessable tokens**, optional **rotation/revocation** (functional spec); **approval** gate |

## Innovation & Novel Patterns

### Detected innovation areas

- **Interaction model:** settlement truth is **optimized for chat apps** (structured **clipboard** export) rather than forcing screenshots or in-app payments — a deliberate **“meet users where they already settle money”** pattern.
- **Trust + lifecycle bundle:** **member-approved join** (social gate — any existing approved member may act) paired with a **hard 30-day ceiling** on group data — uncommon vs “forever ledger” competitors; trades archive depth for **scope control and privacy posture**.
- **Identity packaging:** **UUID + password + short access + HttpOnly refresh**, **no email recovery**, explicit **loss-of-access** semantics — challenges the default “account = email” assumption while staying implementable in a **PWA**.

### Market context & competitive landscape

- **Adjacent products** (Splitwise-class) typically assume **accounts**, **long retention**, **notifications**, and often **native apps or monetization via ads/analytics**. This v1 **rejects several of those defaults** on purpose for a **small, trusted audience** and a **builder-owned** stack narrative.
- **Innovation is not “no competitors”** — it is **narrow positioning + technical honesty** (non-custodial, bounded retention, no client trackers) with **strong engineering discipline** (Java, tests, rate limits on **all** endpoints).

### Validation approach

- **Primary validation:** one **real** friend group completes the **full journey** (see Success criteria) using production deployment.
- **Secondary validation:** **automated test matrix** for settlement math and **auth/session** contract tests aligned with `docs/user-identification.md`.
- **Optional:** lightweight **usability check** with 1–2 friends on **Spanish copy** and **offline/rate-limit** messaging (no formal lab required).

### Risk mitigation

| Risk | Fallback / mitigation |
|------|------------------------|
| “Novel” auth feels too harsh | **Very clear UI copy** on password loss; optional future **export** if users demand an artifact beyond 30 days |
| Offline + sync bugs dominate | **Scope sync rules** tightly in functional reqs; start with **minimal** offline surface if schedule slips |
| Clipboard workflow ignored | Keep **on-screen balances** authoritative; clipboard is **convenience**, not sole output |
| Innovation creep | Treat **WebAssembly** and other CSV triggers as **out of scope** unless a later story needs them |

## Web App Specific Requirements

### Project-type overview

**pagamepobre** is a **PWA-first web application**: a **single-page / app-shell** experience with a **Java HTTP API**, **Spanish UI**, **service worker–backed offline tolerance**, and **cookie + Bearer** auth per `docs/user-identification.md`. It is **not** a marketing-heavy public website; primary entry is **direct URL / installable PWA** for a **small friend audience**.

### Technical architecture considerations

- **Hosting alignment:** PWA and API **same site or explicitly coordinated origins** so **`POST /refresh`** and **cookie `SameSite` / CORS** behave predictably (see identity doc).
- **API contract:** **JSON** request/response for v1; errors with **stable codes** for client sync/offline UX.
- **Security transport:** **HTTPS** in production; **Secure** cookies; **no secrets** in client bundles.

### Browser matrix

- **Support:** **last two major versions** of **Chrome**, **Firefox**, and **Safari** on **mobile only** (Android + iOS), i.e. the engines that matter for **PWA + service worker + fetch with credentials** in the friend-use context.
- **Explicit non-goals:** **Microsoft Edge** as a distinct support target; **desktop browsers**; IE / legacy mobile WebViews without modern PWA primitives.

### Responsive design

- **Mobile-only product:** layout, density, and flows are designed for **small phone screens** and **thumb reach** only.
- **Desktop:** **not a design target** — if the PWA is opened on a wide viewport, a **centered phone-width column** (or similar **minimal adaptation**) is acceptable; **no dedicated desktop UX**.

### Performance targets

Quantitative targets (**first interactive use**, **read-heavy API p95**, **UI thread blocking**) are defined in **Non-functional requirements → Performance** (NFR-P1–NFR-P3). Implementation budgets (bundle size, caching, query shape) belong in the **architecture** document.

### SEO strategy

- **Minimal SEO for v1:** app is **authenticated / task-focused**; no requirement for **public indexable marketing pages**. Optional single **public landing** later; **out of scope** unless added.

### Accessibility level

- **Baseline:** keyboard navigability, **visible focus**, **labels** on forms, **sufficient contrast** for core flows (create/join, expenses, balances, share, settle).
- **Stretch:** align with **WCAG 2.1 AA** where feasible without blocking ship; document known gaps if any remain.

### Implementation considerations

- **Offline:** **write intent locally** when server refuses (rate limit / network); **clear sync status** and conflict policy in functional requirements.
- **i18n:** **Spanish only** in v1 — no runtime language switching.
- **PWA manifest + icons** for installability; **no third-party analytics scripts** in the client shell.

## Project Scoping & Phased Development

### MVP strategy & philosophy

- **Approach:** **Experience + reliability MVP** — the smallest scope that still delivers the **full agreed journey** (create → invite → approve → expenses → balances → clipboard share → settled) with **identity, limits, observability, and 30-day lifecycle** intact. For you, **“MVP” = that complete v1**, not a stripped teaser release.
- **Validated learning:** **one real friend group** on production (see Success criteria).
- **Resources:** effectively **solo builder** (you) with AI-assisted implementation; **Java backend** is the primary depth investment; **PWA** must be **good enough to adopt** on **mobile only**, not desktop-polished.

### MVP feature set (Phase 1 — friend-ready v1)

**Core user journeys supported:** Ana **happy path**, Bruno **join/contribute/settle**, Ana **session recovery**, builder **ops/rate-limit** path — as in **User journeys**, backed by **`friendly-ready.txt`**, **`docs/user-identification.md`**, and **Web app specific requirements** (mobile-only).

**Must-have capabilities (summary):**

- **Identity:** flows per **`docs/user-identification.md`** (register, refresh, returning-user re-auth).
- **Groups:** create; **invite link**; **pending join** visible **in-app** to all approved members; **approve**/**decline** by any approved member; **30-day** expiry enforcement.
- **Ledger:** members add expenses; **correct settlement math** + tests.
- **Settlement UX:** balances / who owes whom; **Share → clipboard**; **Settled**; **any member** may drive settlement start.
- **Client:** **Spanish-only** PWA; **offline-tolerant** behavior per success criteria; **no third-party trackers**.
- **API:** **JSON**; **rate limiting on every endpoint** with **per-endpoint** policies; **aggregate observability**.
- **Hosting:** production deploy on **free/low-cost** stack where practical.

### Post-MVP features

**Phase 2 (optional — after v1 if you choose):** push notifications; email-based flows; export beyond clipboard; multi-currency; longer retention; richer roles; **desktop-tuned** layout if demand appears.

**Phase 3 (optional expansion):** not planned as a **second product line**; only **new decisions** if motivation changes (e.g. public marketing site, different audience).

### Risk mitigation strategy

| Category | Mitigation |
|----------|------------|
| **Technical** | Narrow **offline** scope in functional reqs if slip risk; **tests** on settlement + auth; **secrets** and **CORS/cookie** checklist before friends |
| **Market / adoption** | **Mobile-only** polish and **clear copy** on auth loss; **clipboard** path matches real chat habits |
| **Resource** | **Defer** Phase 2 items entirely; cut **features**, not **correctness or security**, if time runs short |

## Functional Requirements

### Identity & access

- **FR1:** A visitor can create a **logical identity** in the system **without providing an email address**.
- **FR2:** A person with a logical identity can use **protected product capabilities** when their client presents **valid credentials** according to product rules.
- **FR3:** A person whose session is no longer valid can **re-establish access** using their **logical identity reference** and their **chosen secret** (when that reference is still available).
- **FR4:** The product **clearly explains** when access **cannot be recovered** if the user loses their secret or identity reference.

### Groups & membership

- **FR5:** An authenticated user can **create a group** with a human-readable name.
- **FR6:** A group creator can obtain an **invitation artifact** (e.g. link) to share so others may request to join that group.
- **FR7:** A person with a valid invitation can **submit a membership request** with a **display name**.
- **FR8:** Any approved group member can **see pending membership requests** for their group **inside the product** (no push notification required in v1).
- **FR9:** Any approved group member can **approve** a pending membership request.
- **FR10:** Any approved group member can **decline** a pending membership request.
- **FR11:** A group member can **see who else belongs** to a group they are in.

### Expenses & ledger

- **FR12:** A group member can **add an expense** for the group, including **amount**, **who paid**, and **who participates** in the split.
- **FR13:** A group member can **view all expenses** for a group they belong to.
- **FR14:** A group member can **edit an expense** on the group ledger according to **product-defined rules** (who may edit what).
- **FR15:** A group member can **remove an expense** from the group ledger according to **product-defined rules**.
- **FR16:** A group member can **see a total of recorded expenses** for the group (aggregate figure).

### Settlement & sharing

- **FR17:** A group member can **view computed balances** that show **who owes whom** within the group.
- **FR18:** A group member can **copy a structured text summary** of balances to the **system clipboard** for sharing outside the app.
- **FR19:** **Any** group member can **mark the group as settled** once real-world settlement is done (not restricted to the creator).

### Group lifecycle & retention

- **FR20:** The system **ends the usable lifetime** of a group after a **configured maximum duration**, after which the group **no longer appears** in the product for members.

### Mobile client, language & privacy

- **FR21:** A user can complete **primary flows** using an interface **in Spanish**.
- **FR22:** A user can open and use the product as a **mobile web application** from a URL on **supported mobile browsers** (per Web app requirements).
- **FR23:** When **network access is missing** or the **server refuses requests**, the user can still **perform or retain core actions** according to product rules, with **visible status** and **reconciliation** when service is available again.
- **FR24:** The product **does not load third-party advertising or behavioral-analytics scripts** in the client shell.

### Abuse prevention & operations

- **FR25:** The system **limits request volume** for **every exposed interface**, with **stricter or looser limits per operation type** to reduce abuse and cost.
- **FR26:** An **authorized operator** can inspect **aggregate operational indicators** for the running service (not individual user behavior tracking beyond what security requires).

## Non-Functional Requirements

### Performance

- **NFR-P1:** On a **reference mid-tier phone** over **typical 4G**, the **first interactive use** of the app after install/open (app shell + auth gate) completes within **5 seconds** in the **95th percentile** of internal test runs (method recorded in test notes).
- **NFR-P2:** For groups within the **intended size** (small friend groups; exact caps in engineering spec), **read-heavy** views (group home, expense list, balance view) return in **p95 ≤ 2 seconds** server-side processing under **reference load** (not global scale).
- **NFR-P3:** Client interactions that **block the UI** (e.g. heavy ledger recompute on device) **must not freeze** the UI thread for **> 200 ms** without a **loading indicator** (where client-side work exists).

### Security

- **NFR-S1:** All client–server traffic in production uses **TLS 1.2+** end-to-end.
- **NFR-S2:** **Secrets** (session renewal material, API secrets, DB passwords) are **not stored in source control** and **not logged** in plaintext.
- **NFR-S3:** **Authentication cookies** use **`Secure`** in production and **`SameSite`** policy consistent with the documented threat model for cookie-authenticated endpoints.
- **NFR-S4:** **Credential verification** uses a **modern slow password-hashing algorithm** with per-user salt and parameters appropriate to the deployment (details in architecture).
- **NFR-S5:** **Every API endpoint** participates in **rate limiting** with **per-route policies** (stricter for auth, join, and write-heavy operations).
- **NFR-S6:** **Authentication responses** do not leak whether a **logical identity reference** exists vs wrong secret (uniform failure class + timing-safe verification discipline — specified in architecture).

### Scalability

- **NFR-SC1:** The system is sized for **~10 concurrent humans** and **tens of active groups**, not enterprise multi-tenant scale; behavior must remain **correct** at that scale, not globally elastic.
- **NFR-SC2:** **Database and API design** avoid **unbounded scans** for common group operations (pagination or caps where lists could grow).

### Accessibility

- **NFR-A1:** **Core flows** (identity setup, create/join group, add expense, view balances, share, settle) are **operable on mobile** with **system font scaling** up to **~130%** without broken layout.
- **NFR-A2:** **Target:** meet **WCAG 2.1 Level AA** for those core flows where feasible; any **known gaps** are listed in a **pre-launch accessibility note** rather than silently shipped.

### Data lifecycle & privacy

- **NFR-D1:** **Group-scoped data** is **automatically purged** or made **inaccessible** after the **configured maximum group lifetime** (30 days) plus any **short technical buffer** defined in implementation (must be documented, not unbounded).
- **NFR-D2:** **Observability** uses **aggregate and operational signals**; it does **not** build **per-user behavioral profiles** for marketing purposes.

## Brainstorming reconciliation

Themes from `_bmad-output/brainstorming/brainstorming-session-2026-04-15-122025.md` that **inform** the product but are **not** fully captured as numbered FR/NFR above — **decide and document** in UX, architecture, or stories:

- **Human verification** (e.g. CAPTCHA, Turnstile, hCaptcha) on **account creation / login / join** after abuse thresholds, per brainstorm and `docs/user-identification.md`.
- **Group naming policy** — allowed length, unicode/emoji, normalization, optional profanity handling (Question Storming batch).
- **Invite token model** — one group link vs rotating vs per-invitee targeting (SCAMPER / join flow); implied by **FR6–FR7** but **wire format and revocation** are architecture decisions.
- **Member removal** — “user with no expenses can be removed” (White Hat) needs explicit product rules beyond **FR10–FR11**.
- **Visual and IA quality** — brainstorm noted **strong mobile UI** despite backend focus; pick a **single design reference** (e.g. internal mini style guide or external URL) in UX or architecture so the friend-ready v1 does not ship **accidentally ugly**.
- **Optional edge / policy** items (export format, audit log visibility, multi-device same member) remain **out of v1** unless pulled into FRs in a PRD revision.
