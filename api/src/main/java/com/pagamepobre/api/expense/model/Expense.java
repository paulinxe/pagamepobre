package com.pagamepobre.api.expense.model;

import java.time.Instant;
import java.util.UUID;

public record Expense(
    UUID id,
    UUID groupId,
    UUID payerId,
    int amountCents,
    String description,
    UUID createdBy,
    String idempotencyKey,
    Instant createdAt
) {
}
