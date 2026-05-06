# Story 2.5-api: Member pending inbox — API (`GET` pending + `POST` approve + `DELETE` decline)

Status: done

## Story

As an API service,
I want to expose pending membership management endpoints (list, approve, decline) available to all approved group members,
So that the PWA can show any member a pending inbox and let the group collectively gate friend membership without push notifications (FR8, FR9, FR10; backend for **2.5-web**).

## Split note

- **This file** owns the three new endpoints: `GET /api/v1/groups/{groupId}/members/pending`, `POST /api/v1/groups/{groupId}/members/{memberId}/approve`, `DELETE /api/v1/groups/{groupId}/members/{memberId}`. All **API functional (endpoint) tests** for these operations live here.
- **PWA** (`PendingJoinBanner`, `PendingListPage`, approve/decline UX, locales) lives in `**2-5-web-creator-pending-inbox-approve-and-decline.md`**.
- **Order:** Ship **2.5-api** first (stable contract required by web).
- **Depends on:** 2.1-api (groups + group_members schema), 2.4-api (`group_members.status` includes `'pending'`).

## Acceptance Criteria

1. **Given** a valid Bearer token for any approved group member and a group with pending members,
  **When** I `GET /api/v1/groups/{groupId}/members/pending`,
   **Then** the API returns `200 OK` with `{ "members": [{ "id": "<uuid>", "displayName": "<string>", "requestedAt": "<ISO-8601 UTC>" }] }` listing only `status = 'pending'` rows for that group.
2. **And** if no pending members exist, `GET .../members/pending` returns `200 OK` with `{ "members": [] }`.
3. **And** `GET .../members/pending` returns `403 FORBIDDEN` with `{ "code": "FORBIDDEN", "message": "..." }` when the authenticated user is **not** an approved member of the group (pending-status users and non-members are both excluded).
4. **And** `GET .../members/pending` returns `401 UNAUTHORIZED` if Bearer is missing or invalid.
5. **And** `GET .../members/pending` returns `404 NOT_FOUND` if the group does not exist.
6. **Given** a valid Bearer token for a group member and a pending member `{memberId}` (the `group_members.id` UUID),
  **When** I `POST /api/v1/groups/{groupId}/members/{memberId}/approve` (no request body),
   **Then** the API returns `200 OK` with `{ "status": "approved" }` and updates `group_members.status` from `'pending'` to `'approved'`.
7. **And** calling `POST .../members/{memberId}/approve` when the member is **already approved** returns `200 OK` with `{ "status": "approved" }` idempotently (no DB write).
8. **And** `POST .../members/{memberId}/approve` returns `403 FORBIDDEN` if the authenticated user is not a group member.
9. **And** `POST .../members/{memberId}/approve` returns `404 NOT_FOUND` if `{memberId}` does not exist in the group.
10. **And** `POST .../members/{memberId}/approve` returns `401 UNAUTHORIZED` if Bearer is missing or invalid.
11. **Given** a valid Bearer token for a group member and a pending member `{memberId}`,
  **When** I `DELETE /api/v1/groups/{groupId}/members/{memberId}`,
    **Then** the API returns `204 No Content` and removes the `group_members` row (decline = delete the pending row).
12. **And** `DELETE .../members/{memberId}` returns `403 FORBIDDEN` if the authenticated user is not a group member.
13. **And** `DELETE .../members/{memberId}` returns `404 NOT_FOUND` if `{memberId}` does not exist in the group **or** has a status other than `'pending'` (cannot decline an already-approved member).
14. **And** `DELETE .../members/{memberId}` returns `401 UNAUTHORIZED` if Bearer is missing or invalid.
15. **And** all new endpoints are documented in README (paths, request bodies, response schemas, error codes).
16. **And** `GET .../pending` participates in rate limiting (read policy); `POST .../approve` and `DELETE` use write-operation policy. Add `// TODO(story-6.2): rate limit` comments if infrastructure not yet in place.

## Tasks / Subtasks

- [x] **New `GroupRepository` methods for pending members** (AC: #1, #6, #12)
  - `findPendingMembers(UUID groupId) → List<GroupMember>`:
    ```sql
    SELECT id, group_id, user_id, status, display_name, joined_at
    FROM group_members
    WHERE group_id = :groupId AND status = 'pending'
    ORDER BY joined_at ASC
    ```
  - `approveMember(UUID memberId, UUID groupId) → int` (returns rows affected):
    ```sql
    UPDATE group_members
    SET status = 'approved'
    WHERE id = :memberId AND group_id = :groupId AND status = 'pending'
    ```
  - `declineMember(UUID memberId, UUID groupId) → int` (returns rows affected):
    ```sql
    DELETE FROM group_members
    WHERE id = :memberId AND group_id = :groupId AND status = 'pending'
    ```
  - `findMemberById(UUID memberId, UUID groupId) → Optional<GroupMember>`:
    ```sql
    SELECT id, group_id, user_id, status, display_name, joined_at
    FROM group_members WHERE id = :memberId AND group_id = :groupId
    ```
    (Used by service to distinguish 404 vs idempotent-approve cases.)
- [x] **New DTOs** (AC: #1, #6)
  - `dto/PendingMemberResponse.java`: `String id`, `String displayName`, `String requestedAt`
  - `dto/PendingMembersResponse.java`: `List<PendingMemberResponse> members`
  - `dto/MemberStatusResponse.java`: `String status`
- [x] **New `MembershipService`** (AC: #1–#14)
  - `service/MembershipService.java`:
    - `listPending(UUID groupId, UUID requesterId) → PendingMembersResponse`:
      1. Load `groupRepository.findById(groupId)` → throw `NotFoundException` if empty
      2. If `!groupRepository.isMember(groupId, requesterId)` → throw `ForbiddenException` (only approved members may list pending)
      3. Return `groupRepository.findPendingMembers(groupId)` mapped to DTOs (use `GroupMember.joinedAt()` as `requestedAt`)
    - `approve(UUID groupId, UUID memberId, UUID requesterId) → MemberStatusResponse`:
      1. Load group → throw `NotFoundException` if empty
      2. If `!groupRepository.isMember(groupId, requesterId)` → throw `ForbiddenException` (only approved members may approve)
      3. Call `groupRepository.approveMember(memberId, groupId)`:
        - If `rowsAffected == 1` → return `{ "status": "approved" }` (new approval)
        - If `rowsAffected == 0`: check `groupRepository.findMemberById(memberId, groupId)`:
          - If present (already approved) → return `{ "status": "approved" }` (idempotent)
          - If absent → throw `NotFoundException`
    - `decline(UUID groupId, UUID memberId, UUID requesterId) → void`:
      1. Load group → throw `NotFoundException` if empty
      2. If `!groupRepository.isMember(groupId, requesterId)` → throw `ForbiddenException` (only approved members may decline)
      3. Call `groupRepository.declineMember(memberId, groupId)`:
        - If `rowsAffected == 0` → throw `NotFoundException` (pending row not found)
    - No `@Transactional` needed — all operations are single-row reads/writes.
- [x] **New `MemberController`** (AC: #1–#14, #15)
  - `controller/MemberController.java` with `@RequestMapping("/api/v1/groups/{groupId}/members")`:
    - `GET /pending` → resolve `requesterId` from JWT subject; call `membershipService.listPending(groupId, requesterId)`; return `200 PendingMembersResponse`
    - `POST /{memberId}/approve` → no request body; call `membershipService.approve(groupId, memberId, requesterId)`; return `200 MemberStatusResponse`
    - `DELETE /{memberId}` → call `membershipService.decline(groupId, memberId, requesterId)`; return `204 No Content`
- [x] **Exception handling** (AC: #8, #12)
  - `ForbiddenException` → `403 FORBIDDEN` (already exists from 2.3-api or earlier stories; verify it is mapped in `GlobalExceptionHandler`)
  - `NotFoundException` → `404 NOT_FOUND` (already exists; verify)
- [x] **README** (AC: #15)
  - `GET /api/v1/groups/{groupId}/members/pending`: `200 PendingMembersResponse`, `401`, `403`, `404`
  - `POST /api/v1/groups/{groupId}/members/{memberId}/approve`: no request body, `200 MemberStatusResponse`, `401`, `403`, `404`
  - `DELETE /api/v1/groups/{groupId}/members/{memberId}`: `204`, `401`, `403`, `404`
- [x] **API functional (endpoint) tests** (AC: #1–#14)
Setup: create User A (creator), User B (first pending member), User C (approved non-creator member), User D (non-member), User E (second pending member).
  GET pending:
  1. Creator (A): `GET /groups/{groupId}/members/pending` → `200 [{ id, displayName: "User B display", requestedAt }, { id, displayName: "User E display", requestedAt }]`
  2. Approved non-creator member (C): `GET` → `200` with the same pending list (any approved member can list)
  3. After approving/declining all → `200 { members: [] }`
  4. Non-member (D): `GET` → `403 FORBIDDEN`
  5. No Bearer → `401`
  6. Non-existent group → `404`
  POST approve:
  1. Creator (A): `POST /members/{memberB.id}/approve` (no body) → `200 { status: "approved" }`; verify DB row has `status = 'approved'`
  2. Approved non-creator member (C): `POST /members/{memberE.id}/approve` → `200 { status: "approved" }` (any approved member can approve)
  3. Creator (A): repeat `POST` on already-approved memberB → `200 { status: "approved" }` (idempotent)
  4. Non-member (D): `POST` → `403`
  5. No Bearer → `401`
  6. Non-existent memberId → `404`
  DELETE decline:
  1. Creator (A): `DELETE /members/{pendingMemberId}` → `204`; verify DB row is gone
  2. Approved non-creator member (C): `DELETE /members/{anotherPendingId}` → `204` (any approved member can decline)
  3. Non-member (D): `DELETE /members/{pendingMemberId}` → `403`
  4. Creator (A): `DELETE` again (already removed) → `404`
  5. Creator (A): `DELETE /members/{approvedMemberId}` (already approved) → `404` (cannot decline approved)
  6. No Bearer → `401`

## Dev Notes

### `MemberController` — path mapping

Spring MVC supports path variables on the class-level `@RequestMapping` and method parameters:

```java
@RestController
@RequestMapping("/api/v1/groups/{groupId}/members")
public class MemberController {
    @GetMapping("/pending")
    public PendingMembersResponse getPending(
        @PathVariable UUID groupId,
        Authentication auth) { ... }

    @PostMapping("/{memberId}/approve")
    public MemberStatusResponse approve(
        @PathVariable UUID groupId,
        @PathVariable UUID memberId,
        Authentication auth) { ... }
}
```

`groupId` and `memberId` parse directly to `UUID` (Spring's built-in converter); no need for manual `UUID.fromString`. The approve endpoint carries no request body.

### Authorization pattern — member check

```java
Group group = groupRepository.findById(groupId)
    .orElseThrow(() -> new NotFoundException("Group not found"));
if (!groupRepository.isMember(groupId, requesterId)) {
    throw new ForbiddenException("Only group members may perform this action");
}
```

Load the group object first so `NotFoundException` (group not found) and `ForbiddenException` (not an approved member) are correctly distinguished. `groupRepository.isMember(groupId, requesterId)` checks for `status = 'approved'` — pending-status users are not yet members and receive `403`.

### `approveMember` idempotency

The service checks `rowsAffected` from the UPDATE. If 0, it does a follow-up `findMemberById` to determine 404 vs idempotent-200. This follow-up read is acceptable (uncommon path, single-row lookup, no transaction needed).

Do **not** catch `DuplicateKeyException` here — approve is a status update, not an INSERT.

### `declineMember` — only deletes pending rows

The DELETE SQL includes `AND status = 'pending'`. If the member exists but is already approved:

- `rowsAffected == 0`
- Service throws `NotFoundException`
- Response: `404 NOT_FOUND`

This is intentional: no member can "un-approve" an approved member via the decline endpoint (member removal, if ever added, is a separate concern).

### `MemberController` vs `GroupController`

`MemberController` is a **new** controller. Do **not** add these endpoints to `GroupController`. Following the precedent from `InviteController` (2.4-api), sub-resource controllers are separate classes.

### Architecture compliance

- `controller → service → repository` only; SQL stays in `repository/`
- `MembershipService` is a new service class — do **not** add membership logic to `CreateGroup`, `GetGroup`, or `InviteJoinService`
- `PendingMemberResponse`, `PendingMembersResponse`, `MemberStatusResponse` are all `dto` types — never return `model` from controller
- No `@Transactional` on any `MembershipService` method (single-row reads/writes; no atomicity needed)

### Previous story intelligence

- `GroupRepository.java` (from 2.1-api): has `create`, `addMember`, `findById`, `isMember`. Extend with `findPendingMembers`, `approveMember`, `declineMember`, `findMemberById`.
- `GroupMember.java` (from 2.1-api): `UUID id, UUID groupId, UUID userId, String status, String displayName, Instant joinedAt`. The `joinedAt` field maps to `requested_at` in `PendingMemberResponse` — use `joinedAt.toString()` (ISO-8601 via `Instant.toString()`).
- `GlobalExceptionHandler` (from Epic 1): verify `ForbiddenException → 403 FORBIDDEN` is mapped (may have been added in 2.3-api). Add if missing.
- `SecurityConfig.java` (from Epic 1): `/api/v1/`** requires authentication — no new security rules needed.

### Git intelligence

- Commit pattern: `2-5-api` prefix (following `2-4-api` precedent).

### References

- [Source: `_bmad-output/planning-artifacts/epics.md` — Epic 2 Story 2.5]
- [Source: `_bmad-output/planning-artifacts/prd.md` — FR8, FR9, FR10]
- [Source: `_bmad-output/planning-artifacts/architecture.md` — Layering, JDBC patterns, Security patterns]
- [Source: `_bmad-output/implementation-artifacts/2-1-api-create-a-named-group.md` — V2 schema (groups + group_members), GroupRepository, Group model, GroupResponse DTO]
- [Source: `_bmad-output/implementation-artifacts/2-4-api-request-membership-with-display-name-via-one-invite-entry-path.md` — pending status in group_members, InviteController as new-controller precedent]

## Dev Agent Record

### Agent Model Used

OpenCode (kimi-k2.6)

### Debug Log References

- Used `if (repo.findById(...).isEmpty()) throw ...` pattern instead of `orElseThrow` to avoid ErrorProne `ReturnValueIgnored` compilation errors (observed during implementation).

### Completion Notes List

- Implemented four new repository methods (`findPendingMembers`, `approveMember`, `declineMember`, `findMemberById`) in `GroupRepository.java`.
- Created three new DTO records (`PendingMemberResponse`, `PendingMembersResponse`, `MemberStatusResponse`).
- Created `MembershipService` with `listPending`, `approve`, and `decline` methods following the authorization pattern: load group first (404), then check approved membership (403).
- `approve` is idempotent: UPDATE returns 0 rows when member is already approved; follow-up `findMemberById` distinguishes 404 vs idempotent-200.
- `decline` only deletes rows with `status = 'pending'`; attempting to decline an approved member returns 404.
- Created `MemberController` as a new sub-resource controller (following `InviteController` precedent) with `@RequestMapping("/api/v1/groups/{groupId}/members")`.
- Added `// TODO(story-6.2): rate limit` comments on all three endpoints as specified.
- Verified `GlobalExceptionHandler` already maps `ForbiddenException → 403` and `NotFoundException → 404`; no changes needed.
- Updated `api/README.md` with full documentation for the three new endpoints.
- Wrote 18 endpoint functional tests in `MemberControllerTest.java` covering all ACs.
- All 73 project tests pass (18 new + 55 existing) with zero regressions.

### File List

- `api/src/main/java/com/pagamepobre/api/group/repository/GroupRepository.java` — modified (added 4 methods)
- `api/src/main/java/com/pagamepobre/api/group/dto/PendingMemberResponse.java` — new
- `api/src/main/java/com/pagamepobre/api/group/dto/PendingMembersResponse.java` — new
- `api/src/main/java/com/pagamepobre/api/group/dto/MemberStatusResponse.java` — new
- `api/src/main/java/com/pagamepobre/api/group/service/MembershipService.java` — new
- `api/src/main/java/com/pagamepobre/api/group/controller/MemberController.java` — new
- `api/src/test/java/com/pagamepobre/api/functional/group/controller/MemberControllerTest.java` — new
- `api/README.md` — modified (added pending membership section)

## Change Log

- 2026-05-06 — Implemented story 2-5-api: pending inbox endpoints (GET pending, POST approve, DELETE decline), service layer, repository methods, DTOs, endpoint tests, and README documentation. All acceptance criteria satisfied.
- 2026-05-06 — Code review completed by God. Approved and marked as done.

## Story context generation

Split from Epic 2 Story 2.5 — API slice only; `ready-for-dev`.
