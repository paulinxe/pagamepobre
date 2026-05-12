package com.pagamepobre.api.functional;

import com.pagamepobre.api.config.RateLimitFilter;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Centralised DB truncation helper for functional tests.
 * <p>
 * All functional tests that hit the real dev database should call
 * {@link #truncateAll(JdbcTemplate)} in their {@code @BeforeEach} method.
 * <p>
 * When a new table is introduced, update the SQL string <strong>only here</strong>.
 */
public final class TestDbTruncator {

    private TestDbTruncator() {
        // utility class
    }

    /**
     * Truncates every application table in FK-safe order.
     * Call this from {@code @BeforeEach} to give each test a clean slate.
     */
    public static void truncateAll(JdbcTemplate jdbcTemplate) {
        jdbcTemplate.execute(
            "TRUNCATE TABLE balance_snapshots, expense_participants, expenses, invite_tokens, group_members, refresh_tokens, groups, users"
        );
        RateLimitFilter.clearBuckets();
    }
}
