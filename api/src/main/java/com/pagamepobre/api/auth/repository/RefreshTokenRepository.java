package com.pagamepobre.api.auth.repository;

import com.pagamepobre.api.auth.model.RefreshToken;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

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

    // Returns the token regardless of revoked_at so theft detection can inspect it.
    public Optional<RefreshToken> findByTokenHash(String tokenHash) {
        List<RefreshToken> rows = jdbc.query("""
                SELECT id, user_id, family_id, token_hash, issued_at, expires_at, revoked_at
                FROM refresh_tokens
                WHERE token_hash = :tokenHash
                """,
            new MapSqlParameterSource("tokenHash", tokenHash),
            RefreshTokenRepository::mapRow);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    public void revokeById(UUID id, Instant revokedAt) {
        jdbc.update("""
                UPDATE refresh_tokens SET revoked_at = :revokedAt WHERE id = :id
                """,
            new MapSqlParameterSource()
                .addValue("id", id)
                .addValue("revokedAt", Timestamp.from(revokedAt)));
    }

    // Revokes all non-revoked tokens for a user across all families (re-authentication hygiene).
    public void revokeAllActiveForUser(UUID userId, Instant revokedAt) {
        jdbc.update("""
                UPDATE refresh_tokens SET revoked_at = :revokedAt
                WHERE user_id = :userId AND revoked_at IS NULL
                """,
            new MapSqlParameterSource()
                .addValue("userId", userId)
                .addValue("revokedAt", Timestamp.from(revokedAt)));
    }

    // Revokes all non-revoked tokens in a family (theft detection).
    public void revokeFamilyByFamilyId(UUID familyId, Instant revokedAt) {
        jdbc.update("""
                UPDATE refresh_tokens SET revoked_at = :revokedAt
                WHERE family_id = :familyId AND revoked_at IS NULL
                """,
            new MapSqlParameterSource()
                .addValue("familyId", familyId)
                .addValue("revokedAt", Timestamp.from(revokedAt)));
    }

    private static RefreshToken mapRow(ResultSet rs, int rowNum) throws SQLException {
        Timestamp revokedAt = rs.getTimestamp("revoked_at");
        return new RefreshToken(
            rs.getObject("id", UUID.class),
            rs.getObject("user_id", UUID.class),
            rs.getObject("family_id", UUID.class),
            rs.getString("token_hash"),
            rs.getTimestamp("issued_at").toInstant(),
            rs.getTimestamp("expires_at").toInstant(),
            revokedAt != null ? revokedAt.toInstant() : null
        );
    }
}
