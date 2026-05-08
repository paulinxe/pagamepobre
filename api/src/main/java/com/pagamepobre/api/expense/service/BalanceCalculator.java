package com.pagamepobre.api.expense.service;

import com.pagamepobre.api.expense.repository.ExpenseRepository.ExpenseWithAllParticipants;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class BalanceCalculator {

    private BalanceCalculator() {
        // utility class
    }

    public static Map<UUID, Integer> computeNetBalances(List<ExpenseWithAllParticipants> expenses) {
        Map<UUID, Integer> netBalances = new HashMap<>();

        for (ExpenseWithAllParticipants expense : expenses) {
            List<UUID> participantIds = expense.participantIds();
            if (participantIds.isEmpty()) continue;

            int amountCents = expense.amountCents();
            UUID payerId = expense.payerId();

            int share = amountCents / participantIds.size();
            int remainder = amountCents - (share * participantIds.size());

            // Payer paid full amount
            netBalances.merge(payerId, amountCents, Integer::sum);

            // Each participant owes their share + possible extra cent
            for (int i = 0; i < participantIds.size(); i++) {
                int extra = (i < remainder) ? 1 : 0;
                int individualShare = share + extra;
                netBalances.merge(participantIds.get(i), -individualShare, Integer::sum);
            }
        }

        return netBalances;
    }
}
