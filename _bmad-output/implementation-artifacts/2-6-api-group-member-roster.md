# Story 2.6-api: Group member roster — API (`GET /api/v1/groups/{groupId}/members`)

Status: done

## Story

As an API service,
I want to expose an authenticated endpoint that lists all approved members of a group,
So that the PWA can render a trustworthy member roster for the social boundary of the ledger (FR11; backend for **2.6-web**).

## Split note

- **This file** owns `GET /api/v1/groups/{groupId}/members`, model/DTO/service/controller additions, and all **API functional (endpoint) tests**.
- **PWA** (`MemberRosterPage`, group hub entry point, locales) lives in `**2-6-web-group-member-roster.md`**.
- **Order:** Ship **2.6-api** first (stable contract required by web).
- **Depends on:** 2.1-api (groups + group_members schema), 2.5-api (MemberController established, MembershipService established).

## Acceptance Criteria

1. **Given** a valid Bearer token for any approved group member,
  **When** I `GET /api/v1/groups/{groupId}/members`,
   **Then** the API returns `200 OK` with `{ "members": [{ "id": "<uuid>", "displayName": "<string>", "joinedAt": "<ISO-8601 UTC>" }] }` listing only `status = 'approved'` rows for that group.
2. **And** members are ordered by `joinedAt ASC`.
3. **And** `GET .../members` returns `403 FORBIDDEN` with `{ "code": "FORBIDDEN", "message": "..." }` when the authenticated user is **not** an approved member (pending users and non-members both receive 403).
4. **And** `GET .../members` returns `401 UNAUTHORIZED` if Bearer is missing or invalid.
5. **And** `GET .../members` returns `404 NOT_FOUND` if the group does not exist.
6. **And** pending members (`status = 'pending'`) are **not** included in the response — only `status = 'approved'` rows appear.
7. **And** the endpoint is documented in README: path, response schema (`MemberRosterResponse`), `200`, `401`, `403`, `404`.
8. **And** `GET .../members` participates in rate limiting (read policy). Add `// TODO(story-6.2): rate limit` comment if infrastructure is not yet in place.

## Tasks / Subtasks

### New model: `RosterEntry` (AC: #1, #2)

- [x] `model/RosterEntry.java` (Java record): `UUID id`, `String displayName`, `Instant joinedAt`
- This is **not** a modification of `GroupMember` — `RosterEntry` is a read-only projection.

### New `GroupRepository` method (AC: #1–#6)

- [x] Add `findApprovedMembers(UUID groupId) → List<RosterEntry>` to `GroupRepository.java`:
  ```java
  public List<RosterEntry> findApprovedMembers(UUID groupId) {
      String sql = """
          SELECT gm.id, gm.display_name, gm.joined_at
          FROM group_members gm
          WHERE gm.group_id = :groupId AND gm.status = 'approved'
          ORDER BY gm.joined_at ASC
          """;
      return jdbcTemplate.query(sql, Map.of("groupId", groupId),
          (rs, rowNum) -> new RosterEntry(
              UUID.fromString(rs.getString("id")),
              rs.getString("display_name"),
              rs.getTimestamp("joined_at").toInstant()
          )
      );
  }
  ```

### New DTOs (AC: #1, #7)

- [x] `dto/RosterMemberResponse.java`:
  ```java
  public record RosterMemberResponse(
      String id,
      String displayName,
      String joinedAt
  ) {}
  ```
- [x] `dto/MemberRosterResponse.java`:
  ```java
  public record MemberRosterResponse(
      List<RosterMemberResponse> members
  ) {}
  ```

### Update `MembershipService` (AC: #1–#6)

- [x] Add `listRoster(UUID groupId, UUID requesterId) → MemberRosterResponse` to existing `service/MembershipService.java`:
  ```java
  public MemberRosterResponse listRoster(UUID groupId, UUID requesterId) {
      groupRepository.findById(groupId)
          .orElseThrow(() -> new NotFoundException("Group not found"));
      if (!groupRepository.isMember(groupId, requesterId)) {
          throw new ForbiddenException("Only group members may view the member roster");
      }
      List<RosterEntry> entries = groupRepository.findApprovedMembers(groupId);
      List<RosterMemberResponse> members = entries.stream()
          .map(e -> new RosterMemberResponse(
              e.id().toString(),
              e.displayName(),
              e.joinedAt().toString()
          ))
          .toList();
      return new MemberRosterResponse(members);
  }
  ```
  - No `@Transactional` needed — read-only, single query.

### Update `MemberController` (AC: #1–#9)

- [x] Add `GET` endpoint to existing `controller/MemberController.java`:
  ```java
  @GetMapping
  public MemberRosterResponse getMembers(
      @PathVariable UUID groupId,
      Authentication auth) {
      UUID requesterId = UUID.fromString(auth.getName());
      return membershipService.listRoster(groupId, requesterId);
  }
  ```
  - `@GetMapping` with no path maps to the class-level `@RequestMapping("/api/v1/groups/{groupId}/members")` root.
  - Returns `200 OK` implicitly (Spring default for non-void return).

### README contract (AC: #7)

- [x] `GET /api/v1/groups/{groupId}/members`: `200 MemberRosterResponse`, `401`, `403`, `404`

### API functional (endpoint) tests (AC: #1–#8)

- [x] Setup: create User A (approved member), User B (approved member), User C (pending member), User D (non-member).

GET roster:

1. Approved member (A): `GET /groups/{groupId}/members` → `200 { members: [{ id: <A_id>, displayName: "A display", joinedAt: ... }, { id: <B_id>, displayName: "B display", joinedAt: ... }] }` (ordered by joinedAt ASC)
2. Approved member (B): `GET` → same `200` response (any approved member can see roster)
3. Pending member (C): `GET` → `403 FORBIDDEN` (not an approved member)
4. Non-member (D): `GET` → `403 FORBIDDEN`
5. No Bearer → `401`
6. Non-existent groupId → `404`
7. Verify User C (pending) does **not** appear in the members list from test #1 (length is 2, not 3)

## Dev Notes

### `MemberController` root `@GetMapping`

`MemberController` is annotated with `@RequestMapping("/api/v1/groups/{groupId}/members")`. Adding a plain `@GetMapping` (no path argument) maps to `GET /api/v1/groups/{groupId}/members` — the roster endpoint. Spring MVC does not require an explicit empty string `""` path here.

### `RosterEntry` vs `GroupMember` — do not merge

`RosterEntry` is a read-only SQL projection for the approved member list. `GroupMember` model carries `status`, `userId`, and is used across pending + approved flows. They serve different purposes.

### No `@Transactional` on `listRoster`

`listRoster` is a two-step read (group existence check + roster query). Neither step mutates data. No `@Transactional` annotation is needed.

### Architecture compliance

- `controller → service → repository` only; SQL stays in `GroupRepository`
- `MembershipService` already exists (2.5-api) — add the new method to it; do not create a second service class
- `RosterMemberResponse` and `MemberRosterResponse` are `dto` types — never return `model` from controller
- `RosterEntry` is a `model` type (domain record) — never expose it from a controller directly

### Previous story intelligence

- `MemberController.java` (from 2.5-api): handles `GET /pending`, `POST /{memberId}/approve`, `DELETE /{memberId}`. Add `GET /` here.
- `MembershipService.java` (from 2.5-api): has `listPending`, `approve`, `decline`. Add `listRoster`.
- `GroupRepository.java` (from 2.1-api, extended in 2.4-api and 2.5-api): has `create`, `addMember`, `findById`, `isMember`, `findPendingMembers`, `approveMember`, `declineMember`, `findMemberById`, `findMembershipStatus`, `addPendingMember`. Add `findApprovedMembers`.
- `GroupMember.java` (from 2.1-api): `UUID id, UUID groupId, UUID userId, String status, String displayName, Instant joinedAt`. Do not change this model.
- `GlobalExceptionHandler` (Epic 1, extended in 2.3–2.5): `ForbiddenException → 403 FORBIDDEN`, `NotFoundException → 404 NOT_FOUND` already mapped.

### Git intelligence

- Commit pattern: `2-6-api` prefix (following `2-5-api` precedent).

### References

- [Source: `_bmad-output/planning-artifacts/epics.md` — Epic 2 Story 2.6]
- [Source: `_bmad-output/planning-artifacts/prd.md` — FR11]
- [Source: `_bmad-output/planning-artifacts/architecture.md` — Layering, JDBC patterns, naming, structure]
- [Source: `_bmad-output/implementation-artifacts/2-1-api-create-a-named-group.md` — V2 schema, GroupRepository, Group model, GroupMember model]
- [Source: `_bmad-output/implementation-artifacts/2-5-api-creator-pending-inbox-approve-and-decline.md` — MemberController, MembershipService, GroupRepository extensions, authorization pattern]

## Dev Agent Record

### Agent Model Used

OpenCode (kimi-k2.6)

### Debug Log References

- Fixed errorprone compilation error: `orElseThrow` return value ignored in `MembershipService.listRoster`. Changed to `isEmpty()` check pattern to match existing codebase style.

### Completion Notes List

- Created `api/src/main/java/com/pagamepobre/api/group/model/RosterEntry.java` — read-only projection record for approved member roster entries.
- Created `api/src/main/java/com/pagamepobre/api/group/dto/RosterMemberResponse.java` — DTO for individual roster member (id, displayName, joinedAt).
- Created `api/src/main/java/com/pagamepobre/api/group/dto/MemberRosterResponse.java` — DTO wrapper for roster list.
- Updated `api/src/main/java/com/pagamepobre/api/group/repository/GroupRepository.java` — added `findApprovedMembers(UUID groupId)` using JDBC template with `status = 'approved'` filter and `ORDER BY joined_at ASC`.
- Updated `api/src/main/java/com/pagamepobre/api/group/service/MembershipService.java` — added `listRoster(groupId, requesterId)` with group existence check, member authorization (403 for non-members), and mapping from `RosterEntry` to `RosterMemberResponse`.
- Updated `api/src/main/java/com/pagamepobre/api/group/controller/MemberController.java` — added `@GetMapping` (root) mapping to `GET /api/v1/groups/{groupId}/members`, returning `MemberRosterResponse`.
- Updated `README.md` — added API contract reference section documenting the roster endpoint, response schema, and error codes.
- Added 7 functional endpoint tests to `MemberControllerTest.java` covering: approved member access, non-creator approved member access, pending member 403, non-member 403, missing bearer 401, non-existent group 404, and exclusion of pending members from roster.
- Full regression suite: 80 tests run, 0 failures, 0 errors, 0 skipped.

### File List

- `api/src/main/java/com/pagamepobre/api/group/model/RosterEntry.java` — new
- `api/src/main/java/com/pagamepobre/api/group/dto/RosterMemberResponse.java` — new
- `api/src/main/java/com/pagamepobre/api/group/dto/MemberRosterResponse.java` — new
- `api/src/main/java/com/pagamepobre/api/group/repository/GroupRepository.java` — modified
- `api/src/main/java/com/pagamepobre/api/group/service/MembershipService.java` — modified
- `api/src/main/java/com/pagamepobre/api/group/controller/MemberController.java` — modified
- `api/src/test/java/com/pagamepobre/api/functional/group/controller/MemberControllerTest.java` — modified
- `README.md` — modified

## Change Log

- 2026-05-07 — Implemented story 2-6-api: Group member roster endpoint (`GET /api/v1/groups/{groupId}/members`), RosterEntry model, DTOs, repository query, service method, controller mapping, README documentation, and 7 functional endpoint tests. All acceptance criteria satisfied; 80 tests pass with zero regressions.

## Story context generation

Split from Epic 2 Story 2.6 — API slice only; `review`.