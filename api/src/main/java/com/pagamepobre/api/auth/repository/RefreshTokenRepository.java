package com.pagamepobre.api.auth.repository;

import com.pagamepobre.api.auth.model.RefreshToken;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;

@Repository
public class RefreshTokenRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public RefreshTokenRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(RefreshToken token) {
        jdbc.update("""
                INSERT INTO refresh_tokens (id, user_id, family_id, token_hash, issued_at, expires_at, revoked_at)
                VALUES (:id, :userId, :familyId, :tokenHash, :issuedAt, :expiresAt, :revokedAt)
                """,
            new MapSqlParameterSource()
                .addValue("id", token.id())
                .addValue("userId", token.userId())
                .addValue("familyId", token.familyId())
                .addValue("tokenHash", token.tokenHash())
                .addValue("issuedAt", Timestamp.from(token.issuedAt()))
                .addValue("expiresAt", Timestamp.from(token.expiresAt()))
                .addValue("revokedAt", token.revokedAt() != null ? Timestamp.from(token.revokedAt()) : null));
    }
}
