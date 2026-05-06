package com.pagamepobre.api.group.repository;

import com.pagamepobre.api.group.model.Group;
import com.pagamepobre.api.group.model.GroupMember;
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
                INSERT INTO groups (id, name, created_at)
                VALUES (:id, :name, :createdAt)
                """,
            new MapSqlParameterSource()
                .addValue("id", group.id())
                .addValue("name", group.name())
                .addValue("createdAt", Timestamp.from(group.createdAt())));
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
                    "SELECT id, name, created_at FROM groups WHERE id = :id",
                    new MapSqlParameterSource("id", groupId),
                    (rs, n) -> new Group(
                        rs.getObject("id", UUID.class),
                        rs.getString("name"),
                        rs.getTimestamp("created_at").toInstant()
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
                SELECT g.id, g.name, g.created_at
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
                rs.getTimestamp("created_at").toInstant()
            ));
    }
}
