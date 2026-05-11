package com.pagamepobre.api.group.repository;

import com.pagamepobre.api.group.model.InvitePreview;
import java.util.List;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public class InviteTokenRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public InviteTokenRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<String> findTokenByGroupId(UUID groupId) {
        try {
            return Optional.ofNullable(
                jdbc.queryForObject(
                    "SELECT token FROM invite_tokens WHERE group_id = :groupId",
                    new MapSqlParameterSource("groupId", groupId),
                    String.class)
            );
        } catch (EmptyResultDataAccessException e) {
            return Optional.empty();
        }
    }

    public void save(UUID groupId, String token) {
        jdbc.update("""
                INSERT INTO invite_tokens (id, group_id, token, created_at)
                VALUES (:id, :groupId, :token, NOW())
                """,
            new MapSqlParameterSource()
                .addValue("id", UUID.randomUUID())
                .addValue("groupId", groupId)
                .addValue("token", token));
    }

    public Optional<InvitePreview> findGroupByToken(String token) {
        try {
            return Optional.ofNullable(
                jdbc.queryForObject(
                    """
                        SELECT g.id AS group_id, g.name AS group_name
                        FROM invite_tokens it
                        JOIN groups g ON g.id = it.group_id
                        WHERE it.token = :token
                        """,
                    new MapSqlParameterSource("token", token),
                    (rs, rowNum) -> new InvitePreview(
                        UUID.fromString(rs.getString("group_id")),
                        rs.getString("group_name"),
                        List.of()
                    ))
            );
        } catch (EmptyResultDataAccessException e) {
            return Optional.empty();
        }
    }

    /**
     * Atomically inserts a new token or returns the existing one if the group
     * already has a token. Uses ON CONFLICT to eliminate the read-then-write
     * race condition between concurrent callers.
     */
    public String saveOrGet(UUID groupId, String token) {
        return jdbc.queryForObject(
            """
                INSERT INTO invite_tokens (id, group_id, token, created_at)
                VALUES (:id, :groupId, :token, NOW())
                ON CONFLICT (group_id) DO UPDATE SET token = invite_tokens.token
                RETURNING token
                """,
            new MapSqlParameterSource()
                .addValue("id", UUID.randomUUID())
                .addValue("groupId", groupId)
                .addValue("token", token),
            String.class);
    }
}
