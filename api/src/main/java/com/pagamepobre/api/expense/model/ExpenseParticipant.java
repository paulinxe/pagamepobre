package com.pagamepobre.api.expense.model;

import java.util.UUID;

public record ExpenseParticipant(
    UUID id,
    UUID expenseId,
    UUID memberId
) {
}
