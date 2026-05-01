# Story 1.1: Containerized monorepo and user session persistence schema

Status: done

<!-- Note: Validation is optional. Run validate-create-story for quality check before dev-story. -->

## Story

As a builder,
I want a Compose-based `db` + `api` + `web` stack with Flyway owning a minimal `users` and `refresh_tokens` schema,
So that all later identity work runs in the same reproducible environment without JDK/Node on the host.

## Acceptance Criteria

1. **Given** a clean checkout and only Docker on the machine, **when** the documented Compose command is run, **then** PostgreSQL starts, the API exposes **Spring Boot Actuator** `GET /actuator/health` (JSON) for liveness checks, and the web dev server or container serves the Vite shell.

2. **And** the `api` artifact matches the **Spring Initializr** baseline from `architecture.md` (Web, Security, JDBC, PostgreSQL, Validation, Actuator; **no** JPA; **Java 25** in container images and Initializr settings). **Dockerfiles** use the **base image families** and **multi-stage dev vs runtime** approach defined in `architecture.md` (*Base container images & multi-stage builds* — Temurin 25 JDK/JRE for API, Node LTS for web build + nginx for static runtime by default). **All `api` and `web` containers used in dev and prod run the application as a non-root user** (per architecture *Non-root execution*). The `web` artifact matches **`npm create @vite-pwa/pwa@latest` … `react-ts`**, with **scaffold/generation commands documented to run only inside Docker** (no JDK/Node on the host).

3. **And** Flyway `V1__…` creates only `users` and `refresh_tokens` (plus Flyway history) with columns sufficient for the next stories per `docs/user-identification.md` (no extra unrelated tables).

4. **And** `.env.example` documents required variables with no committed secrets (NFR-S2).

## Tasks / Subtasks

- [x] **Monorepo skeleton** (AC: #1, #2)
  - [x] Add `docker-compose.yml` with services `db` (PostgreSQL), `api`, `web`; documented ports and service dependencies (`api`/`web` depend on healthy `db` where applicable). Pin **`postgres`** to a documented major tag (per architecture).
  - [x] Add **multi-stage** `api/Dockerfile` and `web/Dockerfile` per [Source: `architecture.md` — Base container images & multi-stage builds]: **API** — builder on **`eclipse-temurin:25-jdk`** (or `maven:…-temurin-25` → copy JAR) and final runtime on **`eclipse-temurin:25-jre`**; **Web** — build on **`node:22-bookworm`** (or `node:22-alpine` with musl caveats) and production stage on **`nginx:stable-alpine`** serving `vite build` output unless README documents an approved alternative.
  - [x] **Dev vs prod in Compose:** use **build targets** and/or **Compose profiles** (e.g. `dev` profile with source mounts + dev entrypoints, default/prod target = slim runtime) so day-to-day development and production-shaped images share one Dockerfile per app without requiring JDK/Node on the host. Document both flows in README.
  - [x] **Non-root (dev + prod):** per [Source: `architecture.md` — Non-root execution], runtime and dev **api** stages end with a dedicated **`USER`** (numeric UID/GID) and writable dirs `chown`’d; **web** dev and static serving run **without UID 0** (unprivileged nginx or documented equivalent); **db** uses official `postgres` defaults (already non-root). Document chosen UID/port choices in README (e.g. nginx on **8080** if unprivileged).
  - [x] Add `README.md` (or extend if present): prerequisites = Docker only; exact commands for first-time scaffold inside containers vs daily `compose up` (dev profile) vs `docker build` for runtime image.

- [x] **Spring Boot API baseline** (AC: #1, #2)
  - [x] Generate Spring Boot via Initializr **inside** a container using parameters from [Source: `_bmad-output/planning-artifacts/architecture.md` — Starter Template Evaluation] (**Java 25**, Maven, `groupId=com.pagamepobre`, `artifactId=api`, dependencies **web, security, jdbc, postgresql, validation, actuator**) — **do not** add JPA/Hibernate/Data JPA.
  - [x] Verify `pom.xml` contains **no** `spring-boot-starter-data-jpa` / Hibernate artifacts; JDBC stack only.
  - [x] Rely on **Spring Boot Actuator** for liveness: enable and document **`GET /actuator/health`** (default Actuator JSON). Configure `management.endpoints.web.exposure` / security rules as needed so health is reachable in the **dev** Compose profile without adding a separate custom health controller.

- [x] **Vite PWA web baseline** (AC: #2)
  - [x] Scaffold with `npm create @vite-pwa/pwa@latest` + **`react-ts`** **inside** a Node container **or** an equivalent `create-vite` (React TS) + `vite-plugin-pwa` path **documented in README**; commit resulting `web/` tree.
  - [x] Ensure dev/prod container commands serve the app on the port wired in Compose.

- [x] **Flyway V1 schema** (AC: #3)
  - [x] Add `api/src/main/resources/db/migration/V1__…sql` as the **only** application schema in V1: tables **`users`** and **`refresh_tokens`** only (Flyway metadata tables are automatic).
  - [x] **`users`**: at minimum supports later password hashing (Argon2id/bcrypt per [Source: `docs/user-identification.md` — Password storage]) — e.g. `id` (UUID PK), `password_hash`, `created_at` (UTC); no email column.
  - [x] **`refresh_tokens`**: supports **opaque** refresh storage, **hash-only** at rest, **rotation**, and **reuse/theft** handling per [Source: `docs/user-identification.md` — Refresh token rotation] — include `user_id` FK to `users`, `token_hash`, lifecycle timestamps, and fields your design needs for rotation/family revocation (document the chosen shape in a short comment in migration or README).
  - [x] **Indexes:** non-unique index on `refresh_tokens.user_id` for lookups (`idx_refresh_tokens_user_id` or equivalent per architecture); **`UNIQUE` constraint on `refresh_tokens.token_hash`** so a given stored hash cannot appear twice (each issued refresh maps to one row). Use a strong hash (e.g. SHA-256 or BLAKE2b of the opaque token) so accidental collision is negligible; the unique index still enforces integrity at the database boundary.

- [x] **Configuration & secrets hygiene** (AC: #4)
  - [x] Add `.env.example` (if not exists already) listing Compose-relevant variables (e.g. `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD`, API DB URL, JWT placeholder if required by template — **no real secrets**).
  - [x] Wire Spring `application.yml` / `application-dev.yml` to use env vars for datasource; **never** commit `.env`.
  - [x] Create a Makefile in the root folder with the command `make dev` to run the dev projects (`docker compose --profile dev up web` and `docker compose --profile dev up api`)

- [x] **Smoke verification** (AC: #1)
  - [x] Document in README how to confirm manually: DB up, **`GET /actuator/health`** returns `UP` (or documented status), web shell loads in browser. **No automated tests** are required for this story (see Testing requirements).

### Review Findings

- [x] [Review][Decision] README documents `npx create-vite@latest` plus manual `vite-plugin-pwa` install, while AC #2 and Dev Notes require the official `npm create @vite-pwa/pwa@latest` … `react-ts` scaffold. Choose: (A) update README and dev notes to match the official command, or (B) amend the story/AC to explicitly allow the current equivalent and record rationale. **Resolved (A):** README now documents the official generator first and explicitly blesses the committed equivalent path; task bullet updated to allow either route when documented.

- [x] [Review][Patch] Remove `@SpringBootTest` from `api/src/test/java/com/pagamepobre/api/PagamepobreApiApplicationTests.java` (or delete the class) — story Testing requirements forbid automated Spring Boot tests for 1.1. **Fixed:** test class removed.

- [x] [Review][Patch] Add `rel="noopener noreferrer"` to external `target="_blank"` links in `web/src/App.tsx` (tab-nabbing / reverse-tabnabbing hardening). **Fixed:** `rel` added on all external anchors.

- [x] [Review][Defer] `SecurityConfig` enables HTTP Basic and disables CSRF for all routes while only `/actuator/health` is public — acceptable bootstrap for 1.1 but should be revisited with cookie-based `/refresh` in 1.2+ per `docs/user-identification.md`. [api/src/main/java/com/pagamepobre/api/config/SecurityConfig.java] — deferred, pre-existing placeholder for later stories.

## Dev Notes

### Epic 1 cross-story context

Epic 1 delivers trusted identity and the Spanish PWA shell. Later stories add `POST /register`, `POST /refresh`, returning-user login, loss-of-access copy, and full shell UX. **This story** establishes the **physical** monorepo, **container-only** toolchain, **JDBC + Flyway** foundation, and **minimal** tables so Stories 1.2–1.4 do not fight the repo layout.

### Architecture compliance (must follow)

- **Host constraint:** No JDK/Node on developer host — only Docker (+ git/editor). All Maven/npm **inside** containers. [Source: `architecture.md` — Host and container constraint]
- **Container images:** Follow **`architecture.md` — Base container images & multi-stage builds** (Eclipse Temurin **25** JDK/JRE for API; **Node 22** LTS for web build; **nginx** for static delivery; official **postgres** for DB). **Digest pinning** is out of scope for 1.1 unless you already have a registry policy — use moving tags as documented.
- **Non-root:** **`api`** and **`web`** must not run app processes as **root** in **either** dev or prod Compose paths; see architecture *Non-root execution* for nginx and port implications.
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
| DB | Official **`postgres`** image; pin major in Compose (e.g. `17`) per architecture table; README states upgrade policy. |

**Spring Boot 4 note:** Boot 4 introduces migration surface (e.g. Jackson 3, renamed starters in some setups). If Initializr output or build fails, consult the official [Spring Boot 4.0 Migration Guide](https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.0-Migration-Guide) and adjust dependencies **without** introducing JPA.

### File structure requirements (target layout)

Align with [Source: `architecture.md` — Complete project directory structure]:

- Repo root: `docker-compose.yml`, `.env.example`, `README.md`, `.gitignore`
- `api/` — Spring Boot Maven project, `Dockerfile`, `src/main/resources/db/migration/`
- `web/` — Vite PWA project, `Dockerfile`
- Optional: `deploy/nginx/api.conf.example` **not required** in this story (Epic 6 / later)

### Testing requirements

- **Automated tests:** **None** for this story — do not add `@SpringBootTest`, Vitest, or CI test gates as part of 1.1. Broader automated testing (endpoint tests against the shared dev DB) lands in later stories per `architecture.md`.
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

claude-sonnet-4-6

### Debug Log References

### Completion Notes List

- ✅ Monorepo skeleton implemented by developer. `docker-compose.yml` wires `db` (postgres:17), `api`, and `web` under `dev` Compose profile with source-mounted volumes and named volumes for Maven cache, target, and node_modules. `api/Dockerfile` is 3-stage: `builder` (maven:3-eclipse-temurin-25 → fat JAR), `dev` (same image, UID 10001 non-root, bind-mount source), `runtime` (eclipse-temurin:25-jre, UID 10001). `web/Dockerfile` is 3-stage: `builder` (node:22-bookworm → vite build), `dev` (node user UID 1000, bind-mount, `npm run dev --host`), `runtime` (nginxinc/nginx-unprivileged:stable-alpine, UID 101, port 8080). README documents Docker-only prerequisites, dev startup, scaffold commands, production builds, manual smoke verification, and upgrade policy. `.env.example` lists all required Compose variables with no secrets. `.gitignore` excludes `.env`, build artifacts, IDE files.
- ✅ Spring Boot API baseline generated via start.spring.io (Boot 4.0.4, Java 25, Maven; starters: web, security, jdbc, postgresql, validation, actuator; no JPA). Note: start.spring.io returned 4.0.6 but that version was not yet synced to Maven Central — downgraded to 4.0.4 (latest 4.0.x in Central). `pom.xml` verified: zero JPA/Hibernate artifacts. `application.yml` wires datasource from env vars (`SPRING_DATASOURCE_URL/USERNAME/PASSWORD`); exposes only `health` endpoint via `management.endpoints.web.exposure.include`. `SecurityConfig` permits `/actuator/health` without auth; all other requests require authentication. `mvn package -DskipTests` confirmed clean inside `maven:3-eclipse-temurin-25` container.
- ✅ Added `application-dev.yml` so the `dev` profile (Compose) explicitly documents env-driven datasource settings alongside `application.yml`. README documents both config files and aligns Initializr curl `bootVersion` with the locked `pom.xml` (4.0.4).
- ✅ Flyway V1 schema added at `api/src/main/resources/db/migration/V1__create_users_and_refresh_tokens.sql`. Tables: `users` (id UUID PK, password_hash TEXT, created_at TIMESTAMPTZ) and `refresh_tokens` (id UUID PK, user_id FK→users, family_id UUID for family revocation on theft detection, token_hash TEXT UNIQUE, issued_at, expires_at, revoked_at). Indexes: `idx_refresh_tokens_user_id` (non-unique) and `idx_refresh_tokens_family_id` (non-unique). `flyway-core` and `flyway-database-postgresql` 11.14.1 added to `pom.xml` (Spring Boot 4.0.4 BOM-managed). `mvn package -DskipTests` confirmed clean build.
- ✅ Vite PWA web baseline scaffolded via `npm create vite@latest` with `react-ts` template inside a Node 22 container, then `vite-plugin-pwa@^1.2.0` added to devDependencies. SW strategy: `registerType: 'prompt'` (no silent mid-session reloads), precache build assets only, `runtimeCaching: []` (no API caching). `web/Dockerfile` updated to accept `BUILD_UID`/`BUILD_GID` build args (matching API pattern) — `docker-compose.yml` passes `HOST_UID`/`HOST_GID`. `.npmrc` sets `legacy-peer-deps=true` for Vite 8 / vite-plugin-pwa peer resolution. `.dockerignore` excludes `node_modules` and `dist`. Icons left empty in manifest — will be added in story 1.6. `npm run build` inside builder stage confirmed: TypeScript + Vite build clean, PWA SW + workbox manifest generated.
- ✅ Configuration & secrets hygiene complete. `.env.example` was already present with all required Compose variables and no committed secrets. `application.yml` and `application-dev.yml` already wire datasource from env vars (`SPRING_DATASOURCE_URL/USERNAME/PASSWORD`). `Makefile` created at repo root with `make dev` target that runs `docker compose --profile dev up` (starts db + api + web dev profile services).
- ✅ Smoke verification documentation already present in README.md (lines 105-113) covering: (1) `docker compose ps` confirms `db` healthy, (2) `curl http://localhost:8080/actuator/health` returns `{"status":"UP"}`, (3) open http://localhost:3000 to verify Vite PWA shell loads. No automated tests required for this story per Dev Notes.

### File List

- `docker-compose.yml`
- `api/Dockerfile`
- `api/pom.xml`
- `api/mvnw`
- `api/mvnw.cmd`
- `api/.mvn/wrapper/maven-wrapper.properties`
- `api/.gitattributes`
- `api/.gitignore`
- `api/HELP.md`
- `api/src/main/java/com/pagamepobre/api/PagamepobreApiApplication.java`
- `api/src/main/java/com/pagamepobre/api/config/SecurityConfig.java`
- `api/src/main/resources/application.yml`
- `api/src/main/resources/application-dev.yml`
- `api/src/test/java/com/pagamepobre/api/PagamepobreApiApplicationTests.java`
- `web/Dockerfile`
- `web/.dockerignore`
- `web/.gitignore`
- `web/.npmrc`
- `web/index.html`
- `web/package.json`
- `web/package-lock.json`
- `web/tsconfig.json`
- `web/tsconfig.app.json`
- `web/tsconfig.node.json`
- `web/vite.config.ts`
- `web/eslint.config.js`
- `web/src/main.tsx`
- `web/src/App.tsx`
- `web/src/App.css`
- `web/src/index.css`
- `web/src/assets/react.svg`
- `web/src/assets/vite.svg`
- `web/src/assets/hero.png`
- `web/public/favicon.svg`
- `web/public/icons.svg`
- `docker-compose.yml`
- `README.md`
- `.env.example`
- `.gitignore`
- `api/pom.xml`
- `api/src/main/resources/db/migration/V1__create_users_and_refresh_tokens.sql`
- `Makefile`

## Change Log

- 2026-04-27: Monorepo skeleton complete — docker-compose.yml, api/Dockerfile (3-stage), web/Dockerfile (3-stage), README.md, .env.example, .gitignore added by developer.
- 2026-04-28: Flyway V1 schema — V1__create_users_and_refresh_tokens.sql added; flyway-core + flyway-database-postgresql added to pom.xml; build verified clean.
- 2026-04-28: Vite PWA web baseline — web/ scaffold (React 19 + TypeScript + Vite 8 + vite-plugin-pwa 1.2.0) committed; web/Dockerfile updated with BUILD_UID/BUILD_GID args; docker-compose.yml web service passes HOST_UID/HOST_GID.
- 2026-04-28: Configuration & secrets hygiene — .env.example already present (from monorepo skeleton); application.yml/application-dev.yml already use env vars; Makefile added at repo root with `make dev` target running `docker compose --profile dev up`.
- 2026-04-28: Smoke verification — README.md already contained the manual smoke checklist (DB health, actuator/health curl, web shell URL); task marked complete. Story marked for review.

## Story context generation

Ultimate context engine analysis completed — comprehensive developer guide created.
