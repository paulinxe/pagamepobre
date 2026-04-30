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
inputDocuments:
  - _bmad-output/planning-artifacts/prd.md
  - docs/user-identification.md
  - docs/friendly-ready.txt
workflowType: architecture
project_name: pagamepobre
user_name: God
date: 2026-04-16
lastStep: 8
status: complete
completedAt: 2026-04-16

# Architecture Decision Document

*This document builds collaboratively through step-by-step discovery. Sections are appended as we work through each architectural decision together.*

## Project Context Analysis

### Requirements Overview

**Functional Requirements**

The PRD defines **26 functional requirements (FR1–FR26)** that imply the following architectural surfaces:

- **Identity & access (FR1–FR4):** Logical users without email; protected capabilities with valid credentials; re-auth using stored `userId` + password when the session is dead; explicit UX for irrecoverable loss of password or `userId`. Implementation must align with `**docs/user-identification.md*`* (`POST /register` for first visit vs returning user, `POST /refresh`, Bearer access, HttpOnly refresh, no duplicate UUID on re-auth).
- **Groups & membership (FR5–FR11):** Group creation, shareable invite artifact, join with display name, in-app pending list visible to all approved members (approve/decline available to any approved member), member roster. Implies **invite token model**, **membership states**, and **authorization** scoped to group membership (approved status required; creator tracked separately for display only).
- **Expenses & ledger (FR12–FR16):** CRUD-style ledger operations with **product-defined edit/delete rules** (to be fixed in architecture/stories), expense listing, and aggregate totals. Implies **transactional writes**, **audit-friendly or at least consistent read models**, and **pagination/caps** for lists (NFR-SC2).
- **Settlement & sharing (FR17–FR19):** Computed who-owes-whom, **clipboard-friendly structured summary**, and **settled** state driven by **any** member. Implies **idempotent settlement projection**, **stable text serialization** for share, and **state machine** for group status.
- **Group lifecycle (FR20):** **Maximum group duration** (30 days in `friendly-ready.txt`) after which the group **disappears** from product and storage. Implies **enforcement in API and persistence**, **scheduled purge or tombstone + hard delete**, and **client handling** of vanished groups.
- **Mobile, language & privacy (FR21–FR24):** Spanish primary flows; **mobile web/PWA** on supported browsers; **offline or server-refusal** paths with visible status and reconciliation; **no third-party ad/behavioral analytics** in the client shell. Implies **service worker strategy**, **sync queue**, **i18n layer**, and **dependency/content policy** (no tracker scripts).
- **Abuse prevention & operations (FR25–FR26):** **Rate limits on every exposed interface** with **per-operation tuning**; **aggregate** operational indicators for an authorized operator, not per-user behavioral analytics. Implies **middleware/gateway limits**, **structured error codes** for clients, and **metrics/logging** design that respects NFR-D2.

**Non-Functional Requirements**

NFRs that will **directly shape** architecture include:

- **Performance (NFR-P1–P3):** Time-to-first-interactive, server-side p95 for read-heavy views, and UI-thread budgets — affect **bundling**, **caching**, **API shape**, and **where balance math runs** (client vs server).
- **Security (NFR-S1–S6):** TLS, secret handling, **Secure + SameSite** cookies, **slow password hashing** (aligned with identity doc: Argon2id preferred), **uniform auth failure semantics** and timing discipline, **universal rate limiting**.
- **Scalability (NFR-SC1–SC2):** Small scale (~10 users, tens of groups) but **correct** behavior; avoid unbounded list scans — affects **indexes**, **query design**, and **list APIs**.
- **Accessibility (NFR-A1–A2):** Mobile operability with font scaling; WCAG 2.1 AA as target for core flows — affects **component choices** and **testing**.
- **Data lifecycle & privacy (NFR-D1–D2):** Purge or inaccessibility after max lifetime plus any short technical buffer; observability without marketing-style profiling — affects **retention jobs**, **DB schema TTL**, and **log/metric cardinality**.

**Scale & complexity**

- **Primary domain:** **Full-stack web** — **PWA (mobile-first)** + **Java HTTP API** + **relational database**.
- **Complexity level:** **Medium** (PRD): high stakes for **math correctness** and **session security**, moderate regulatory surface (non-custodial, GDPR-aware), no in-scope payment rails.
- **Estimated architectural components (high level):** **API layer** (auth, groups, invites, expenses, balances, admin/ops); **domain/ledger engine**; **persistence** (relational via **JDBC `repository`** layer, **ORM-free**); **background/scheduled retention**; **PWA shell** (routing, i18n, offline queue, auth bootstrap); **observability** (aggregates); **deployment** (reverse proxy, TLS, secrets).

### Technical Constraints & Dependencies

- **Stack direction (PRD):** **Java** backend, **relational SQL**, **Docker-oriented** deployment, **free/low-cost** hosting where practical.
- **Identity (canonical doc):** Access in `**Authorization`**, refresh in **HttpOnly** cookie, `**userId` in localStorage**; `**POST /refresh`** must target the **origin that set the cookie**; **strict CORS** for credentialed calls; refresh **rotation** with reuse detection policy.
- **Browser matrix (PRD):** Last two major versions of **Chrome, Firefox, Safari** on **mobile only** — PWA and `fetch` with credentials must work there; desktop not a design target.
- **Brainstorm-derived items** called out in the PRD for architecture/stories (not all as numbered FRs): optional **CAPTCHA** after thresholds; **invite token** wire format and revocation; **member removal** rules; **visual/IA reference** to avoid accidental low quality.

### Cross-Cutting Concerns Identified

- **End-to-end authentication and session lifecycle** (register, refresh, re-auth, token rotation, uniform errors).
- **Authorization** (group membership, approved-member actions including pending management, who may edit/delete expenses).
- **Rate limiting and abuse** (global per-endpoint participation, stricter sensitive routes).
- **Offline / sync** (local capture, reconciliation, user-visible status, conflict policy — to be detailed in later architecture steps).
- **Ledger correctness and testability** (settlement algorithm, edge cases, API contract tests).
- **Data retention and deletion** (30-day group lifecycle, post-settle semantics, optional technical buffer).
- **Privacy posture** (no client trackers; aggregate server telemetry only).
- **Internationalization** (Spanish-only v1; no runtime language switch).
- **Operational visibility** (2xx/5xx, rate-limit hits, coarse activity — without behavioral analytics).

## Starter Template Evaluation

### Primary Technology Domain

**Split full-stack foundation:** **Java REST API** (Spring Boot via Spring Initializr) + **TypeScript PWA client** (Vite PWA scaffold). This matches the PRD’s **web_app** shape: **mobile PWA** + **JSON API** + **relational DB**, with **cookie + Bearer** auth implemented in the API and consumed by the PWA.

### Host and container constraint (user)

- **No Java or Node/npm on the host** for day-to-day development or CI parity: the **JDK**, **Maven/Gradle**, and **Node** toolchains run **only inside Docker** (build and run images, or one-off `docker run` for scaffolding).
- **Backend and frontend** each have a **container build/run path** (typically **Docker Compose** with a **DB** service plus **api** and **web** services).
- **Base image families and Dockerfile shape** are defined in **Base container images & multi-stage builds** below; **pinning by digest** for reproducible prod deploys remains a follow-up when a hosting target is chosen.

### Base container images & multi-stage builds

**Goals:** reproducible builds on the **Docker-only host**, small **production** images, and a **development** path that still never requires JDK/Node on the laptop (only inside containers).

| Role | Default image family | Notes |
|------|----------------------|--------|
| **PostgreSQL** | Official **`postgres`** from Docker Hub | Pin a **specific major** (and optionally minor) in Compose, e.g. `postgres:17`; document upgrades in README. Prefer image lines that receive security updates. |
| **API — build** | **`eclipse-temurin:25-jdk`** (Eclipse Temurin / Adoptium) | Widely used, multi-arch; includes compiler + Maven if you install Maven in-image or use a wrapper stage. Alternative: separate **`maven:3-eclipse-temurin-25`** stage → copy artifact into Temurin JRE runtime. |
| **API — runtime** | **`eclipse-temurin:25-jre`** | **No JDK** in the image that runs in production; runs the Spring Boot fat JAR only. |
| **Web — build** | **`node:22-bookworm`** (or **`node:22-alpine`** if the team accepts musl) | Use an **Active LTS** Node line for `npm ci` / `npm run build`. Re-evaluate periodically. |
| **Web — runtime (production-shaped)** | **`nginx:stable-alpine`** serving **`dist/`** | Preferred default: static assets after `vite build`. Document MIME/cache headers for PWA (`manifest`, service worker). |

**Multi-stage Dockerfiles (required):** Both **`api/Dockerfile`** and **`web/Dockerfile`** use **at least two stages** — a **builder** (JDK + Maven / Node + npm) and a **final runtime** (JRE-only Temurin for API; nginx or equivalent for web static assets). Do not ship the full JDK or node_modules tree in the runtime stage.

**Non-root execution (required, dev and prod):** Processes that serve traffic or mutate the app filesystem must **not** run as **UID 0** inside the container.

- **`api`:** In **runtime** and **dev** stages that run Spring Boot, add a dedicated user/group (fixed **numeric** `UID`/`GID`, e.g. `10001`), `chown` only required directories (app workdir, tmp if needed), and end with **`USER`** before the JVM starts.
- **`web`:** The process serving the app in **dev** (e.g. `vite`) and **prod** (nginx or static server) must also run **non-root**. Default **nginx** images often start as root; use an **unprivileged** pattern (e.g. [`nginxinc/nginx-unprivileged`](https://hub.docker.com/r/nginxinc/nginx-unprivileged) or equivalent) or document an official recipe (listen on **1024+**, `user` directive, `USER`) so the main process is not root.
- **`db`:** Prefer the official **`postgres`** image, which already runs as the unprivileged `postgres` user; do not override entrypoint to run as root.

**Development vs production:** The **same** Dockerfiles should drive both flows where possible:

- **Production / CI image build:** `docker build` with default `TARGET` = final **runtime** stage (slim image).
- **Local development:** Prefer **Docker Compose** **profiles** and/or **`target:`** on build services so a **dev** stage (or dev override) can include Maven/npm, bind-mount source for hot reload, and run Spring Boot **devtools** or `vite` dev server **inside** the container — still **no** host JDK/Node.

If dev ergonomics require a third “tools” stage (e.g. one-off Initializr `curl` / `npm create`), document it as a **non-default** build target used only from README instructions.

### Starter Options Considered


| Option                                          | Role     | Pros                                                                                                   | Cons / notes                                                                            |
| ----------------------------------------------- | -------- | ------------------------------------------------------------------------------------------------------ | --------------------------------------------------------------------------------------- |
| **Spring Initializr** (`start.spring.io`)       | Backend  | Official BOM: **Web, Security, JDBC, PostgreSQL, Validation, Actuator** — **no JPA/Hibernate** starter | Does not generate domain or auth flows — implement `docs/user-identification.md` on top |
| **Plain `npm create vite@latest`**              | Frontend | Minimal, fast                                                                                          | PWA (manifest, SW, offline) is **manual**                                               |
| `**npm create @vite-pwa/pwa@latest`**           | Frontend | **PWA-first**: manifest + **vite-plugin-pwa** + Workbox-oriented patterns aligned with **FR22–FR23**   | Extra plugin surface; versions come from generated `package.json`                       |
| **Heavy JS full-stack monolith as primary API** | —        | Single repo                                                                                            | **Misaligned** with PRD emphasis on a **Java** production API                           |


**Database:** **PostgreSQL** with **Spring JDBC** (`NamedParameterJdbcTemplate` / `JdbcTemplate`) and **Flyway** — **no ORM** (no JPA, Hibernate, or Spring Data JPA) unless a future ADR reverses this.

### Selected starters

1. **Backend — Spring Boot** via **Spring Initializr**
2. **Client — Vite PWA** via `**npm create @vite-pwa/pwa@latest`** with `**react-ts**` (or `vue-ts` / `svelte-ts` if preferred — same PWA scaffold).

**Rationale:** Spring Boot covers **Web, Security, JDBC, validation, Actuator**; persistence is **explicit SQL** in `**repository`** classes (ORM-free). Vite PWA scaffold matches **installable PWA + offline**. **Scaffold commands** should be executed **inside containers** so the host stays Docker-only.

**Initialization commands** (run inside appropriate dev/build containers; **re-check `bootVersion` and `javaVersion`** against [start.spring.io](https://start.spring.io/) metadata when generating):

**Backend:**

```bash
curl -sL "https://start.spring.io/starter.zip" \
  -d type=maven-project \
  -d language=java \
  -d bootVersion=4.0.5 \
  -d javaVersion=25 \
  -d packaging=jar \
  -d groupId=com.pagamepobre \
  -d artifactId=api \
  -d name=pagamepobre-api \
  -d dependencies=web,security,jdbc,postgresql,validation,actuator \
  -o pagamepobre-api.zip
```

**Client (PWA + React + TypeScript):**

```bash
npm create @vite-pwa/pwa@latest pagamepobre-web -- --template react-ts
```

### Architectural decisions provided by starters

**Language & runtime:** Java **25** (LTS baseline for this project) on server; **TypeScript** on client (exact JVM/Node lines come from chosen images in implementation).

**Styling / UI:** Not fixed by starter — pick one approach early (e.g. CSS modules vs Tailwind) in implementation.

**Build tooling:** Maven + Spring Boot plugin (**JDBC**, not JPA); Vite + **vite-plugin-pwa** (exact plugin version from scaffold).

**Testing:** JUnit 5 / Spring Boot Test server-side; **Vitest** typical client-side (confirm in generated project). For the **API**, prefer **functional tests** — full HTTP request/response against real endpoints (with a real PostgreSQL instance in dev/Compose) so status codes, JSON shapes, stable `code` values, cookies, and DB side-effects stay asserted in one place. Reserve **narrow unit or integration tests** only when exercising the whole endpoint is impractical (e.g. isolated crypto or JDBC edge cases).

**Code organization:** Layered packages on server; feature-oriented `src/` on client; align with **Spanish i18n** and router in stories.

**Development experience:** Hot reload in dev containers; Actuator for ops; optional PWA `devOptions` for offline debugging.

**Note:** First implementation story can be **“repo layout + Compose + multi-stage Dockerfiles”** so **no host JDK/Node** is required end-to-end.

## Core Architectural Decisions

### Decision priority analysis

**Critical (block implementation if undefined):**

- Flyway-owned schema; expense + balance snapshot **transactional consistency**
- **Persistence:** **JDBC + explicit SQL** in `**repository`** — **no ORM** (no JPA/Hibernate) unless an ADR reverses this
- Auth/session aligned with `docs/user-identification.md` using **JWT access** + **DB-backed refresh** rotation
- Rate limiting **in Spring** for nuanced per-route rules; **nginx** for coarse edge limits

**Important:**

- REST error model + idempotency keys for offline/sync
- Minimal client dependency surface: **no React Query**; **Context** for shared UI/auth bootstrap state
- Docker-only toolchain on host; Compose for local integrated stack

**Deferred / implementation detail:**

- Exact Docker **image digests** per registry/environment (base **families** are defined under *Base container images & multi-stage builds*)
- Production host choice (Fly.io, Railway, VPS, etc.)
- Optional CAPTCHA provider after abuse thresholds (PRD / brainstorm)

### Data architecture

- **Migrations:** **Flyway** is the **only** schema authority (versioned SQL in-repo). **No** ORM-generated DDL and **no** `ddl-auto` style automation.
- **Persistence:** **JDBC** via Spring `**NamedParameterJdbcTemplate`** (or `JdbcTemplate`) inside `**repository**` implementations — **hand-written SQL**, `**RowMapper**` / record mapping to `**model**` types. **No JPA**, **no Hibernate**, **no Spring Data JPA**.
- **Ledger:** Normalized **expenses** (payer, participants, amounts, metadata).
- **Balances:** **Materialized snapshot** updated on **every** expense **create, update, delete** inside the **same database transaction** as the write. Read paths for “who owes whom” use the snapshot.
- **Concurrency:** Use **explicit locking** or equivalent **transaction isolation** so concurrent edits to the same group cannot produce inconsistent snapshots.
- **Database:** **PostgreSQL** for relational data, refresh token storage, and Flyway history.

### Authentication & security

- **Access token:** **Signed JWT**, short TTL; **no** global access-token revocation mechanism required (acceptable exposure window bounded by TTL).
- **Refresh token:** **Opaque** refresh value stored **only in hashed form** in **PostgreSQL**; support **rotation** and **reuse / theft detection** policy per `docs/user-identification.md`.
- **Transport:** **HTTPS**, **Secure** cookies, **SameSite** policy per identity doc; **Bearer** on mutating API except cookie-based `**POST /refresh**`.
- **Passwords:** **Argon2id** (preferred) or bcrypt per identity doc; uniform failure responses for returning-user path.
- **Rate limiting:** **Spring** implements **per-endpoint** limits (including stricter policies on `**/register**`, `**/refresh**`, join/expense writes). **nginx** (or similar) provides **optional coarse** limits (e.g. per-IP connection/rate zones) in deployment — **both** layers are in scope.

### API & communication patterns

- **Style:** **REST** over **JSON** for v1.
- **Documentation:** **README** and **`docs/`** as the human-readable contract reference; **functional (endpoint) tests** assert stable shapes and `code` values.
- **Errors:** JSON body with **stable `code**`, human-readable `**message**`, optional structured `**details**`; consistent mapping to HTTP status.
- **Idempotency:** Clients send `**Idempotency-Key**` (or equivalent) on **retriable writes** (e.g. expense creation) to support offline retries without duplicate ledger rows.
- **No GraphQL** for v1.

### Frontend architecture

- **Stack:** **Vite PWA** scaffold + **React** + **TypeScript** (per starter evaluation).
- **Routing:** `**react-router-dom**` for SPA routing unless later replaced by a custom history-based approach.
- **Server-backed data:** **No TanStack Query / SWR** — use `**fetch**` plus **React built-ins** (`useState`, `useEffect`, `useReducer`) and **small feature-local hooks**; optional **in-repo** `http.ts` helper (not an npm package). Team accepts additional **hand-written** loading/error/invalidation logic to **reduce third-party dependency surface** and supply-chain risk.
- **UI state:** **React Context** + **local component state** only (no global client state library in v1).
- **Offline:** **IndexedDB** (native API or minimal in-repo wrapper) for **queued mutations** and sync status; align with PRD offline/rate-limit UX.

### Infrastructure & deployment

- **Development:** **Docker Compose** with at least `**db**`, `**api**`, `**web**`; optional reverse-proxy service for TLS/nginx limits mirroring production. Use **profiles** or **build `target`** so dev containers can mount sources and run dev servers while prod images stay minimal (see **Base container images & multi-stage builds**).
- **Host machine:** **Docker + git + editor only** — **no** JDK/Node on the host; builds and scaffolding run **inside containers** or one-off container invocations.
- **Production:** **Container-first**; default runtime bases are **Eclipse Temurin 25 JRE** (API) and **nginx** (web static). **Image digest pinning** and cloud provider choice remain for the deployment story.
- **Observability:** **Spring Boot Actuator** and **structured logs**; **aggregate** metrics consistent with **NFR-D2** (no behavioral profiling).

### Decision impact analysis

**Implementation sequence (suggested):**

1. Compose + Dockerfiles (no host JDK/Node) → 2. Flyway baseline + **JDBC `repository**` implementations for core tables (users, sessions/refresh, groups, members, expenses, **balance snapshot**) → 3. Auth endpoints (`/register`, `/refresh`) + JWT/refresh plumbing → 4. Group/invite/membership → 5. Expense CRUD **with transactional snapshot recompute** → 6. Read models for balances/clipboard → 7. PWA offline queue + idempotency → 8. Rate limiting (Spring + nginx config).

**Cross-component dependencies:**

- **JWT claims** must carry enough for authorization (**subject** = user id) without needing DB on every read **unless** you choose to add optional session versioning later.
- **Materialized balances** mean **every** expense mutation path must call **one** internal “recompute snapshot” routine — no bypass via “admin scripts.”
- **Idempotency keys** must be stored or deduplicated server-side for the **offline retry** story to be safe.
- **nginx + Spring** limits must be **tuned together** so legitimate mobile clients are not blocked while **auth** routes stay strict.

## Implementation Patterns & Consistency Rules

### Pattern categories defined

**Critical conflict points addressed:** naming (DB vs JSON vs Java), HTTP shape (paths, errors, dates), project layout (api vs web), transactional ledger + snapshot, auth headers/cookies, logging, tests location, minimal-client-fetch pattern, **layering (controller → service → repository) with dedicated `dto**`.

### Naming patterns

**Database (PostgreSQL + Flyway)**

- **Tables:** plural `**snake_case**`, e.g. `users`, `groups`, `group_members`, `expenses`, `expense_participants`, `balance_snapshots`, `refresh_tokens`, `idempotency_keys`.
- **Columns:** `**snake_case**`, e.g. `user_id`, `created_at`, `group_id`.
- **Primary keys:** prefer `**uuid**` columns named `id` unless a natural composite key is unavoidable.
- **Foreign keys:** column `**{referenced_table_singular}_id**` (e.g. `group_id`) referencing `groups(id)`.
- **Indexes:** `idx_{table}_{columns}` e.g. `idx_expenses_group_id_created_at`.
- **Flyway files:** `V{version}__{description}.sql` (single increasing version sequence; no duplicate versions).

**REST API**

- **Base path:** `/api/v1` for all versioned JSON (adjust only if gateway strips prefix — document in deployment).
- **Resources:** **plural** nouns: `/groups`, `/groups/{groupId}/expenses`, `/groups/{groupId}/members`; auth paths **must match** the single canonical list in `docs/user-identification.md` and README (for `/register`, `/refresh` naming).
- **Path params:** use `**{groupId}**` style **lowerCamelCase** in path templates.
- **Query params:** **camelCase** (`pageSize`, `cursor`).
- **Headers:** standard names per RFC (`Authorization`, `Idempotency-Key`); avoid ad-hoc `X-` headers unless necessary.

**Java code**

- **Packages:** reverse-DNS under `com.pagamepobre...`, **lowercase** segments (`controller`, `service`, `repository`, `model`, `**dto**`, `config`).
- **Classes:** **PascalCase**; methods/fields: **camelCase**.
- `**model`:** immutable **domain records/types** (e.g. `User`, `Group`, `Expense`, `BalanceSnapshot`) — **no** JPA annotations; DB column mapping happens only in `**repository**` via SQL + `RowMapper` (or equivalent).

**TypeScript / React**

- **Components:** **PascalCase** file + export (`ExpenseList.tsx`).
- **Hooks:** `**use` + domain** (`useGroupBalances`).
- **Functions/variables:** **camelCase**; **constants:** `**SCREAMING_SNAKE**` only for true constants.
- **CSS modules (if used):** `**kebab-case.module.css**`.

### Structure patterns

**Monorepo layout**

- `**/api**` — Spring Boot (Maven `pom.xml`, `src/main/java`, `src/main/resources`, Flyway `src/main/resources/db/migration`)
- `**/web**` — Vite PWA (`src/`, `public/`)
- **Repo root or `/deploy**` — `docker-compose.yml`, `nginx/` templates, container-only helper scripts

**API layering (Spring)**

Strict dependency direction: `**controller` → `service` → `repository` → DB`**. **`model`** is used by **`service`** and **`repository`**; **`dto`** is used at the HTTP boundary only.


| Layer / package  | Responsibility                                                                                                                                                                                                                                                                                                                                                                   |
| ---------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `**dto`**        | All request/response JSON types; **no** persistence framework; validated at controller boundary with Jakarta Validation where applicable.                                                                                                                                                                                                                                        |
| `**controller`** | REST mapping, status codes, `**@Valid` on `dto**`, maps `**dto` ↔ service inputs/outputs**; **must not** call `**repository`** directly or contain business rules.                                                                                                                                                                                                               |
| `**service**`    | Use cases, `**@Transactional**`, authorization orchestration, **balance snapshot recompute** after expense mutations; uses `**repository`** for all SQL and operates on `**model**` domain types — **not** `**dto`** (map at `**controller**` boundary).                                                                                                                         |
| `**repository**` | **JDBC + Spring `NamedParameterJdbcTemplate`** (or `JdbcTemplate`): **explicit SQL** (prefer named parameters), `**RowMapper`** / mapping into `**model**` records; **transactions** started at `**service`** boundary. Returns `**Optional` / lists of `model**` — **never** `**dto`**. **Do not** add **JPA**, **Hibernate**, or **Spring Data JPA** without a deliberate ADR. |
| `**model`**      | **Immutable domain types** (Java `record` or plain classes) representing persisted concepts; **no** ORM annotations — persistence shape is defined only by **Flyway SQL** + **repository** queries.                                                                                                                                                                              |


**Cross-cutting:** `config` (security, rate limiting, Jackson, exception handlers) — not a business layer.

**Web feature folders**

- `web/src/features/{feature}/` — components, hooks, feature-local `api.ts`
- `web/src/app/` — router, Context providers, shell
- `web/src/lib/` — small shared helpers (**in-repo**; avoid dependency creep)

**Tests**

- **API:** `api/src/test/java` (e.g. under `functional/` by feature) — **default:** **functional tests** that hit **HTTP endpoints** end-to-end against a **real PostgreSQL** (dev/Compose DB), including committed writes where needed to verify DB outcomes. Keeps acceptance-style cases centralized instead of scattered. **Exception:** small **unit** or **layer integration** tests only when a full endpoint run does not make sense.
- **Web:** **co-located** `*.test.ts(x)` next to the unit under test (default for this project).

### Format patterns

**JSON field names:** **camelCase** in all request/response bodies.

**Dates/times:** **ISO-8601** in **UTC** (e.g. `2026-04-16T12:34:56.789Z`). **Never** locale-dependent strings in API JSON.

**Booleans:** JSON `true` / `false` only.

**Nulls:** omit optional fields when absent if meaning is “unknown”; use `**null`** only when explicitly “known empty” — document per resource in README where it matters.

**Success body:** resource DTOs directly for simple GETs; paginated lists `**{ items: [...], nextCursor?: string }`** — no generic `{ data: ... }` wrapper unless deliberately adopted everywhere.

**Errors:** appropriate **4xx/5xx**; JSON body always `**{ "code": "STABLE_CODE", "message": "human text", "details": ...optional }`** for non-2xx JSON responses.

**Idempotency:** header `**Idempotency-Key`** on **retry-prone POSTs** (at minimum expense create); server stores key + outcome until TTL.

### Communication patterns

**Events**

- **No** general-purpose domain event bus in v1. **Synchronous** domain work inside the transaction (expense write → snapshot recompute).

**Client fetch (no React Query)**

- `**web/src/lib/http.ts`:** single `fetch` wrapper — attaches **Bearer**, uses `**credentials: 'include'`** only for `**/refresh**`, maps errors to `**ApiError**` with `**code**`.
- **Hooks:** consistent `**{ data, loading, error, reload }`** or discriminated-union state machines across features.
- **Mutations:** after success, `**reload()`** or minimal local patch — never leave balance views stale after mutations.

**Logging (server)**

- **Structured** JSON logs in production: `**correlationId`**, `**userId**` when known, `**path**`, `**status**` — **never** raw passwords or refresh tokens.
- **Levels:** `ERROR` / `WARN` / `INFO` per agreed policy; avoid per-request `INFO` noise in prod.

### Process patterns

**Validation:** Jakarta Validation on `**dto`** at controller; **monetary / split-sum invariants** in `**service`** / domain logic.

**Transactions:** `**@Transactional`** on `**service**` methods that write expenses or snapshots.

**Loading / error UI:** per-route or per-panel loading; map `**code`** → Spanish strings; generic fallback for unknown codes.

**Retries:** GET retries with backoff on network / **429**; POST retries only with stable `**Idempotency-Key`**.

### Enforcement guidelines

**All implementers MUST:**

- Use **Flyway** for schema changes; **no** ORM DDL automation in shared/prod.
- Recompute **balance snapshots** in the **same transaction** as expense writes.
- Use the **canonical error JSON** and **stable `code`** values documented in README and tests.
- Keep **JSON camelCase** and **DB snake_case** with explicit mapping.
- Respect **controller → service → repository**; **no** `**repository`** from `**controller**`.
- Use **JDBC (`NamedParameterJdbcTemplate`)** in `**repository`** for all SQL; **no JPA/Hibernate/Spring Data JPA** unless an ADR reverses this.
- Avoid **new npm dependencies** without story-level justification.
- Run **`api`** and **`web`** containers (**dev and prod** targets) as **non-root** per *Base container images & multi-stage builds* — **non-root** section.

**Verification:** PR review + **API functional (endpoint) tests** for breaking changes.

### Pattern examples

**Good:** `POST /api/v1/groups/{groupId}/expenses` with validated `**dto`**, `**service**` calls `**repository**` (SQL) then recomputes snapshot in **one TX**, `201` + response `**dto`**.

**Anti-patterns:** inconsistent JSON field casing; async “eventual” balance updates; controllers calling `**repository`**; leaking **DB row shapes** or internal `**model`** fields into HTTP JSON without a `**dto**`; scattering SQL outside `**repository**` (e.g. in `**service**` beyond trivial cases — keep SQL in one place per aggregate).

## Project Structure & Boundaries

### Complete project directory structure

```text
pagamepobre/
├── README.md
├── .gitignore
├── .env.example                    # documented vars only; no secrets
├── docker-compose.yml              # db, api, web, optional reverse-proxy
├── deploy/
│   └── nginx/
│       └── api.conf.example        # coarse limits + upstream to api:8080
├── api/
│   ├── pom.xml                     # spring-boot-starter-web, security, jdbc, postgresql, validation, actuator — no JPA
│   ├── Dockerfile
│   └── src/main/java/com/pagamepobre/
│   │   ├── PagamepobreApplication.java
│   │   ├── config/                 # Security, Jackson, rate limit, exception handlers, optional JdbcTemplate beans
│   │   ├── controller/             # REST: auth, groups, expenses, balances, ops
│   │   ├── dto/                    # Request/response JSON types + Jakarta Validation
│   │   ├── service/                # @Transactional use cases; balance recompute; no raw SQL here
│   │   ├── repository/             # JDBC: NamedParameterJdbcTemplate + SQL + RowMapper → model
│   │   └── model/                  # Immutable records / domain types (no ORM)
│   └── src/main/resources/
│       ├── application.yml
│       ├── application-dev.yml
│       └── db/migration/           # Flyway: V1__....sql, V2__....sql
│   └── src/test/java/com/pagamepobre/
│       └── …                       # mirrors main packages; functional endpoint tests + real PostgreSQL (dev/Compose)
├── web/
│   ├── package.json
│   ├── Dockerfile
│   ├── vite.config.ts
│   ├── tsconfig.json
│   ├── index.html
│   ├── public/
│   │   └── icons/                  # PWA icons
│   └── src/
│       ├── main.tsx
│       ├── app/
│       │   ├── routes.tsx
│       │   └── providers.tsx       # React Context (auth bootstrap, etc.)
│       ├── features/
│       │   ├── auth/
│       │   ├── groups/
│       │   ├── expenses/
│       │   └── balances/
│       ├── lib/
│       │   └── http.ts
│       └── locales/
└── .github/workflows/ci.yml        # optional: build/test in Docker
```

*(Adjust `com.pagamepobre` if Initializr uses a different base package.)*

### Architectural boundaries

**API boundaries**

- **External HTTP:** only the `**api*`* service exposes application JSON and cookie rules from `docs/user-identification.md`.
- **Versioning:** `/api/v1/`** is the public contract; document in **README** / `docs/`.
- **Auth boundary:** JWT validation + security filters in `**config`**; refresh cookie handling in `**service**` + `**repository**` (SQL against refresh-token tables).
- **Data boundary:** **Only `repository`** executes SQL via `**NamedParameterJdbcTemplate**`; `**controller**` never touches `**model**` persistence directly (mapping via `**dto**` at the edge).

**Component boundaries (web)**

- **Features** own UI + feature `api.ts` + hooks; depend on `**lib/`** and `**app/**` only for shared concerns.
- **Global client state:** **React Context** in `app/providers.tsx` (e.g. in-memory access token); avoid wide cross-feature coupling.

**Service boundaries**

- `**service`** classes align with use cases (`AuthService`, `GroupService`, `ExpenseService`, …); **one** internal routine for **balance snapshot recompute** invoked from **every** expense mutation path, inside the same `**@Transactional`** boundary as `**repository**` writes.

**Data boundaries**

- **Flyway** owns schema; `**repository`** SQL must match migrated tables; `**model**` types are **not** tied to an ORM — mapping is explicit in `**RowMapper`** (or equivalent).

### Requirements to structure mapping


| FR area       | Primary location                                                                                           |
| ------------- | ---------------------------------------------------------------------------------------------------------- |
| **FR1–FR4**   | `controller` + `service` + `repository` (users, refresh tokens SQL) + `dto` + `config` (security, JWT)     |
| **FR5–FR11**  | `controller` + `service` + `repository` + `dto` + `model` for groups, members, invites                     |
| **FR12–FR16** | same stack; `**service`** triggers snapshot recompute after `**repository**` expense writes                |
| **FR17–FR19** | `service` reads snapshot via `**repository`**; `**dto**` for API responses / clipboard-oriented fields     |
| **FR20**      | `service` + scheduled component under `config` or `service/schedule` + Flyway indexes on lifecycle columns |
| **FR21–FR24** | `web/src/features/*`, `lib/http.ts`, `locales/`, PWA in Vite config                                        |
| **FR25–FR26** | `config` (Spring rate limits), `deploy/nginx`, Actuator in `application.yml`                               |


### Integration points

**Internal**

- **Web → API:** `fetch` to configured API base URL; **Bearer** on API calls; `**credentials: 'include'`** only for `**/refresh**` per identity doc.
- **API → DB:** **Spring JDBC** from `**repository`** only (`NamedParameterJdbcTemplate`).

**External**

- **PostgreSQL** via Compose (e.g. `db:5432`).
- **Optional CAPTCHA** — integrate under `config` + `service` when a story requires it.

**Data flow (expense write)**

`controller` (`dto` in) → `**service`** (invariants + `@Transactional`) → `**repository**` (INSERT/UPDATE expense SQL) → `**service**` snapshot recompute → `**repository**` (UPDATE snapshot SQL) → `**controller**` maps to `**dto` out** — all in **one transaction**.

### File organization patterns

- **Secrets:** env / Docker secrets — not committed.
- **SQL:** production paths only in `**repository`** (plus Flyway); avoid ad-hoc SQL in tests except fixtures.

### Development workflow integration

- **Dev:** `docker compose up` for **db + api + web** (often with a **dev** profile / build target); Maven/npm only **inside** containers.
- **Build:** **multi-stage** **Dockerfiles** for `**api`** (Temurin JDK → Temurin JRE) and `**web**` (Node build → nginx static); **runtime and dev app processes** run **non-root** (see *Non-root execution* under base images).
- **Deploy:** same image build pipeline + optional `deploy/nginx`; provider TBD; add **digest pins** when promoting to prod registry.

## Architecture Validation Results

### Coherence validation

**Decision compatibility:** Stack is consistent: **Spring Boot + JDBC + Flyway + PostgreSQL**, **JWT + DB refresh**, **materialized balances in same TX**, **Spring + nginx rate limits**, **Vite PWA + minimal React deps**, **Docker-only host**. **No JPA** avoids contradicting the JDBC/ORM-free choice. Documented REST errors + idempotency keys align with offline retries.

**Pattern consistency:** **snake_case** DB / **camelCase** JSON, **controller → service → repository**, `**dto`/`model` split**, and **JDBC-only SQL in `repository`** match the documented layering. Naming and error-shape rules support NFR-S6-style uniform failures when paired with service implementation.

**Structure alignment:** Repo tree places Flyway, JDBC repositories, and services so **snapshot recompute** and **migrations** stay co-located with the API; web features map to FR areas.

### Requirements coverage

**FRs (26):** Identity, groups, ledger, settlement, lifecycle, mobile/PWA/i18n, offline intent, rate limits, and aggregate ops are all mapped to **controller/service/repository/web/config/deploy** in the structure section. **Invite token wire format**, **edit/delete rules for expenses**, **member removal**, and **CAPTCHA** remain **story/ADR detail** (flagged in PRD) — not gaps in stack choice.

**NFRs:** Security (TLS, cookies, hashing, rate limits), performance targets, accessibility intent, data retention (30-day + purge job), and privacy/observability posture are supported by the decisions; **quantitative perf** still depends on implementation tuning.

### Implementation readiness

**Strengths:** Clear **ORM-free** persistence rule, **transactional snapshot** rule, **Docker-only** dev, **explicit layering**, **minimal client deps**, **dual rate-limit** story.

**Gaps / follow-ups (non-blocking):** Pin **Spring Boot / Java (25) / Node** versions at codegen time; define **exact snapshot table shape** and **locking strategy** in first persistence story; document **nginx + Spring limit** tuning in deploy story.

### Validation issues addressed

- Prior **JPA vs JDBC** confusion resolved in-doc: **JDBC + explicit SQL** only.

### Architecture completeness checklist

- Project context analyzed
- Starters and Docker-only host
- Core decisions (data, auth, API, frontend, infra)
- Implementation patterns
- Project structure & FR mapping

### Readiness assessment

**Overall status:** **READY FOR IMPLEMENTATION** (with expected story-level DDL/SQL detail to follow).

**Confidence:** **High** for consistency between agents; **medium** on edge cases until **SQL + tests** exist for ledger/snapshot.

**Key strengths:** ORM-free clarity, strict boundaries, PRD-aligned auth model, PWA/offline hooks.

**Future enhancement:** Optional **Spring Data JDBC** only if you ever want a thin mapper — currently **out of scope** per ADR-free JDBC rule.

### Implementation handoff

- Implementers follow `**architecture.md`** together with `**prd.md**` and `**docs/user-identification.md**`.
- **First implementation priority:** repo skeleton per tree — **Compose + Dockerfiles + Flyway V1 + JDBC `repository`** stubs for users/refresh, then `**/register**` and `**/refresh**`.

