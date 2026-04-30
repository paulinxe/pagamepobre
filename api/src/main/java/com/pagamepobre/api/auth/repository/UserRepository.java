package com.pagamepobre.api.auth.repository;

import com.pagamepobre.api.auth.model.User;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.util.Optional;
import java.util.UUID;

@Repository
public class UserRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public UserRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(User user) {
        jdbc.update("""
                INSERT INTO users (id, password_hash, created_at)
                VALUES (:id, :passwordHash, :createdAt)
                """,
            new MapSqlParameterSource()
                .addValue("id", user.id())
                .addValue("passwordHash", user.passwordHash())
                .addValue("createdAt", Timestamp.from(user.createdAt())));
    }

    public Optional<User> findByIdForAuth(UUID userId) {
        try {
            return Optional.ofNullable(
                jdbc.queryForObject(
                    "SELECT id, password_hash, created_at FROM users WHERE id = :id",
                    new MapSqlParameterSource("id", userId),
                    (rs, n) -> new User(
                        rs.getObject("id", UUID.class),
                        rs.getString("password_hash"),
                        rs.getTimestamp("created_at").toInstant()
                    ))
            );
        } catch (EmptyResultDataAccessException e) {
            return Optional.empty();
        }
    }
}
