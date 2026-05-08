package com.pagamepobre.api.unit.group;

import com.pagamepobre.api.expense.repository.ExpenseRepository.ExpenseWithAllParticipants;
import com.pagamepobre.api.expense.service.BalanceCalculator;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class BalanceRecomputeTest {

    private static ExpenseWithAllParticipants expense(UUID expenseId, UUID payerId, int amountCents,
                                                      List<UUID> participantIds) {
        return new ExpenseWithAllParticipants(expenseId, payerId, amountCents, participantIds);
    }

    @Test
    void equal_split_no_remainder() {
        UUID userA = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID userB = UUID.fromString("00000000-0000-0000-0000-000000000002");

        List<ExpenseWithAllParticipants> expenses = List.of(
            expense(UUID.randomUUID(), userA, 1000, List.of(userA, userB))
        );

        Map<UUID, Integer> balances = BalanceCalculator.computeNetBalances(expenses);

        assertThat(balances.get(userA)).isEqualTo(500);
        assertThat(balances.get(userB)).isEqualTo(-500);
        assertThat(balances.values().stream().mapToInt(i -> i).sum()).isEqualTo(0);
    }

    @Test
    void remainder_payer_gets_extra_cent() {
        // A < B < C by UUID
        UUID userA = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID userB = UUID.fromString("00000000-0000-0000-0000-000000000002");
        UUID userC = UUID.fromString("00000000-0000-0000-0000-000000000003");

        List<ExpenseWithAllParticipants> expenses = List.of(
            expense(UUID.randomUUID(), userA, 1000, List.of(userA, userB, userC))
        );

        Map<UUID, Integer> balances = BalanceCalculator.computeNetBalances(expenses);

        // share=333, remainder=1. A (first) gets extra cent.
        assertThat(balances.get(userA)).isEqualTo(666); // +1000 - 334
        assertThat(balances.get(userB)).isEqualTo(-333);
        assertThat(balances.get(userC)).isEqualTo(-333);
        assertThat(balances.values().stream().mapToInt(i -> i).sum()).isEqualTo(0);
    }

    @Test
    void remainder_payer_does_not_get_extra_cent() {
        // B < A < C by UUID
        UUID userB = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID userA = UUID.fromString("00000000-0000-0000-0000-000000000002");
        UUID userC = UUID.fromString("00000000-0000-0000-0000-000000000003");

        List<ExpenseWithAllParticipants> expenses = List.of(
            expense(UUID.randomUUID(), userA, 1000, List.of(userB, userA, userC))
        );

        Map<UUID, Integer> balances = BalanceCalculator.computeNetBalances(expenses);

        // share=333, remainder=1. B (first) gets extra cent.
        assertThat(balances.get(userA)).isEqualTo(667); // +1000 - 333
        assertThat(balances.get(userB)).isEqualTo(-334);
        assertThat(balances.get(userC)).isEqualTo(-333);
        assertThat(balances.values().stream().mapToInt(i -> i).sum()).isEqualTo(0);
    }

    @Test
    void multi_expense_cumulative() {
        // Four users with deterministic ordering: A < B < C < D
        UUID userA = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID userB = UUID.fromString("00000000-0000-0000-0000-000000000002");
        UUID userC = UUID.fromString("00000000-0000-0000-0000-000000000003");
        UUID userD = UUID.fromString("00000000-0000-0000-0000-000000000004");

        List<ExpenseWithAllParticipants> expenses = List.of(
            // Expense 1: A pays, 4 participants, no remainder
            // share = 300, remainder = 0
            // A: +1200 - 300 = +900, B: -300, C: -300, D: -300
            expense(UUID.randomUUID(), userA, 1200, List.of(userA, userB, userC, userD)),

            // Expense 2: B pays, 3 participants, remainder = 1
            // sorted: A, B, C. A gets extra cent.
            // A: -334, B: +1000 - 333 = +667, C: -333
            expense(UUID.randomUUID(), userB, 1000, List.of(userA, userB, userC)),

            // Expense 3: C pays, 3 participants, remainder = 2
            // sorted: B, C, D. B and C get extra cent.
            // B: -267, C: +800 - 267 = +533, D: -266
            expense(UUID.randomUUID(), userC, 800, List.of(userB, userC, userD))
        );

        Map<UUID, Integer> balances = BalanceCalculator.computeNetBalances(expenses);

        // Cumulative:
        // A: +900 - 334 = +566
        // B: -300 + 667 - 267 = +100
        // C: -300 - 333 + 533 = -100
        // D: -300 - 266 = -566
        assertThat(balances.get(userA)).isEqualTo(566);
        assertThat(balances.get(userB)).isEqualTo(100);
        assertThat(balances.get(userC)).isEqualTo(-100);
        assertThat(balances.get(userD)).isEqualTo(-566);
        assertThat(balances.values().stream().mapToInt(i -> i).sum()).isEqualTo(0);
    }

    @Test
    void zero_expenses_returns_empty_map() {
        Map<UUID, Integer> balances = BalanceCalculator.computeNetBalances(Collections.emptyList());
        assertThat(balances).isEmpty();
    }

    @Test
    void single_participant_edge_case() {
        UUID userA = UUID.fromString("00000000-0000-0000-0000-000000000001");

        List<ExpenseWithAllParticipants> expenses = List.of(
            expense(UUID.randomUUID(), userA, 500, List.of(userA))
        );

        Map<UUID, Integer> balances = BalanceCalculator.computeNetBalances(expenses);

        // Payer +500, owes 500. Net = 0.
        assertThat(balances.get(userA)).isEqualTo(0);
        assertThat(balances.values().stream().mapToInt(i -> i).sum()).isEqualTo(0);
    }
}
