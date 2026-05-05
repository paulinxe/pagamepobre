# Story 2.2-api: Home group list — API (`GET /api/v1/groups`)

Status: done

## Story

As an API service,
I want to return the list of groups the authenticated user belongs to,
So that the PWA can render `EmptyHome` or `GroupList` depending on membership state (backend for **2.2-web**).

## Split note

- **This file** owns the **`GET /api/v1/groups`** endpoint, repository method, service, controller, README documentation, and **API functional (endpoint) tests**.
- **PWA** (`EmptyHome`, `GroupList`, home route, locales) lives in `**2-2-web-home-group-list-and-empty-state-entry-points.md`**.
- **Order:** Ship **2.2-api** first, then **2.2-web** (web depends on stable contract and behavior).
- **No Flyway migration needed** — `groups` and `group_members` tables were created in Story 2.1-api (`V2__create_groups_and_members.sql`).

## Acceptance Criteria

1. **Given** a valid Bearer access token,
   **When** I `GET /api/v1/groups`,
   **Then** the API returns `200` with a JSON array of groups where the authenticated user has `status = 'approved'` in `group_members`, each item shaped as `{ "id": "<uuid>", "name": "<string>", "createdAt": "<ISO-8601 UTC>" }`.

2. **And** when the user has no approved group memberships, the response is `200` with an empty array `[]`.

3. **And** groups are ordered by `created_at DESC` (most recently created first) — deterministic ordering for the client list.

4. **And** members with `status = 'pending'` do **not** see the group in their own list — only `approved` members see it.

5. **And** `401` is returned when the Bearer token is missing or invalid.

6. **And** `GET /api/v1/groups` participates in rate limiting (read policy; if rate-limit infrastructure is not yet implemented, add a `// TODO(story-6.2): rate limit` comment at the endpoint).

7. **And** the endpoint is documented in README: `200` response (array of `GroupResponse`), `401` UNAUTHORIZED, and an explicit note that an empty array `[]` is a valid `200` response.

## Tasks / Subtasks

- [x] **API repository** (AC: #1, #2, #3, #4)
  - `repository/GroupRepository.java`: add `findAllByUserId(UUID userId) → List<Group>`
  - SQL: `SELECT g.id, g.name, g.created_at FROM groups g JOIN group_members gm ON g.id = gm.group_id WHERE gm.user_id = :userId AND gm.status = 'approved' ORDER BY g.created_at DESC`
  - Uses the existing `idx_group_members_user_id` index (added in `V2__create_groups_and_members.sql`) — no new index needed

- [x] **API service** (AC: #1, #2)
  - Add `listForUser(UUID userId) → List<GroupResponse>` to the groups service layer
  - Maps `List<Group>` model records to `List<GroupResponse>` DTOs
  - Follow the existing service naming pattern from 2.1-api (`CreateGroup`, `GetGroup`)

- [x] **API controller** (AC: #1, #5, #6)
  - `controller/GroupController.java`: add `GET /api/v1/groups` handler
  - Resolve `userId` from JWT subject — `UUID.fromString(SecurityContextHolder.getContext().getAuthentication().getName())` — **same pattern** as `POST /api/v1/groups` from 2.1-api, never from request body
  - Return `ResponseEntity.ok(list)` — a `List<GroupResponse>` serializes to a JSON array

- [x] **API README** (AC: #7)
  - Document `GET /api/v1/groups`: `200` (array of `GroupResponse`), `401` UNAUTHORIZED, explicit note that empty array is a valid success response

- [x] **API functional (endpoint) tests** (AC: #1, #2, #3, #4, #5)
  - Shared dev PostgreSQL (Compose — same DB you use for manual checks; follow 2.1-api endpoint test pattern):
    1. Authenticated user with no groups → `200 []`
    2. Authenticated user with one approved group → `200 [{ id, name, createdAt }]`
    3. Authenticated user with multiple groups → `200` array sorted by `created_at DESC`
    4. User with `status = 'pending'` membership only (not yet approved) → `200 []`
    5. `GET /api/v1/groups` without Bearer → `401`

## Dev Notes

### No Flyway migration

Do **not** add a new Flyway migration. The `groups` and `group_members` tables (including the `idx_group_members_user_id` index) were created by `V2__create_groups_and_members.sql` in Story 2.1-api. The schema is sufficient for this query.

### Reuse `GroupResponse` DTO — do NOT create a new DTO

`GroupResponse` (`String id`, `String name`, `String createdAt`) already exists from 2.1-api. Reuse it for the list items. The response body is a `List<GroupResponse>` — Spring's Jackson serializer renders this as a JSON array automatically.

### Repository SQL — membership filter is critical

```sql
SELECT g.id, g.name, g.created_at
FROM groups g
JOIN group_members gm ON g.id = gm.group_id
WHERE gm.user_id = :userId
  AND gm.status = 'approved'
ORDER BY g.created_at DESC
```

The `AND gm.status = 'approved'` clause is essential — a `pending` user must not see the group until the creator approves them. This invariant is referenced in Story 2.4 (join flow) and Story 2.5 (approval flow).

### Response shape: plain JSON array, not a wrapper

Return `List<GroupResponse>` directly — serializes to `[...]`. The AC uses "returns an empty array `[]`" which confirms the array shape. Do **not** wrap in `{ "items": [...] }` for this endpoint (bounded small-group context; no pagination needed here).

### Architecture compliance

- `controller → service → repository` only; no SQL outside `repository/`
- No `@Transactional` needed on a read-only service method; Spring's JDBC read path is fine without it
- `NamedParameterJdbcTemplate` in `GroupRepository` for the `findAllByUserId` query

### JWT user ID extraction

Same pattern as 2.1-api:
```java
UUID userId = UUID.fromString(
    SecurityContextHolder.getContext().getAuthentication().getName()
);
```
Never accept `userId` in the request body or query params.

### Previous story intelligence

- `GroupRepository.java` already has `create`, `addMember`, `findById`, `isMember` from 2.1-api. Add `findAllByUserId` — do **not** restructure or rename existing methods.
- `GlobalExceptionHandler` handles 401 (auth failure) — no new handler entry needed for this story.
- `GroupController.java` already exists from 2.1-api with `POST /api/v1/groups` and `GET /api/v1/groups/{groupId}`. Add the collection-level `GET /api/v1/groups` handler to **the same controller class**.

### Git intelligence

- Commit pattern: `2-2-api` prefix for backend-only commits (following `2-1-api` precedent).

### References

- [Source: `_bmad-output/planning-artifacts/epics.md` — Epic 2 Story 2.2]
- [Source: `_bmad-output/planning-artifacts/architecture.md` — Layering, Naming patterns, Structure patterns, Data architecture]
- [Source: `_bmad-output/implementation-artifacts/2-1-api-create-a-named-group.md` — GroupRepository, GroupResponse DTO, GroupController, JWT extraction pattern]

## Dev Agent Record

### Agent Model Used

kimi-k2.6

### Debug Log References

### Completion Notes List

- Added `findAllByUserId(UUID)` to `GroupRepository` using `NamedParameterJdbcTemplate` with JOIN to `group_members` filtering on `status = 'approved'` and ordering by `created_at DESC`.
- Created `ListGroups` service class following the existing `CreateGroup`/`GetGroup` naming pattern; maps `Group` models to `GroupResponse` DTOs.
- Added `GET /api/v1/groups` handler to `GroupController` with `// TODO(story-6.2): rate limit` comment; resolves `userId` from JWT subject via `SecurityContextHolder`.
- Documented the new endpoint in `api/README.md` with response shapes, status codes, and explicit note that `[]` is a valid `200` response.
- Added 5 endpoint tests covering: empty array for no groups, single group response, DESC ordering across multiple groups, pending membership exclusion, and 401 without Bearer token.
- Full regression suite passed: 37 tests, 0 failures.
- User review completed on 2026-05-05 — approved and marked done.

### File List

- `api/src/main/java/com/pagamepobre/api/group/repository/GroupRepository.java`
- `api/src/main/java/com/pagamepobre/api/group/service/ListGroups.java`
- `api/src/main/java/com/pagamepobre/api/group/controller/GroupController.java`
- `api/src/test/java/com/pagamepobre/api/functional/group/controller/GroupControllerTest.java`
- `api/README.md`

## Change Log

- `2-2-api` — Implemented `GET /api/v1/groups` endpoint, service, repository query, README docs, and functional tests (2026-05-04).

## Story context generation

Split from Epic 2 Story 2.2 — API slice only; `ready-for-dev`.
