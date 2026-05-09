package com.pagamepobre.api.expense.service;

import com.pagamepobre.api.expense.repository.ExpenseRepository;
import com.pagamepobre.api.expense.repository.ExpenseRepository.ExpenseWithAllParticipants;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class BalanceRecomputer {

    private final ExpenseRepository expenseRepository;

    public BalanceRecomputer(ExpenseRepository expenseRepository) {
        this.expenseRepository = expenseRepository;
    }

    public void recompute(UUID groupId) {
        List<ExpenseWithAllParticipants> expenses = expenseRepository.findAllExpensesWithParticipants(groupId);
        Map<UUID, Integer> netBalances = BalanceCalculator.computeNetBalances(expenses);

        expenseRepository.deleteBalanceSnapshotsForGroup(groupId);

        Instant computedAt = Instant.now();
        for (Map.Entry<UUID, Integer> entry : netBalances.entrySet()) {
            expenseRepository.insertBalanceSnapshot(groupId, entry.getKey(), entry.getValue(), computedAt);
        }
    }
}
