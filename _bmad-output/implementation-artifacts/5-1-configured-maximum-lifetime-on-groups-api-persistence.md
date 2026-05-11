# Story 5.1: Group lifetime — persistence and scheduled purge

Status: review

## Change Log

- 2026-05-10: Implemented group lifetime persistence (ends_at column, V7 migration), configured max-lifetime and purge-cron, created GroupPurgeJob scheduled component, added lifetime and purge tests (4 new tests, 2 existing test assertions updated)

## Story

As the system,
I want each group to carry a fixed maximum lifetime and be hard-deleted once that lifetime expires,
so that data retention matches the privacy promise and expired groups disappear without any read-path changes (FR20; NFR-D1).

## Merged scope note

Stories 5-1 and 5-2 are implemented together. The purge job is the single enforcement mechanism — it hard-deletes expired groups and their children via CASCADE. Because rows are deleted, **no `ends_at` filter is needed on any existing read query**. NFR-D1 explicitly allows a short technical buffer between `ends_at` and actual deletion (the purge job's run interval), which must be documented but need not be zero.

Story **5-3** covers the client-side experience when a group has been purged and API calls return 404/empty.

## Acceptance Criteria

1. **Given** a new group is created,
  **When** the row is persisted,
   **Then** it stores `ends_at = created_at + configured_max_lifetime`; the configured default is 30 days (`P30D`).
2. **Given** a group is created,
  **When** `GET /api/v1/groups/{groupId}` or `GET /api/v1/groups` is called while the group is active,
   **Then** the response includes an `endsAt` field (ISO-8601 string) alongside `createdAt`.
3. **Given** one or more groups have passed their `ends_at`,
  **When** the scheduled purge job runs,
   **Then** those groups and all their child rows (members, invite tokens, expenses, balance snapshots, expense participants) are hard-deleted from the database.
4. **Given** a group that has not yet passed `ends_at`,
  **When** the purge job runs,
   **Then** that group is not deleted.
5. **Given** the purge job runs,
  **When** it completes,
   **Then** it logs the number of deleted groups at INFO level without leaking group names or member data (NFR-D2 spirit).
6. **Given** `app.group.max-lifetime` and `app.group.purge-cron` config properties are set,
  **When** groups are created and the purge job fires,
   **Then** behavior is driven by those values — nothing is hardcoded.

## Tasks / Subtasks

- [x] **Flyway migration V7: add `ends_at` to `groups`** (AC: #1)
  - Create `api/src/main/resources/db/migration/V7__add_group_ends_at.sql`:
    ```sql
    ALTER TABLE groups ADD COLUMN ends_at TIMESTAMPTZ;
    UPDATE groups SET ends_at = created_at + INTERVAL '30 days';
    ALTER TABLE groups ALTER COLUMN ends_at SET NOT NULL;
    CREATE INDEX idx_groups_ends_at ON groups(ends_at);
    ```
  - Three-step approach (add nullable → backfill → NOT NULL) handles any existing rows safely
  - `idx_groups_ends_at` supports efficient purge queries (`WHERE ends_at < NOW()`) — follows naming convention `idx_{table}_{columns}`
  - Apply: `docker exec pagamepobre-api-1 mvn -f /workspace/pom.xml flyway:migrate`
- [x] **Config: add group lifetime and purge schedule properties** (AC: #1, #6)
  - In `api/src/main/resources/application.yml`, under the `app:` block:
    ```yaml
    app:
      group:
        max-lifetime: P30D           # ISO-8601 duration; group lifetime per product decision
        purge-cron: "0 * * * *"   # Hourly purge; technical buffer ≤ 1 hour (NFR-D1)
    ```
  - Comment on the purge-cron line documenting the maximum buffer (required by NFR-D1)
- [x] **Enable scheduling on the application class** (AC: #3)
  - Add `@EnableScheduling` to `PagamepobreApiApplication`:
    ```java
    @SpringBootApplication
    @EnableScheduling
    public class PagamepobreApiApplication { ... }
    ```
  - Import: `org.springframework.scheduling.annotation.EnableScheduling`
  - No test impact: the cron fires hourly so it won't interfere with test runs; and even if it fires, it only deletes groups where `ends_at < NOW()` which is never true for groups created during tests (they get `ends_at ≈ now + 30 days`)
- [x] **Model: update `Group` record** (AC: #2)
  - `api/src/main/java/com/pagamepobre/api/group/model/Group.java`:
    ```java
    public record Group(UUID id, String name, Instant createdAt, Instant endsAt) {}
    ```
- [x] **DTO: update `GroupResponse`** (AC: #2)
  - `api/src/main/java/com/pagamepobre/api/group/dto/GroupResponse.java`:
    ```java
    public record GroupResponse(String id, String name, String createdAt, String endsAt) {}
    ```
- [x] **Service: update `CreateGroup`** (AC: #1, #6)
  - Inject max-lifetime via `@Value` in the constructor (same pattern as `JwtService` and `RefreshTokenService`):
    ```java
    public CreateGroup(
        GroupRepository groupRepository,
        @Value("${app.group.max-lifetime:P30D}") Duration maxLifetime
    ) { ... }
    ```
  - Compute `endsAt` and pass to `Group`:
    ```java
    Instant now = Instant.now();
    Instant endsAt = now.plus(maxLifetime);
    groupRepository.create(new Group(groupId, name, now, endsAt));
    ```
  - Update the returned `GroupResponse` to include `endsAt.toString()`
- [x] **Repository: update `GroupRepository`** (AC: #1, #2, #3)
  - `create()` — add `ends_at` to INSERT:
    ```java
    jdbc.update("""
        INSERT INTO groups (id, name, created_at, ends_at)
        VALUES (:id, :name, :createdAt, :endsAt)
        """,
        new MapSqlParameterSource()
            .addValue("id", group.id())
            .addValue("name", group.name())
            .addValue("createdAt", Timestamp.from(group.createdAt()))
            .addValue("endsAt", Timestamp.from(group.endsAt())));
    ```
  - `findById()` — add `ends_at` to SELECT and update row mapper; **do NOT add an `ends_at > NOW()` filter** — purge handles expiry:
    ```java
    "SELECT id, name, created_at, ends_at FROM groups WHERE id = :id"
    // row mapper adds: rs.getTimestamp("ends_at").toInstant()
    ```
  - `findAllByUserId()` — add `g.ends_at` to SELECT and update row mapper; **no expiry filter**:
    ```java
    "SELECT g.id, g.name, g.created_at, g.ends_at FROM groups g ..."
    ```
  - Add `deleteExpired()` method:
    ```java
    public int deleteExpired() {
        return jdbc.update(
            "DELETE FROM groups WHERE ends_at < NOW()",
            new MapSqlParameterSource());
    }
    ```
  - CASCADE from `groups` covers all children: `group_members`, `invite_tokens`, `expenses`, `balance_snapshots`; and `expense_participants` cascades from `expenses`. Verified in V2–V5 migrations.
- [x] **Services: update response mapping in `GetGroup` and `ListGroups`** (AC: #2)
  - `GetGroup.execute()`:
    ```java
    .map(g -> new GroupResponse(g.id().toString(), g.name(), g.createdAt().toString(), g.endsAt().toString()))
    ```
  - `ListGroups.execute()`:
    ```java
    .map(g -> new GroupResponse(g.id().toString(), g.name(), g.createdAt().toString(), g.endsAt().toString()))
    ```
- [x] **Purge job: `GroupPurgeJob`** (AC: #3, #4, #5, #6)
  - Create `api/src/main/java/com/pagamepobre/api/group/service/GroupPurgeJob.java` following the architecture guideline (scheduled component under `service/schedule` or `config`):
    ```java
    package com.pagamepobre.api.group.service;

    import com.pagamepobre.api.group.repository.GroupRepository;
    import org.slf4j.Logger;
    import org.slf4j.LoggerFactory;
    import org.springframework.scheduling.annotation.Scheduled;
    import org.springframework.stereotype.Component;

    @Component
    public class GroupPurgeJob {

        private static final Logger log = LoggerFactory.getLogger(GroupPurgeJob.class);

        private final GroupRepository groupRepository;

        public GroupPurgeJob(GroupRepository groupRepository) {
            this.groupRepository = groupRepository;
        }

        @Scheduled(cron = "${app.group.purge-cron:0 * * * *}")
        public void purgeExpiredGroups() {
            int deleted = groupRepository.deleteExpired();
            log.info("Group purge complete: {} group(s) deleted", deleted);
        }
    }
    ```
  - Logging only count — no group names, member names, or IDs in the log line (NFR-D2 spirit)
  - `purgeExpiredGroups()` is package-accessible so tests can call it directly without reflection
- [x] **Tests: `GroupLifetimeControllerTest`** (AC: #1, #2)
  - Create `api/src/test/java/com/pagamepobre/api/functional/group/controller/GroupLifetimeControllerTest.java`
  - Same setup: `@SpringBootTest(properties = "app.jwt.secret=test-secret-at-least-32-bytes-ok!")`, `@AutoConfigureMockMvc`, `@BeforeEach` calls `TestDbTruncator.truncateAll(jdbcTemplate)`
  - Test methods:
    1. `new_group_response_includes_ends_at_approximately_30_days_from_now` (AC: #1, #2)
      - Register user → POST /groups → assert `$.endsAt` is a non-null string
      - Parse as `Instant`, assert it is between `now + 29 days` and `now + 31 days`
    2. `list_includes_ends_at_for_each_group` (AC: #2)
      - Register user → POST /groups → GET /groups → assert `$[0].endsAt` is a non-null string
- [x] **Tests: `GroupPurgeJobTest`** (AC: #3, #4, #5)
  - Create `api/src/test/java/com/pagamepobre/api/functional/group/controller/GroupPurgeJobTest.java`
  - Same `@SpringBootTest` + `@BeforeEach` truncation setup; also `@Autowired GroupPurgeJob groupPurgeJob`
  - Test methods:
    1. `purge_deletes_expired_group_and_all_children` (AC: #3)
      - Register user, create group via HTTP, add expense via HTTP
      - JDBC: `UPDATE groups SET ends_at = ? WHERE id = ?` with `Instant.now().minus(1, ChronoUnit.DAYS)`
      - Call `groupPurgeJob.purgeExpiredGroups()` directly
      - Assert via JDBC: `SELECT COUNT(*) FROM groups WHERE id = ?` → 0
      - Assert via JDBC: `SELECT COUNT(*) FROM expenses WHERE group_id = ?` → 0
      - Assert via JDBC: `SELECT COUNT(*) FROM group_members WHERE group_id = ?` → 0
    2. `purge_does_not_delete_active_group` (AC: #4)
      - Register user, create group via HTTP
      - Call `groupPurgeJob.purgeExpiredGroups()` directly
      - Assert via JDBC: group still exists (`COUNT(*) = 1`)
- [x] **Update existing `GroupControllerTest`** (AC: #2)
  - `post_valid_group_returns_201_with_id_name_and_created_at`: add `andExpect(jsonPath("$.endsAt").isString())`
  - `post_valid_group_persists_groups_and_group_members_rows`: add JDBC assertion that `ends_at` is not null in the DB:
    ```java
    assertThat(jdbcTemplate.queryForObject(
        "SELECT ends_at FROM groups WHERE id = ?", Timestamp.class, UUID.fromString(groupId)))
        .isNotNull();
    ```

## Dev Notes

### No read-path filtering needed

This is the core design decision: deleting rows is the enforcement mechanism, not `ends_at > NOW()` filters. The existing read queries (`findById`, `findAllByUserId`, `isMember`, and all expense/balance endpoints) are unchanged in logic. Once the purge job deletes a group, it naturally vanishes from all queries. This avoids scattering expiry logic across the codebase.

### Technical buffer (NFR-D1 compliance)

The purge runs hourly by default — meaning an expired group can linger for up to 1 hour after its `ends_at`. NFR-D1 explicitly allows a "short technical buffer defined in implementation (must be documented, not unbounded)." The comment in `application.yml` on `purge-cron` is that documentation.

### CASCADE chain is complete

Deleting a `groups` row cascades to: `group_members` (V2), `invite_tokens` (V3), `expenses` (V5), `balance_snapshots` (V5). Deleting `expenses` cascades to: `expense_participants` (V5). A single `DELETE FROM groups WHERE ends_at < NOW()` cleans everything.

### `@Value` injection for `Duration`

Spring Boot's `ApplicationConversionService` converts ISO-8601 strings (`P30D`) to `java.time.Duration` automatically when bound via `@Value`. Always include a fallback default. Established project pattern from `JwtService`:

```java
@Value("${app.jwt.access-token-ttl:PT15M}") Duration accessTokenTtl
```

### `@EnableScheduling` placement

Added to `PagamepobreApiApplication`. The cron fires hourly — no test will run long enough for it to interfere. The purge only touches groups where `ends_at < NOW()`, which is never true for groups created during tests (they get `ends_at ≈ now + 30 days`). No special test configuration required.

### `GroupPurgeJob` package placement

Architecture says scheduled components live under `service/schedule` or `config`. Using `com.pagamepobre.api.group.service` keeps it co-located with `CreateGroup`, `GetGroup`, `ListGroups`. If the team prefers a schedule sub-package, `com.pagamepobre.api.group.service.schedule` is also acceptable.

### `TestDbTruncator` — no change needed

No new table is introduced. The existing truncation order is still valid.

### References

- [Source: `_bmad-output/planning-artifacts/epics.md` — Epic 5 Stories 5.1, 5.2]
- [Source: `_bmad-output/planning-artifacts/prd.md` — FR20, NFR-D1, NFR-D2]
- [Source: `api/src/main/resources/db/migration/V2__create_groups_and_members.sql` — CASCADE on `group_members`]
- [Source: `api/src/main/resources/db/migration/V3__add_invite_tokens.sql` — CASCADE on `invite_tokens`]
- [Source: `api/src/main/resources/db/migration/V5__create_expenses.sql` — CASCADE on `expenses`, `balance_snapshots`, `expense_participants`]
- [Source: `api/src/main/resources/application.yml` — config block structure and ISO-8601 duration format]
- [Source: `api/src/main/java/com/pagamepobre/api/group/model/Group.java` — current model]
- [Source: `api/src/main/java/com/pagamepobre/api/group/dto/GroupResponse.java` — current DTO]
- [Source: `api/src/main/java/com/pagamepobre/api/group/repository/GroupRepository.java` — all query sites that need updating]
- [Source: `api/src/main/java/com/pagamepobre/api/group/service/CreateGroup.java` — service and @Value pattern]
- [Source: `api/src/main/java/com/pagamepobre/api/auth/service/JwtService.java` — @Value Duration injection pattern]
- [Source: `api/src/main/java/com/pagamepobre/api/PagamepobreApiApplication.java` — where @EnableScheduling goes]
- [Source: `api/src/test/java/com/pagamepobre/api/functional/group/controller/GroupControllerTest.java` — test class structure and helper methods]
- [Source: `api/src/test/java/com/pagamepobre/api/functional/TestDbTruncator.java` — truncation helper]

## Dev Agent Record

### Agent Model Used

deepseek-v4-pro

### Debug Log References

- V6 migration already existed; created V7__add_group_ends_at.sql instead
- Cron expression fixed from 5-field to 6-field format (`0 0 * * * *` instead of `0 * * * *`) required by Spring 7.0.6
- Expense creation in purge test required 2+ participants; added second registered user

### Completion Notes List

- All 6 acceptance criteria satisfied
- 141 total tests pass (137 existing + 4 new): GroupLifetimeControllerTest (2), GroupPurgeJobTest (2)
- Migration V7 applied: adds ends_at NOT NULL with 30-day backfill and index
- No read-path filters needed — purge handles expiry via CASCADE deletion
- Purge logs only count, no group names/member data (NFR-D2 compliance)
- Technical buffer ≤ 1 hour documented via purge-cron comment (NFR-D1 compliance)

### File List

- `api/src/main/resources/db/migration/V7__add_group_ends_at.sql`
- `api/src/main/java/com/pagamepobre/api/PagamepobreApiApplication.java` (modified)
- `api/src/main/java/com/pagamepobre/api/group/model/Group.java` (modified)
- `api/src/main/java/com/pagamepobre/api/group/dto/GroupResponse.java` (modified)
- `api/src/main/java/com/pagamepobre/api/group/service/CreateGroup.java` (modified)
- `api/src/main/java/com/pagamepobre/api/group/service/GetGroup.java` (modified)
- `api/src/main/java/com/pagamepobre/api/group/service/ListGroups.java` (modified)
- `api/src/main/java/com/pagamepobre/api/group/service/GroupPurgeJob.java` (new)
- `api/src/main/java/com/pagamepobre/api/group/repository/GroupRepository.java` (modified)
- `api/src/main/resources/application.yml` (modified)
- `api/src/test/java/com/pagamepobre/api/functional/group/controller/GroupControllerTest.java` (modified)
- `api/src/test/java/com/pagamepobre/api/functional/group/controller/GroupLifetimeControllerTest.java` (new)
- `api/src/test/java/com/pagamepobre/api/functional/group/controller/GroupPurgeJobTest.java` (new)

