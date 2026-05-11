package com.pagamepobre.api.group.repository;

import com.pagamepobre.api.group.model.Group;
import com.pagamepobre.api.group.model.GroupMember;
import com.pagamepobre.api.group.model.RosterEntry;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class GroupRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public GroupRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void create(Group group) {
        jdbc.update("""
                INSERT INTO groups (id, name, created_at, ends_at)
                VALUES (:id, :name, :createdAt, :endsAt)
                """,
            new MapSqlParameterSource()
                .addValue("id", group.id())
                .addValue("name", group.name())
                .addValue("createdAt", Timestamp.from(group.createdAt()))
                .addValue("endsAt", Timestamp.from(group.endsAt())));
    }

    public void addMember(GroupMember member) {
        jdbc.update("""
                INSERT INTO group_members (id, group_id, user_id, status, display_name, joined_at)
                VALUES (:id, :groupId, :userId, :status, :displayName, :joinedAt)
                """,
            new MapSqlParameterSource()
                .addValue("id", member.id())
                .addValue("groupId", member.groupId())
                .addValue("userId", member.userId())
                .addValue("status", member.status())
                .addValue("displayName", member.displayName())
                .addValue("joinedAt", Timestamp.from(member.joinedAt())));
    }

    public Optional<Group> findById(UUID groupId) {
        try {
            return Optional.ofNullable(
                jdbc.queryForObject(
                    "SELECT id, name, created_at, ends_at FROM groups WHERE id = :id",
                    new MapSqlParameterSource("id", groupId),
                    (rs, n) -> new Group(
                        rs.getObject("id", UUID.class),
                        rs.getString("name"),
                        rs.getTimestamp("created_at").toInstant(),
                        rs.getTimestamp("ends_at").toInstant()
                    ))
            );
        } catch (EmptyResultDataAccessException e) {
            return Optional.empty();
        }
    }

    public boolean isMember(UUID groupId, UUID userId) {
        Integer count = jdbc.queryForObject(
            "SELECT COUNT(*) FROM group_members WHERE group_id = :groupId AND user_id = :userId AND status = 'approved'",
            new MapSqlParameterSource()
                .addValue("groupId", groupId)
                .addValue("userId", userId),
            Integer.class);
        return count != null && count > 0;
    }

    public Optional<String> findMembershipStatus(UUID groupId, UUID userId) {
        try {
            return Optional.ofNullable(
                jdbc.queryForObject(
                    """
                        SELECT status FROM group_members
                        WHERE group_id = :groupId AND user_id = :userId
                        """,
                    new MapSqlParameterSource()
                        .addValue("groupId", groupId)
                        .addValue("userId", userId),
                    String.class)
            );
        } catch (EmptyResultDataAccessException e) {
            return Optional.empty();
        }
    }

    public void addPendingMember(UUID groupId, UUID userId, String displayName) {
        jdbc.update("""
                INSERT INTO group_members (id, group_id, user_id, status, display_name, joined_at)
                VALUES (:id, :groupId, :userId, 'pending', :displayName, :joinedAt)
                """,
            new MapSqlParameterSource()
                .addValue("id", UUID.randomUUID())
                .addValue("groupId", groupId)
                .addValue("userId", userId)
                .addValue("displayName", displayName)
                .addValue("joinedAt", Timestamp.from(Instant.now())));
    }

    public List<Group> findAllByUserId(UUID userId) {
        return jdbc.query(
            """
                SELECT g.id, g.name, g.created_at, g.ends_at
                FROM groups g
                JOIN group_members gm ON g.id = gm.group_id
                WHERE gm.user_id = :userId
                  AND gm.status = 'approved'
                ORDER BY g.created_at DESC
                """,
            new MapSqlParameterSource("userId", userId),
            (rs, n) -> new Group(
                rs.getObject("id", UUID.class),
                rs.getString("name"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("ends_at").toInstant()
            ));
    }

    public List<GroupMember> findPendingMembers(UUID groupId) {
        return jdbc.query(
            """
                SELECT id, group_id, user_id, status, display_name, joined_at
                FROM group_members
                WHERE group_id = :groupId AND status = 'pending'
                ORDER BY joined_at ASC
                """,
            new MapSqlParameterSource("groupId", groupId),
            (rs, n) -> new GroupMember(
                rs.getObject("id", UUID.class),
                rs.getObject("group_id", UUID.class),
                rs.getObject("user_id", UUID.class),
                rs.getString("status"),
                rs.getString("display_name"),
                rs.getTimestamp("joined_at").toInstant()
            ));
    }

    public int approveMember(UUID memberId, UUID groupId) {
        return jdbc.update(
            """
                UPDATE group_members
                SET status = 'approved'
                WHERE id = :memberId AND group_id = :groupId AND status = 'pending'
                """,
            new MapSqlParameterSource()
                .addValue("memberId", memberId)
                .addValue("groupId", groupId));
    }

    public int declineMember(UUID memberId, UUID groupId) {
        return jdbc.update(
            """
                DELETE FROM group_members
                WHERE id = :memberId AND group_id = :groupId AND status = 'pending'
                """,
            new MapSqlParameterSource()
                .addValue("memberId", memberId)
                .addValue("groupId", groupId));
    }

    public List<RosterEntry> findApprovedMembers(UUID groupId) {
        return jdbc.query(
            """
                SELECT id, user_id, display_name, joined_at
                FROM group_members
                WHERE group_id = :groupId AND status = 'approved'
                ORDER BY joined_at ASC
                """,
            new MapSqlParameterSource("groupId", groupId),
            (rs, n) -> new RosterEntry(
                rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class),
                rs.getString("display_name"),
                rs.getTimestamp("joined_at").toInstant()
            ));
    }

    public UUID addGhostMember(UUID groupId, String displayName) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO group_members (id, group_id, user_id, status, display_name, joined_at)
                VALUES (:id, :groupId, NULL, 'approved', :displayName, :joinedAt)
                """,
            new MapSqlParameterSource()
                .addValue("id", id)
                .addValue("groupId", groupId)
                .addValue("displayName", displayName)
                .addValue("joinedAt", Timestamp.from(Instant.now())));
        return id;
    }

    public List<RosterEntry> findUnlinkedMembers(UUID groupId) {
        return jdbc.query(
            """
                SELECT id, NULL AS user_id, display_name, joined_at
                FROM group_members
                WHERE group_id = :groupId AND user_id IS NULL AND status = 'approved'
                ORDER BY joined_at ASC
                """,
            new MapSqlParameterSource("groupId", groupId),
            (rs, n) -> new RosterEntry(
                rs.getObject("id", UUID.class),
                null,
                rs.getString("display_name"),
                rs.getTimestamp("joined_at").toInstant()
            ));
    }

    public int claimGhostMember(UUID memberId, UUID groupId, UUID userId) {
        return jdbc.update("""
                UPDATE group_members
                SET user_id = :userId
                WHERE id = :memberId AND group_id = :groupId AND user_id IS NULL
                """,
            new MapSqlParameterSource()
                .addValue("memberId", memberId)
                .addValue("groupId", groupId)
                .addValue("userId", userId));
    }

    public boolean isMemberById(UUID groupId, UUID memberId) {
        Integer count = jdbc.queryForObject(
            "SELECT COUNT(*) FROM group_members WHERE id = :memberId AND group_id = :groupId AND status = 'approved'",
            new MapSqlParameterSource()
                .addValue("memberId", memberId)
                .addValue("groupId", groupId),
            Integer.class);
        return count != null && count > 0;
    }

    public int deleteExpired() {
        return jdbc.update(
            "DELETE FROM groups WHERE ends_at < NOW()",
            new MapSqlParameterSource());
    }

    public Optional<GroupMember> findMemberById(UUID memberId, UUID groupId) {
        try {
            return Optional.ofNullable(
                jdbc.queryForObject(
                    """
                        SELECT id, group_id, user_id, status, display_name, joined_at
                        FROM group_members WHERE id = :memberId AND group_id = :groupId
                        """,
                    new MapSqlParameterSource()
                        .addValue("memberId", memberId)
                        .addValue("groupId", groupId),
                    (rs, n) -> new GroupMember(
                        rs.getObject("id", UUID.class),
                        rs.getObject("group_id", UUID.class),
                        rs.getObject("user_id", UUID.class),
                        rs.getString("status"),
                        rs.getString("display_name"),
                        rs.getTimestamp("joined_at").toInstant()
                    ))
            );
        } catch (EmptyResultDataAccessException e) {
            return Optional.empty();
        }
    }
}
