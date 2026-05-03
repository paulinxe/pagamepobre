# Story 2.1-api: Create a named group — API (`POST` / `GET` groups)

Status: done

## Story

As an API service,
I want to persist named groups and membership for the authenticated creator,
So that clients can create a shared ledger space and fetch group metadata with correct authorization (FR5; backend for **2.1-web**).

## Split note

- **This file** owns **Flyway, models, repository, service, controller, README API notes, and API functional (endpoint) tests** for `**POST /api/v1/groups`** and `**GET /api/v1/groups/{groupId}`**.
- **PWA** (create form, group hub shell, routes, Spanish locales, README web verification) lives in `**2-1-web-create-a-named-group.md`**.
- **Order:** Ship **2.1-api** first, then **2.1-web** (web depends on stable contract and behavior).

## Acceptance Criteria

1. **Given** a valid Bearer access token,
  **When** I `POST /api/v1/groups` with `{ "name": "<valid name>", "displayName": "<creator display name>" }`,
   **Then** the API returns `201 Created` with `{ "id": "<uuid>", "name": "<trimmed name>", "createdAt": "<ISO-8601 UTC>" }`, persists a `groups` row, and inserts the authenticated user in `group_members` with `status = "approved"` and the provided `displayName`.
2. **And** group name validation rules (**server**; client mirrors in 2.1-web) are:
  - Trim whitespace before validation and before persisting
  - Trimmed length: **2–50 characters**
  - Allowed characters: any printable Unicode (letters, digits, spaces, punctuation — this covers Spanish ñ/accents naturally)
  - Invalid name returns `400` with `{ "code": "VALIDATION_ERROR", "message": "...", "details": [{...}] }`
  - These limits are documented in **README** (product decision, do not deviate)
3. **And** missing or expired Bearer token returns `401` with `{ "code": "UNAUTHORIZED", "message": "..." }`.
4. **And** `POST /api/v1/groups` participates in rate limiting (write-operation policy; if rate-limit infrastructure is not yet implemented, add a `// TODO(story-6.2): rate limit` comment at the endpoint).
5. **And** the endpoint is documented in README: request schema (name, constraints), `201` response with group DTO, `400` VALIDATION_ERROR, `401` UNAUTHORIZED.
6. **And** `GET /api/v1/groups/:id` exists and returns:
  - `200` + `{ "id", "name", "createdAt" }` when the requester is an approved member
  - `404` (not `403`) when the requester is authenticated but not a member — prevents group-id enumeration
  - `401` when unauthenticated
  - `404` only when the group does not exist AND the requester is a member (or for creator verifying their own group)

## Tasks / Subtasks

- [x] **Flyway: V2__create_groups_and_members.sql** (AC: #1)
  - [x] Create `groups` table (see Schema section in Dev Notes)
  - [x] Create `group_members` table (see Schema section in Dev Notes)
  - [x] Add index `idx_group_members_user_id` on `group_members(user_id)` — Story 2.2 needs it for `GET /groups`
  - [x] Add index `idx_group_members_group_id` on `group_members(group_id)` — Story 2.5/2.6 needs it
- [x] **API models** (AC: #1)
  - [x] `model/Group.java` (Java record): `UUID id`, `String name`, `Instant createdAt`
  - [x] `model/GroupMember.java` (Java record): `UUID id`, `UUID groupId`, `UUID userId`, `String status`, `String displayName`, `Instant joinedAt`
- [x] **API repository** (AC: #1, #6)
  - [x] `repository/GroupRepository.java`:
    - [x] `create(Group group) → void` — `INSERT INTO groups ... RETURNING id, name, created_at`
    - [x] `addMember(GroupMember member) → void`
    - [x] `findById(UUID groupId) → Optional<Group>`
    - [x] `isMember(UUID groupId, UUID userId) → boolean` — used by authorization check in AC#6
- [x] **API service** (AC: #1, #2, #6)
  - [x] `service/CreateGroup.java`:
    - [x] `create(CreateGroupRequest request, UUID creatorUserId) → GroupResponse` — `@Transactional`: trim name, validate length as secondary guard, build `Group` and `GroupMember` records, call `groupRepository.create(group)` and `groupRepository.addMember(member)` in same TX
  - [x] `service/GetGroup.java`:
    - [x] `get(UUID groupId, UUID requesterId) → GroupResponse` — checks membership, throws `AccessDeniedException` if not member, `NotFoundException` if not found
- [x] **API DTOs** (AC: #1, #2, #5)
  - [x] `dto/CreateGroupRequest.java`: `@NotBlank`, `@Size(min = 2, max = 50)` on `name` field; `@NotBlank`, `@Size(min = 2, max = 50)` on `displayName` field (the creator's own display name in the group)
  - [x] `dto/GroupResponse.java`: `String id` (UUID as string), `String name`, `String createdAt` (ISO-8601)
- [x] **API controller** (AC: #1, #3, #4, #5, #6)
  - [x] `controller/GroupController.java`:
    - [x] `POST /api/v1/groups` — `@Valid @RequestBody CreateGroupRequest`, resolve `userId` from the **JWT subject** (`SecurityContextHolder.getContext().getAuthentication().getName()` → `UUID.fromString`, as set by the JWT filter in Epic 1) — **never** from the request body — then call `createGroup.execute(request, userId)`, return `ResponseEntity.status(201).body(...)`
    - [x] `GET /api/v1/groups/{groupId}` — resolve `requesterId` from the JWT subject the same way, call `getGroup.execute(groupId, requesterId)`, return `200 GroupResponse` or mapped error
- [x] **API exception handler — verify existing** (AC: #2, #3)
  - [x] Check `config/GlobalExceptionHandler.java` from Epic 1 already handles:
    - [x] `MethodArgumentNotValidException` → `400 VALIDATION_ERROR` with field details array
    - [x] Auth failures → `401 UNAUTHORIZED`
    - [x] If `AccessDeniedException` not yet mapped → add `403 FORBIDDEN` case
    - [x] If `NotFoundException` (custom) not yet mapped → add `404 NOT_FOUND` case
  - [x] **Do not** create a duplicate exception handler class
- [x] **API README** (AC: #5)
  - [x] Document `POST /api/v1/groups` and `GET /api/v1/groups/{groupId}`
- [x] **README** (AC: #2)
  - [x] Document name constraints and example `curl` / manual API checks (coordinate wording with **2.1-web** README checklist)
- [x] **API functional (endpoint) tests** (AC: #1, #2, #3, #6)
  - [x] Shared dev PostgreSQL (Compose — same DB you use for manual checks; follow Epic 1 endpoint test pattern):
    1. [x] POST valid name → 201, `groups` + `group_members` rows exist
    2. [x] POST blank name → 400 VALIDATION_ERROR
    3. [x] POST 1-char name → 400
    4. [x] POST 51-char name → 400
    5. [x] POST without Bearer → 401
    6. [x] GET `/groups/:id` as creator → 200
    7. [x] GET `/groups/:id` with different authenticated user (not a member) → 403

## Dev Notes

### Database schema (V2__create_groups_and_members.sql)

```sql
CREATE TABLE groups (
  id          UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
  name        VARCHAR(50) NOT NULL,
  created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE group_members (
  id           UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
  group_id     UUID        NOT NULL REFERENCES groups(id) ON DELETE CASCADE,
  user_id      UUID        NOT NULL REFERENCES users(id),
  status       VARCHAR(10) NOT NULL DEFAULT 'approved' CHECK (status IN ('approved', 'pending')),
  display_name VARCHAR(50) NOT NULL,
  joined_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  UNIQUE (group_id, user_id)
);

CREATE INDEX idx_group_members_user_id   ON group_members(user_id);
CREATE INDEX idx_group_members_group_id  ON group_members(group_id);
```

**Design notes:**

- `display_name` is **NOT NULL** — the creator must supply a display name at group creation time. Story 2.4 (join with display name) enforces the same constraint for joining members.
- All group members share the same permissions; there is no role distinction.
- `ends_at` is **not** added here — Epic 5 (Story 5.1) adds a new migration for group lifetime. Do not pre-add it.
- UNIQUE(group_id, user_id) prevents duplicate membership rows; enforced in DB, not just application logic.

### JWT user ID extraction

`SecurityContextHolder.getContext().getAuthentication().getName()` returns the subject from the JWT — the `userId` UUID string set during JWT filter in Epic 1. Parse to `UUID.fromString(...)`. Never accept `userId` in the request body.

### Name trimming — canonical rule

Trim **before** Jakarta Validation by either:

a) Implementing a custom `@Trimmed` annotation, or
b) Trimming in the service before the secondary length guard.

Option (b) is simpler. In `CreateGroup.execute`: `name = request.name().trim()`, then if `name.length() < 2 || name.length() > 50` throw a validation exception with `VALIDATION_ERROR` code. The DTO `@Size` annotation will also catch this before the service in most paths — service trim is a safety net.

### GroupController authorization check (AC #6)

```
GET /api/v1/groups/{groupId}:
  1. Parse groupId UUID
  2. isMember(groupId, requesterId) → false → 403
  3. findById(groupId) → empty → 404
  4. return 200 GroupResponse
```

This 403-before-404 pattern applies to **all** group-scoped endpoints throughout Epic 2+. Establish it here.

### Architecture compliance

- `controller → service → repository` only; no SQL outside `repository/`
- `@Transactional` on `CreateGroup.execute` (two repository writes: group + member)
- `NamedParameterJdbcTemplate` with `RETURNING` clause for insert-and-get pattern

### Previous story intelligence

- `config/GlobalExceptionHandler.java` (from Epic 1) handles `@Valid` errors. **Verify** it exists and maps `MethodArgumentNotValidException` → `{ code: "VALIDATION_ERROR", message, details }` before adding any new handler.
- Epic 1 stories split into `1-x-api-`* and `1-x-web-*` files; Epic 2 follows the same split from **2.1** onward.

### Git intelligence

- Commit pattern: `2-1-api` prefix for backend-only commits; `2-1-web` for PWA (see **2.1-web** story).

### References

- [Source: `_bmad-output/planning-artifacts/epics.md` — Epic 2 Story 2.1]
- [Source: `_bmad-output/planning-artifacts/architecture.md` — Layering, Naming patterns, Structure patterns, Data architecture]
- [Source: `_bmad-output/planning-artifacts/prd.md` — FR5]

## Dev Agent Record

### Agent Model Used

claude-sonnet-4-6

### Debug Log References

- Flyway does not auto-migrate in this project's test context — migrations run via `mvn flyway:migrate` inside the container. Applied V2 that way before running tests.
- `group_members.user_id → users.id` FK required updating Epic 1 auth test truncations to include `group_members, groups` in the right FK order.
- UUIDs for primary keys generated by the Java app (not DB default); `PRIMARY KEY` columns have no `DEFAULT gen_random_uuid()`.
- `AccessDeniedException` from `org.springframework.security.access` is caught by `@ExceptionHandler` in `@RestControllerAdvice` before Spring Security's `ExceptionTranslationFilter` handles it — 403 mapping works correctly.

### Completion Notes List

- Implemented full `POST /api/v1/groups` and `GET /api/v1/groups/{groupId}` stack: Flyway V2, models, repository, services, DTOs, controller.
- `GlobalExceptionHandler` extended with `AccessDeniedException → 403 FORBIDDEN` and `NotFoundException → 404 NOT_FOUND`; `ApiErrorCode.FORBIDDEN` added.
- Shared exception `com.pagamepobre.api.exception.NotFoundException` created (reusable by future features).
- 403-before-404 pattern established in `GetGroup.execute` — non-members (including non-existent group IDs) always get 403.
- All 32 tests pass (8 new group tests + 24 existing auth tests).

### File List

- `api/src/main/resources/db/migration/V2__create_groups_and_members.sql`
- `api/src/main/java/com/pagamepobre/api/group/model/Group.java`
- `api/src/main/java/com/pagamepobre/api/group/model/GroupMember.java`
- `api/src/main/java/com/pagamepobre/api/group/repository/GroupRepository.java`
- `api/src/main/java/com/pagamepobre/api/group/dto/CreateGroupRequest.java`
- `api/src/main/java/com/pagamepobre/api/group/dto/GroupResponse.java`
- `api/src/main/java/com/pagamepobre/api/group/service/CreateGroup.java`
- `api/src/main/java/com/pagamepobre/api/group/service/GetGroup.java`
- `api/src/main/java/com/pagamepobre/api/group/controller/GroupController.java`
- `api/src/main/java/com/pagamepobre/api/exception/NotFoundException.java`
- `api/src/main/java/com/pagamepobre/api/config/GlobalExceptionHandler.java` (modified)
- `api/src/main/java/com/pagamepobre/api/auth/dto/ApiErrorCode.java` (modified — added FORBIDDEN)
- `api/src/test/java/com/pagamepobre/api/functional/group/controller/GroupControllerTest.java`
- `api/src/test/java/com/pagamepobre/api/functional/auth/controller/RegistrationControllerTest.java` (modified — truncation)
- `api/src/test/java/com/pagamepobre/api/functional/auth/controller/RefreshControllerTest.java` (modified — truncation)
- `api/src/test/java/com/pagamepobre/api/functional/auth/controller/ReAuthControllerTest.java` (modified — truncation)
- `api/README.md` (modified — Groups section added)
- `README.md` (modified — Group name rules section added)

### Change Log

- 2026-05-03: Implemented story 2-1-api — groups + group_members schema, full CRUD layer, exception handler extensions, 8 endpoint tests, README documentation.

## Story context generation

Split from Epic 2 Story 2.1 — API slice only; `ready-for-dev`.