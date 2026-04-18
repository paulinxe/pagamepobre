# Story 1.1: Containerized monorepo and user session persistence schema

Status: ready-for-dev

<!-- Note: Validation is optional. Run validate-create-story for quality check before dev-story. -->

## Story

As a builder,
I want a Compose-based `db` + `api` + `web` stack with Flyway owning a minimal `users` and `refresh_tokens` schema,
So that all later identity work runs in the same reproducible environment without JDK/Node on the host.

## Acceptance Criteria

1. **Given** a clean checkout and only Docker on the machine, **when** the documented Compose command is run, **then** PostgreSQL starts, the API exposes **Spring Boot Actuator** `GET /actuator/health` (JSON) for liveness checks, and the web dev server or container serves the Vite shell.

2. **And** the `api` artifact matches the **Spring Initializr** baseline from `architecture.md` (Web, Security, JDBC, PostgreSQL, Validation, Actuator; **no** JPA; **Java 25** in container images and Initializr settings). The `web` artifact matches **`npm create @vite-pwa/pwa@latest` … `react-ts`**, with **scaffold/generation commands documented to run only inside Docker** (no JDK/Node on the host).

3. **And** Flyway `V1__…` creates only `users` and `refresh_tokens` (plus Flyway history) with columns sufficient for the next stories per `docs/user-identification.md` (no extra unrelated tables).

4. **And** `.env.example` documents required variables with no committed secrets (NFR-S2).

## Tasks / Subtasks

- [ ] **Monorepo skeleton** (AC: #1, #2)
  - [ ] Add `docker-compose.yml` with services `db` (PostgreSQL), `api`, `web`; documented ports and service dependencies (`api`/`web` depend on healthy `db` where applicable).
  - [ ] Add multi-stage `api/Dockerfile` and `web/Dockerfile` so **Maven and npm run only in containers**; README documents one-command bring-up.
  - [ ] Add `README.md` (or extend if present): prerequisites = Docker only; exact commands for first-time scaffold inside containers vs daily `compose up`.

- [ ] **Spring Boot API baseline** (AC: #1, #2)
  - [ ] Generate Spring Boot via Initializr **inside** a container using parameters from [Source: `_bmad-output/planning-artifacts/architecture.md` — Starter Template Evaluation] (**Java 25**, Maven, `groupId=com.pagamepobre`, `artifactId=api`, dependencies **web, security, jdbc, postgresql, validation, actuator**) — **do not** add JPA/Hibernate/Data JPA.
  - [ ] Verify `pom.xml` contains **no** `spring-boot-starter-data-jpa` / Hibernate artifacts; JDBC stack only.
  - [ ] Rely on **Spring Boot Actuator** for liveness: enable and document **`GET /actuator/health`** (default Actuator JSON). Configure `management.endpoints.web.exposure` / security rules as needed so health is reachable in the **dev** Compose profile without adding a separate custom health controller.

- [ ] **Vite PWA web baseline** (AC: #2)
  - [ ] Scaffold with `npm create @vite-pwa/pwa@latest` + **`react-ts`** **inside** a Node container; commit resulting `web/` tree.
  - [ ] Ensure dev/prod container commands serve the app on the port wired in Compose.

- [ ] **Flyway V1 schema** (AC: #3)
  - [ ] Add `api/src/main/resources/db/migration/V1__…sql` as the **only** application schema in V1: tables **`users`** and **`refresh_tokens`** only (Flyway metadata tables are automatic).
  - [ ] **`users`**: at minimum supports later password hashing (Argon2id/bcrypt per [Source: `docs/user-identification.md` — Password storage]) — e.g. `id` (UUID PK), `password_hash`, `created_at` (UTC); no email column.
  - [ ] **`refresh_tokens`**: supports **opaque** refresh storage, **hash-only** at rest, **rotation**, and **reuse/theft** handling per [Source: `docs/user-identification.md` — Refresh token rotation] — include `user_id` FK to `users`, `token_hash`, lifecycle timestamps, and fields your design needs for rotation/family revocation (document the chosen shape in a short comment in migration or README).
  - [ ] **Indexes:** non-unique index on `refresh_tokens.user_id` for lookups (`idx_refresh_tokens_user_id` or equivalent per architecture); **`UNIQUE` constraint on `refresh_tokens.token_hash`** so a given stored hash cannot appear twice (each issued refresh maps to one row). Use a strong hash (e.g. SHA-256 or BLAKE2b of the opaque token) so accidental collision is negligible; the unique index still enforces integrity at the database boundary.

- [ ] **Configuration & secrets hygiene** (AC: #4)
  - [ ] Add `.env.example` listing Compose-relevant variables (e.g. `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD`, API DB URL, JWT placeholder if required by template — **no real secrets**).
  - [ ] Wire Spring `application.yml` / `application-dev.yml` to use env vars for datasource; **never** commit `.env`.

- [ ] **Smoke verification** (AC: #1)
  - [ ] Document in README how to confirm manually: DB up, **`GET /actuator/health`** returns `UP` (or documented status), web shell loads in browser. **No automated tests** are required for this story (see Testing requirements).

## Dev Notes

### Epic 1 cross-story context

Epic 1 delivers trusted identity and the Spanish PWA shell. Later stories add `POST /register`, `POST /refresh`, returning-user login, loss-of-access copy, and full shell UX. **This story** establishes the **physical** monorepo, **container-only** toolchain, **JDBC + Flyway** foundation, and **minimal** tables so Stories 1.2–1.4 do not fight the repo layout.

### Architecture compliance (must follow)

- **Host constraint:** No JDK/Node on developer host — only Docker (+ git/editor). All Maven/npm **inside** containers. [Source: `architecture.md` — Host and container constraint]
- **Persistence:** Flyway is the **sole** schema authority; **JDBC** via `NamedParameterJdbcTemplate` in `repository` only — **no JPA/Hibernate**. This story may add **empty** `repository`/`model` packages or stubs only if needed for compilation; **no business logic** required for liveness — use **Actuator** `health` plus manual verification.
- **Layering:** When adding controllers/services/repositories: strict `controller` → `service` → `repository` — controllers **must not** query JDBC directly. [Source: `architecture.md` — API layering]
- **Naming:** DB `snake_case` plural tables; migration files `V{version}__description.sql` with **no duplicate versions**. [Source: `architecture.md` — Naming patterns]
- **API prefix:** Future REST lives under `/api/v1`. **Liveness** for this story is **`/actuator/health`** only (document exposure/security for dev); do not add a parallel custom health JSON controller unless Actuator proves insufficient.
- **Security posture:** Do not log secrets; prepare for HttpOnly refresh cookies and Bearer access in later stories per [Source: `docs/user-identification.md` — Session transport].

### Library and framework requirements

| Area | Requirement |
|------|----------------|
| Backend | Spring Boot **4.0.x** on **Java 25** (LTS target for this repo), Maven; starters Web, Security, JDBC, PostgreSQL, Validation, Actuator — **ORM-free**. Re-check Initializr `javaVersion` / toolchain against [start.spring.io](https://start.spring.io/) when generating (Java 25 must be selectable for the chosen Boot line). |
| Frontend | Vite + **vite-plugin-pwa** + React + TypeScript from `npm create @vite-pwa/pwa@latest` with `--template react-ts`. |
| DB | PostgreSQL version pinned in Compose with a note in README (exact major acceptable per team choice; prefer LTS-aligned image tags). |

**Spring Boot 4 note:** Boot 4 introduces migration surface (e.g. Jackson 3, renamed starters in some setups). If Initializr output or build fails, consult the official [Spring Boot 4.0 Migration Guide](https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.0-Migration-Guide) and adjust dependencies **without** introducing JPA.

### File structure requirements (target layout)

Align with [Source: `architecture.md` — Complete project directory structure]:

- Repo root: `docker-compose.yml`, `.env.example`, `README.md`, `.gitignore`
- `api/` — Spring Boot Maven project, `Dockerfile`, `src/main/resources/db/migration/`
- `web/` — Vite PWA project, `Dockerfile`
- Optional: `deploy/nginx/api.conf.example` **not required** in this story (Epic 6 / later)

### Testing requirements

- **Automated tests:** **None** for this story — do not add `@SpringBootTest`, Testcontainers, Vitest, or CI test gates as part of 1.1. Broader automated testing remains in line with `architecture.md` for later stories.
- **Manual verification (required):** Confirm locally (or in dev containers) that PostgreSQL is up, **`GET /actuator/health`** responds successfully for the API service, and the PWA shell is reachable in the browser per README. Record any manual checklist you used in the PR or dev notes if helpful.

### Previous story intelligence

**None** — this is the first story in Epic 1.

### Git intelligence

No git history was available in the workspace at story creation; establish commit hygiene from this story (conventional messages, keep `.env` untracked).

### Latest technical information

- **Spring Boot 4.0.x** is the targeted line (2026); requires a **Java version supported by that Boot release** — this story standardizes on **Java 25**; confirm the chosen Boot patch level lists Java 25 in its compatibility notes before locking `pom.xml` / Docker base image. [Spring Boot 4.0 release notes](https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.0-Release-Notes)
- **Vite PWA:** use the official `@vite-pwa/pwa` scaffold so service worker and manifest wiring stay template-aligned for later offline work (Epic 6).

### Project context reference

No `project-context.md` was present in the repository at story generation time.

## Dev Agent Record

### Agent Model Used

Unspecified — fill when implementing.

### Debug Log References

### Completion Notes List

### File List

## Story context generation

Ultimate context engine analysis completed — comprehensive developer guide created.
