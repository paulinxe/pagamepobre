package com.pagamepobre.api.expense.dto;

import java.util.List;

public record UpdateExpenseResponse(
    String id,
    String groupId,
    int amountCents,
    String description,
    String payerId,
    List<String> participantIds,
    String createdAt,
    String updatedAt
) {
}
