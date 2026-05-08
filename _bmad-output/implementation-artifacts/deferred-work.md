# Deferred work

## Deferred from: code review of 1-1-containerized-monorepo-and-user-session-persistence-schema.md (2026-04-28)

- `SecurityConfig` enables HTTP Basic and disables CSRF for all routes while only `/actuator/health` is public — acceptable bootstrap for 1.1 but should be revisited with cookie-based `/refresh` in 1.2+ per `docs/user-identification.md`. [api/src/main/java/com/pagamepobre/api/config/SecurityConfig.java]

## Deferred post-MVP: member-adds-member (guest/offline participants)

Feature idea: any approved group member can directly add a guest member by display name only (for people who won't use the app, e.g. family members without smartphones).

**Why deferred:** The "claim" collision problem — if a ghost member was added as "María" and that person later decides to join via invite link, they'd hit `DISPLAY_NAME_TAKEN` with no way to link their new account to the existing ghost entry. Resolving this requires a "claim ghost account" flow (match by display name? by invite? manual merge?) that is firmly post-MVP complexity.

**What would be needed:**
- V6 migration: make `group_members.user_id` nullable
- Fix `RosterEntry` to use `group_members.id` (not `user_id`) as the roster identifier
- `POST /api/v1/groups/{groupId}/members` endpoint (approved-member-only, returns 201)
- `MemberRosterPage` add-member button + bottom sheet form
- A "claim" or "merge" mechanism for when a ghost joins via invite

## Deferred general
- Use a static syntax analyzer
- For observability, check Micrometer and Observation API
