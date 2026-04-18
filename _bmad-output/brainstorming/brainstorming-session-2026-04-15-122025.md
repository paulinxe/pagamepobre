---
stepsCompleted: [1, 2, 3]
inputDocuments: []
session_topic: 'Friend-first expense-sharing PWA (Splitwise/Tricount spirit); PWA-only; no traditional registration; link-based groups with join approval; all members peers; Java backend for production + learning.'
session_goals: 'Define MVP and product boundaries; clarify trust/identity without signup; surface open questions before deeper domain research; keep scope small for real friends as users.'
owner_release_strategy: 'Single friend-ready v1 — build the whole product to a shippable bar before inviting friends; no staged incremental public MVP.'
selected_approach: 'ai-recommended'
techniques_used: ['Question Storming', 'Six Thinking Hats', 'SCAMPER Method']
ideas_generated: []
context_file: ''
current_technique: ''
technique_phase: 'complete'
current_workflow_step: 'step-04-idea-organization'
question_storming_status: 'complete (user: move on)'
six_thinking_hats_status: 'complete (Blue captured)'
scamper_status: 'complete (2026-04-16): S+C documented; A/M/P/E/R skipped by owner — energy preserved; no further SCAMPER required'
---

# Brainstorming Session Results

**Facilitator:** God (session owner) — facilitated by Mary (BMad)
**Date:** 2026-04-15

## Session Overview

**Topic:** Friend-first expense-sharing PWA (Splitwise/Tricount in spirit, not a clone). PWA only — no native app install pressure. No traditional user registration. Groups via shareable link; existing members approve join requests. Every participant is a full peer (e.g. can add expenses). Java backend: ship to production with real users and learn the language.

**Goals:** Define the idea sharply enough to proceed without guesswork: MVP scope, what “no registration” means in practice, trust and access control at a product level, and explicit non-goals. Outcome-oriented toward clarity before domain research (DR).

### Context Guidance

_No external context file — session driven entirely by owner input._

### Session Setup

- Owner wants a **small** tool mainly for friends, with **portfolio + learning** motivation (Java, first deployment with real users).
- **Hard constraints expressed:** no forced app installs (PWA); no signup wall; join gating via **approval** alongside link.
- **Open / deferred:** full identity model, edge cases, and feature depth — intentionally left for generative brainstorming next.

## Approach selection

**Chosen path:** [2] AI-recommended techniques.  
**Status:** Confirmed — user selected `[C] Continue` (2026-04-15).

## Technique selection

**Approach:** AI-recommended techniques  
**Analysis context:** Friend-first expense PWA; define before DR; trust without traditional registration.

**Recommended sequence**

1. **Question Storming** — Map the unknowns (questions only, no premature solutions).  
2. **Six Thinking Hats** — Full-lens pass including risks and benefits.  
3. **SCAMPER** — Mutate and trim MVP scope.

**AI rationale:** Session goals emphasized definition over research; hardest risks sit in identity, links, and approval — Question Storming first avoids building on hidden assumptions.

---

## Technique execution (live)

### Phase 1 — Question Storming _(complete)_

**Wrap — user said `move on`**

- **Key material generated:** Two owner batches of concrete questions + facilitator theme clusters + optional seed list (money, join/link, privacy, devices, MVP scope, governance, light compliance).
- **Breakthrough pattern:** Tension repeatedly returns to **membership proof without accounts**, **device/continuity**, **abuse/limits**, and **what “truth” and retention mean** after settlement.
- **Energy:** High signal-to-noise; owner comfortable with policy and edge-case thinking.

**Batch 1 — Owner questions (raw)**

- We don't have registration so how can we identify a single user?
- What happens when someone loses their phone? Their browser?
- What happens when the user internet is not reliable / has no connection at all?
- What happens when a Group has only 1 user and that user leaves the Group?
- What should be the maximum amount of expenses a Group should allow?
- How many Groups a single user may be able to create?
- Should the backend automatically close a Group after some time of no use?
- What are the actions that each user is able to do within a Group?
- How are the users of a Group going to see who owes what?
- How should we prevent bots to access the app?
- It's quite normal in apps like this to take a screenshot of the final balance to see who owes what. Is it maybe a better option than this screenshot so it can easily be shared?

**Facilitator clustering (themes, still open questions — not answers)**

| Theme | Questions touching it |
|--------|------------------------|
| Identity & continuity | single-user identification; lost phone/browser |
| Network / offline | unreliable or no connection |
| Group lifecycle & empty states | last member leaves; auto-close after inactivity |
| Limits & abuse | max expenses; max groups created; bot prevention |
| Capabilities & equity | what actions each participant can do (peer-admins) |
| “Truth surface” / social sharing | who owes what; screenshot vs shareable summary |

**Batch 2 — Owner questions (raw)**

- How do we prevent spam access tries from the same person to join a Group?
- What kind of characters are we going to allow for the name of the group? Emojis?
- Once a Group is settled (all participants have either payed/received the money), for how long do we keep the records in the DB?
- As there are no users, how can we know a user belongs to a Group?
- How many interactions with the API a user would be allowed to have per minute/hour/etc?

**Facilitator clustering (batch 2)**

| Theme | Questions touching it |
|--------|------------------------|
| Abuse / join friction | spam join attempts from same actor |
| UX + data hygiene | group naming rules (emoji, unicode, length, profanity?) |
| Retention & lifecycle | post-settlement DB retention (“how long is truth stored?”) |
| Membership proof (no accounts) | how we know a user belongs to a group (rhymes with batch 1 identity) |
| Ops / cost / fairness | API rate limits per time window |

**Facilitator question seeds (unanswered — optional to adopt)**

_Money & semantics_

- What does “settled” even mean if people still owe each other informally outside the app?
- Do we allow **partial settlements**, or only “everyone net-zero in the model”?
- What happens if someone **edits** an expense after others already acted on it?
- Do we need **categories/tags**, or is free text enough to cause chaos?

_Join / link / social graph_

- Is the invite link **one-time**, **rotating**, **per-person**, or **one link to rule them all**?
- What happens if **two people pick the same display name** in one group?
- Should pending join requests **expire** if nobody votes?

_Privacy & leakage_

- What should a **non-member** ever be allowed to see (anything at all)?
- Should group data be **exportable** (and by whom), and in what format?
- What’s the story if someone posts the link in a **public** channel by accident?

_Device & “session” reality_

- Can one human use **multiple devices** “as the same member,” or does each device look like a new entity?
- What happens on **browser private mode** or “clear site data”?

_Product boundaries_

- Is **chat/comments on expenses** in scope, or strictly ledger-only?
- Is there any **notification** story (push, email, SMS) without registration — or is “open the PWA” the only channel?
- What’s explicitly **out of scope** for v1 that competitors assume is table stakes?

_Governance among equals_

- Can **any** member remove **any** other member, or is that forbidden forever?
- What happens if members **split into factions** (half approve a join, half reject)?

_Compliance-ish (light touch, still questions)_

- Do we need a path for **“delete my data”** even without accounts?
- Should we log **audit history** (“who changed what”) — and who can see it?

---

### Phase 2 — Six Thinking Hats _(complete)_

**Hat order for this session:** White → Red → Yellow → Black → Green → Blue  

#### White Hat — factual bullets (owner capture)

- Users don't need to register.
- Users can create Groups.
- A Group is a set of Users. Within each group, users can at least add Expenses.
- An Expense has: an amount of money, who paid, and for whom (example: Alice paid 10 EUR for her share and Bob's share).
- Users can join a Group via an invitation link; after access, someone in the Group must approve.
- At some point a Group is settled: everyone has received/paid pending amounts per the model.
- A User with no expenses can be removed from a Group.
- Frontend is a PWA; no app install required.
- PWA must work offline and sync when internet is available.
- PWA UI is Spanish only; translations out of scope.
- UI must show total Expenses for the Group (somewhere).
- Backend: Java, Docker-oriented project.
- Backend: rate limiting required.
- Backend: observability required.
- Retention policy must be decided for how long Groups and Expenses stay in the database.
- No third-party visibility stack on the PWA (no trackers, no GA, etc.).
- Expected scale: small — on the order of ~10 people if lucky.
- Hosting goal: free-tier platforms where possible to avoid spend.

_Facilitator note (still White-adjacent): several items are **declared product/engineering requirements** rather than externally verified facts — captured as owner-stated baseline for the session._

#### Red Hat — gut / emotion (owner capture)

- Happy to ship something real so at least 1–2 genuine users can use it.
- Interview narrative motivation: can credibly say a Java app was deployed with real users.
- Fear: bots, attacks, DoS, database exposure.
- Lazy / low energy toward PWA work — primary interest is backend.
- Doubt about how the UI should look.
- Intimidation by Java ecosystem (“beans and stuff”); expects fear to shrink by doing.

_Facilitator note: no rebuttals in Red — captured as stated._

#### Yellow Hat — benefits / optimism (owner capture)

- Unlocks Java knowledge, important for future as a backend developer.
- Friends get a tool without ads/trackers and without installing another native app.
- Small audience reduces pressure for hyper-complex edge cases and heavy ops (e.g. no Kubernetes expectation).
- Optional upside: network effect to friends-of-friends; possible future monetization if it succeeds.

_Facilitator note: Yellow captures upside as stated; not a business plan._

#### Black Hat — risks / what can go wrong (owner capture)

_Security / abuse_

- Misconfigured secrets could leak.
- Misconfigured rate limiter could harm availability (bring down or degrade backend).
- If rate limiting is insufficient, hosting/API overuse could incur unexpected charges.

_Offline + sync_

- Primary usage expected: each person enters their own expenses or one person enters all; shared responsibility to verify. Owner rates sync concern as lower given that social pattern.

_No-registration identity_

- Identification approach not yet known; core vulnerability surface is enforcing that only participants of a group can mutate that group’s data.
- Lost access for one actor considered acceptable socially — others can continue / compensate.

_Free hosting + Java + observability_

- Resource consumption unknown; hosting/cost model still TBD.

_Product trust_

- Arithmetic / ledger correctness is existential: wrong totals destroy trust; owner calls for strong automated test coverage.

_Facilitator note: Black captures downside as stated; mitigations deferred to Green._

#### Green Hat — mitigations / options / experiments (owner capture)

_Secrets / config_

- Use cloud secret manager where available (e.g. AWS); if Oracle Free Tier, investigate equivalent — no plaintext keys/passwords in repo or runtime config.

_Rate limits + cost_

- Per-endpoint limits: e.g. create group ~1–2 per 24h; add expenses ~5/hour; consider Token Bucket.
- When server rate limit hits, client should still allow local capture of expenses and sync later — user must be clearly informed.
- Cap maximum concurrent/live groups globally to bound DB growth (number TBD).
- Consider IP/geo filtering (initial thought: Europe-only) — owner notes conflict: Spanish users abroad may appear non-European; tension acknowledged.
- Consider Cloudflare (or similar) in front of origin.

_Group-only mutation without accounts_

- Owner requests help — direction unclear.
- Tentative thought: device-derived identifier for API actor — discomfort because it feels like “gathering user info”; unresolved.

_Correctness / tests_

- Heavy unit testing for settlement math across 1..n participants and n expenses (combination coverage).
- Functional/API tests asserting responses match what PWA expects.

_PWA / UI_

- Wants visually strong UI despite low motivation for frontend work — “ugly = no adoption.”
- Likely use `https://getdesign.md/` for consistent UI direction.
- May want facilitation on information architecture / where to place things on screens.

_Java_

- Confidence expected to rise once endpoints exist and tests pass.

_Facilitator note: Green is ideation — not committed architecture._

#### Blue Hat — process / sequencing / meta (owner capture)

_Decision stack_

1. Full product definition before coding: screens, endpoints, domain questions resolved (how app looks and works).
2. Validate free-tier / free options for chosen stack (e.g. verify DB path such as Supabase free tier is real for needs).
3. Then start implementation.

_Spikes_

- Prefer resolving unknowns during the product-definition phase rather than ad-hoc spikes before that gate.

_Help channels_

- Primary: AI assistant.
- UI feedback: friends once something showable exists.

_Definition of “shipped”_

- Deployed to production and used by owner/friends on a real trip; counts toward interview narrative.

_Stop rule_

- Keep product intrinsically simple; recognize “too deep” by feel — not a formal rule yet.

_Facilitator note: Blue captures process intent; “100% defined” is a self-imposed gate — revisit if it blocks shipping._

---

### Phase 3 — SCAMPER _(complete)_

_SCAMPER letters: S C A M P E R — owner closed session after S+C; A–R intentionally not pursued (facilitator: valid stop — convergent energy next)._

#### S — Substitute

- Users can be thought of as **devices** for expense purposes — equivalent from ledger POV.
- Substituting away from multi-person expense entry is **unacceptable**; refuses to lose “different people add expenses.”
- **Java is non-substitutable** for this project (learning / interview prep goal).
- Supabase specifically is substitutable; another free tool is fine. Paid hosting acceptable if **low** (e.g. ~5 EUR/month).
- Postgres not mandatory; **MySQL or other SQL** acceptable — wants to stay in **relational SQL** land.

#### C — Combine

_Invite link + approval (single gesture)_

- 2FA rejected as too heavy for friend-scale UX.
- Direction: backend `users` table so an invite can target **a specific user row**; when endpoint hit, system must verify link access matches intended user — **how users are identified** still TBD.

_Settlement view + shareable artifact_

- Prefer **one tap → copy structured text** to clipboard (names + amounts owed) for paste into WhatsApp / Telegram etc. — canonical-ish summary without screenshot dependency.

_Observability + privacy_

- Acceptable aggregate signals: endpoint hit counts, 5xx count, 2xx count, rate-limited request count, groups created, groups settled, expense counts per group (aggregated / not per-user tracking in description).

_Device identity + “no creepy collection”_

- If `users` table exists, creation moment needs an identifier — candidates: **device id** (uncertain feasibility from PWA), or **OS + IP** combination — owner notes uncertainty.

#### A / M / P / E / R — _(not run; session closed here by owner)_

_Owner chose to preserve energy and move to organization. Open design space (adapt/magnify/eliminate/reverse) remains available inside **Phase 4** as prioritization lenses, not as more letters._

---

### Phase 4 — Idea organization & action planning _(in progress)_

**Owner release philosophy (2026-04-16):** For this project, **“MVP” is not a thin first public release with later increments.** The **first version friends see is the product you consider finished enough to recommend** — one coherent **friend-ready v1**, built before the “please install habits” conversation. Phase 4 below uses **v1 / friend-ready** language on purpose; **internal** sequencing (what you build first in private) can still be ordered without implying staged launches to users.

**Workflow note (BMad):** After the three techniques, convergent work still applies — cluster, decide **scope for that single v1**, and name **next actions**. The difference is prioritization is about **completeness and quality for one cut**, not about shrinking scope for an early public ship (unless *you* choose to cut scope from v1 permanently).

#### Theme clusters (from this session — facilitator synthesis)

| Theme | What already lives here |
|--------|-------------------------|
| **Identity & membership** | No traditional registration; device-as-actor tension; `users` row + invite targeting; join approval; “how we know you belong to this group” |
| **Trust, correctness, abuse** | Ledger math as existential risk → heavy tests; rate limits; bot/DoS fear; spam join attempts; secrets hygiene |
| **Offline & sync** | PWA offline + sync; server rate-limit UX = still capture locally + inform user |
| **Product surface** | Spanish-only UI; total expenses visible; clipboard “who owes what” share; strong UI despite low PWA motivation |
| **Lifecycle & data** | Retention TBD; settled groups; empty group / last member; optional auto-close |
| **Engineering & ops** | Java non-negotiable; Docker; relational SQL; free/low hosting; observability aggregates without creepy tracking |

#### Draft action items (edit anytime) — _friend-ready v1, not incremental user-facing MVP_

1. **Lock a one-page v1 definition** — end-to-end flow you are willing to stand behind before inviting friends (e.g. create group → invite → approve join → add expenses → balances → copy summary) plus **explicit out-of-scope for v1** (still “non-goals,” not “phase 2 roadmap” unless you want one).
2. **Pick the membership model you will ship in that v1** — smallest *credible* story (e.g. opaque token + approval + social recovery on device loss) so friends are not beta-testing identity chaos.
3. **Schedule the next artifact** — PRD, architecture note, or **domain research (DR)** when you want depth without holding it all in your head.

**Your move when you’re rested:** skim the table, then say whether you want **v1 scope tightening** (what must be in the first friend-facing build vs permanently cut) or **documentation handoff** (e.g. PRD section from this session).
