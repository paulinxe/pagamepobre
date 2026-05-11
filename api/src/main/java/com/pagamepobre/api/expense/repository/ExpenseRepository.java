package com.pagamepobre.api.expense.repository;

import com.pagamepobre.api.expense.model.Expense;
import com.pagamepobre.api.expense.model.ExpenseParticipant;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import org.jspecify.annotations.Nullable;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Repository
public class ExpenseRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public ExpenseRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void createExpense(Expense expense) {
        jdbc.update("""
                INSERT INTO expenses (id, group_id, payer_id, amount_cents, description, created_by, idempotency_key, created_at)
                VALUES (:id, :groupId, :payerId, :amountCents, :description, :createdBy, :idempotencyKey, :createdAt)
                """,
            new MapSqlParameterSource()
                .addValue("id", expense.id())
                .addValue("groupId", expense.groupId())
                .addValue("payerId", expense.payerId())
                .addValue("amountCents", expense.amountCents())
                .addValue("description", expense.description())
                .addValue("createdBy", expense.createdBy())
                .addValue("idempotencyKey", expense.idempotencyKey())
                .addValue("createdAt", Timestamp.from(expense.createdAt())));
    }

    public Optional<Expense> findByIdempotencyKey(String idempotencyKey) {
        List<Expense> results = jdbc.query(
            """
                SELECT id, group_id, payer_id, amount_cents, description, created_by, idempotency_key, created_at
                FROM expenses WHERE idempotency_key = :idempotencyKey
                """,
            new MapSqlParameterSource("idempotencyKey", idempotencyKey),
            (rs, rowNum) -> new Expense(
                rs.getObject("id", UUID.class),
                rs.getObject("group_id", UUID.class),
                rs.getObject("payer_id", UUID.class),
                rs.getInt("amount_cents"),
                rs.getString("description"),
                rs.getObject("created_by", UUID.class),
                rs.getString("idempotency_key"),
                rs.getTimestamp("created_at").toInstant(),
                null
            ));
        return results.isEmpty() ? Optional.empty() : Optional.of(results.get(0));
    }

    public void addParticipant(ExpenseParticipant participant) {
        jdbc.update("""
                INSERT INTO expense_participants (id, expense_id, member_id)
                VALUES (:id, :expenseId, :memberId)
                """,
            new MapSqlParameterSource()
                .addValue("id", participant.id())
                .addValue("expenseId", participant.expenseId())
                .addValue("memberId", participant.memberId()));
    }

    public Optional<Expense> findById(UUID expenseId) {
        List<Expense> results = jdbc.query(
            """
                SELECT id, group_id, payer_id, amount_cents, description, created_by, idempotency_key, created_at
                FROM expenses WHERE id = :id
                """,
            new MapSqlParameterSource("id", expenseId),
            (rs, rowNum) -> new Expense(
                rs.getObject("id", UUID.class),
                rs.getObject("group_id", UUID.class),
                rs.getObject("payer_id", UUID.class),
                rs.getInt("amount_cents"),
                rs.getString("description"),
                rs.getObject("created_by", UUID.class),
                rs.getString("idempotency_key"),
                rs.getTimestamp("created_at").toInstant(),
                null
            ));
        return results.isEmpty() ? Optional.empty() : Optional.of(results.get(0));
    }

    public List<ExpenseParticipant> findParticipantsByExpenseId(UUID expenseId) {
        return jdbc.query(
            """
                SELECT id, expense_id, member_id
                FROM expense_participants WHERE expense_id = :expenseId
                """,
            new MapSqlParameterSource("expenseId", expenseId),
            (rs, rowNum) -> new ExpenseParticipant(
                rs.getObject("id", UUID.class),
                rs.getObject("expense_id", UUID.class),
                rs.getObject("member_id", UUID.class)
            ));
    }

    public List<ExpenseWithAllParticipants> findAllExpensesWithParticipants(UUID groupId) {
        List<ExpenseWithParticipants> rows = jdbc.query(
            """
                SELECT e.id as expense_id, e.payer_id, e.amount_cents,
                       ep.member_id as participant_member_id
                FROM expenses e
                LEFT JOIN expense_participants ep ON e.id = ep.expense_id
                WHERE e.group_id = :groupId
                ORDER BY e.created_at DESC
                """,
            new MapSqlParameterSource("groupId", groupId),
            (rs, rowNum) -> new ExpenseWithParticipants(
                rs.getObject("expense_id", UUID.class),
                rs.getObject("payer_id", UUID.class),
                rs.getInt("amount_cents"),
                rs.getObject("participant_member_id", UUID.class)
            ));

        Map<UUID, List<ExpenseWithParticipants>> byExpense = new java.util.LinkedHashMap<>();
        for (ExpenseWithParticipants row : rows) {
            byExpense.computeIfAbsent(row.expenseId(), k -> new ArrayList<>()).add(row);
        }

        List<ExpenseWithAllParticipants> expenses = new ArrayList<>();
        for (List<ExpenseWithParticipants> expenseRows : byExpense.values()) {
            if (expenseRows.isEmpty()) continue;
            ExpenseWithParticipants first = expenseRows.get(0);
            List<UUID> participantIds = expenseRows.stream()
                .map(ExpenseWithParticipants::participantMemberId)
                .filter(uid -> uid != null)
                .sorted()
                .toList();
            expenses.add(new ExpenseWithAllParticipants(
                first.expenseId(), first.payerId(), first.amountCents(), participantIds
            ));
        }
        return expenses;
    }

    public boolean areAllApprovedMembers(UUID groupId, List<UUID> memberIds) {
        if (memberIds.isEmpty()) {
            return true;
        }
        Integer count = jdbc.queryForObject(
            """
                SELECT COUNT(DISTINCT id) FROM group_members
                WHERE group_id = :groupId AND id IN (:memberIds) AND status = 'approved'
                """,
            new MapSqlParameterSource()
                .addValue("groupId", groupId)
                .addValue("memberIds", memberIds),
            Integer.class);
        return count != null && count == memberIds.size();
    }

    public void deleteBalanceSnapshotsForGroup(UUID groupId) {
        jdbc.update(
            "DELETE FROM balance_snapshots WHERE group_id = :groupId",
            new MapSqlParameterSource("groupId", groupId));
    }

    public void insertBalanceSnapshot(UUID groupId, UUID memberId, int netBalanceCents, Instant computedAt) {
        jdbc.update("""
                INSERT INTO balance_snapshots (id, group_id, member_id, net_balance_cents, computed_at)
                VALUES (:id, :groupId, :memberId, :netBalanceCents, :computedAt)
                ON CONFLICT (group_id, member_id) DO UPDATE
                SET net_balance_cents = :netBalanceCents, computed_at = :computedAt
                """,
            new MapSqlParameterSource()
                .addValue("id", UUID.randomUUID())
                .addValue("groupId", groupId)
                .addValue("memberId", memberId)
                .addValue("netBalanceCents", netBalanceCents)
                .addValue("computedAt", Timestamp.from(computedAt)));
    }

    public List<BalanceSnapshotEntry> findBalanceSnapshotsWithDisplayNames(UUID groupId) {
        return jdbc.query(
            """
                SELECT bs.member_id, gm.display_name, bs.net_balance_cents
                FROM balance_snapshots bs
                JOIN group_members gm ON gm.id = bs.member_id
                WHERE bs.group_id = :groupId
                ORDER BY bs.net_balance_cents DESC
                """,
            new MapSqlParameterSource("groupId", groupId),
            (rs, rowNum) -> new BalanceSnapshotEntry(
                rs.getObject("member_id", UUID.class),
                rs.getString("display_name"),
                rs.getInt("net_balance_cents")
            ));
    }

    public List<ExpensePageRow> findExpensesPage(UUID groupId, int limit, @Nullable Instant cursorAt) {
        if (cursorAt != null) {
            return jdbc.query(
                """
                    SELECT e.id, e.group_id, e.payer_id, e.amount_cents, e.description, e.created_at,
                           gm.display_name AS payer_display_name, e.updated_at
                    FROM expenses e
                    LEFT JOIN group_members gm ON gm.id = e.payer_id
                    WHERE e.group_id = :groupId
                      AND e.created_at < :cursorAt
                    ORDER BY e.created_at DESC
                    LIMIT :limit
                    """,
                new MapSqlParameterSource()
                    .addValue("groupId", groupId)
                    .addValue("cursorAt", Timestamp.from(cursorAt))
                    .addValue("limit", limit),
                (rs, rowNum) -> new ExpensePageRow(
                    rs.getObject("id", UUID.class),
                    rs.getObject("group_id", UUID.class),
                    rs.getObject("payer_id", UUID.class),
                    rs.getString("payer_display_name"),
                    rs.getInt("amount_cents"),
                    rs.getString("description"),
                    rs.getTimestamp("created_at").toInstant(),
                    rs.getTimestamp("updated_at") != null ? rs.getTimestamp("updated_at").toInstant() : null
                ));
        }
        return jdbc.query(
            """
                SELECT e.id, e.group_id, e.payer_id, e.amount_cents, e.description, e.created_at,
                       gm.display_name AS payer_display_name, e.updated_at
                FROM expenses e
                LEFT JOIN group_members gm ON gm.id = e.payer_id
                WHERE e.group_id = :groupId
                ORDER BY e.created_at DESC
                LIMIT :limit
                """,
            new MapSqlParameterSource()
                .addValue("groupId", groupId)
                .addValue("limit", limit),
            (rs, rowNum) -> new ExpensePageRow(
                rs.getObject("id", UUID.class),
                rs.getObject("group_id", UUID.class),
                rs.getObject("payer_id", UUID.class),
                rs.getString("payer_display_name"),
                rs.getInt("amount_cents"),
                rs.getString("description"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at") != null ? rs.getTimestamp("updated_at").toInstant() : null
            ));
    }

    public Map<UUID, List<UUID>> findParticipantsByExpenseIds(List<UUID> expenseIds) {
        if (expenseIds.isEmpty()) {
            return Map.of();
        }
        List<Object[]> rows = jdbc.query(
            "SELECT expense_id, member_id FROM expense_participants WHERE expense_id IN (:expenseIds)",
            new MapSqlParameterSource("expenseIds", expenseIds),
            (rs, rowNum) -> new Object[]{
                rs.getObject("expense_id", UUID.class),
                rs.getObject("member_id", UUID.class)
            });
        Map<UUID, List<UUID>> result = new LinkedHashMap<>();
        for (Object[] row : rows) {
            UUID expenseId = (UUID) row[0];
            UUID memberId = (UUID) row[1];
            result.computeIfAbsent(expenseId, k -> new ArrayList<>()).add(memberId);
        }
        return result;
    }

    public record ExpenseWithAllParticipants(
        UUID expenseId,
        UUID payerId,
        int amountCents,
        List<UUID> participantIds
    ) {
    }

    private record ExpenseWithParticipants(
        UUID expenseId,
        UUID payerId,
        int amountCents,
        UUID participantMemberId
    ) {
    }

    public record ExpensePageRow(UUID id, UUID groupId, UUID payerId, @Nullable String payerDisplayName,
                                  int amountCents, String description, Instant createdAt, @Nullable Instant updatedAt) {
    }

    public record BalanceSnapshotEntry(UUID memberId, String displayName, int netBalanceCents) {
    }

    public void updateExpenseFields(UUID expenseId, UUID payerId, int amountCents, String description, Instant updatedAt) {
        jdbc.update("""
                UPDATE expenses
                SET payer_id = :payerId, amount_cents = :amountCents,
                    description = :description, updated_at = :updatedAt
                WHERE id = :expenseId
                """,
            new MapSqlParameterSource()
                .addValue("expenseId", expenseId)
                .addValue("payerId", payerId)
                .addValue("amountCents", amountCents)
                .addValue("description", description)
                .addValue("updatedAt", Timestamp.from(updatedAt)));
    }

    public void deleteParticipantsForExpense(UUID expenseId) {
        jdbc.update(
            "DELETE FROM expense_participants WHERE expense_id = :expenseId",
            new MapSqlParameterSource("expenseId", expenseId));
    }

    public void deleteExpense(UUID expenseId) {
        jdbc.update(
            "DELETE FROM expenses WHERE id = :expenseId",
            new MapSqlParameterSource("expenseId", expenseId));
    }

    public long sumAmountCentsByGroupId(UUID groupId) {
        Long result = jdbc.queryForObject(
            "SELECT COALESCE(SUM(amount_cents), 0) FROM expenses WHERE group_id = :groupId",
            new MapSqlParameterSource("groupId", groupId),
            Long.class);
        return result != null ? result : 0L;
    }

    public Optional<Expense> findByIdInGroup(UUID expenseId, UUID groupId) {
        List<Expense> results = jdbc.query(
            """
                SELECT id, group_id, payer_id, amount_cents, description, created_by, idempotency_key, created_at, updated_at
                FROM expenses WHERE id = :expenseId AND group_id = :groupId
                """,
            new MapSqlParameterSource()
                .addValue("expenseId", expenseId)
                .addValue("groupId", groupId),
            (rs, rowNum) -> new Expense(
                rs.getObject("id", UUID.class),
                rs.getObject("group_id", UUID.class),
                rs.getObject("payer_id", UUID.class),
                rs.getInt("amount_cents"),
                rs.getString("description"),
                rs.getObject("created_by", UUID.class),
                rs.getString("idempotency_key"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at") != null ? rs.getTimestamp("updated_at").toInstant() : null
            ));
        return results.isEmpty() ? Optional.empty() : Optional.of(results.get(0));
    }
}
