package com.pagamepobre.api.expense.dto;

import org.jspecify.annotations.Nullable;

import java.util.List;

public record ExpenseListItem(
    String id,
    String groupId,
    String payerId,
    @Nullable String payerDisplayName,
    int amountCents,
    String description,
    List<String> participantIds,
    String createdAt
) {
}