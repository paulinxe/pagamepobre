package com.pagamepobre.api.expense.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

import java.util.List;

public record CreateExpenseResponse(
    String id,
    String groupId,
    int amountCents,
    String description,
    String payerId,
    List<String> participantIds,
    String idempotencyKey,
    String createdAt,
    @JsonInclude(JsonInclude.Include.ALWAYS) @Nullable String updatedAt
) {
}
