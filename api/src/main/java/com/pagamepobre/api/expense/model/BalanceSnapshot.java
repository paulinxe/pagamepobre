package com.pagamepobre.api.expense.model;

import java.time.Instant;
import java.util.UUID;

public record BalanceSnapshot(
    UUID id,
    UUID groupId,
    UUID userId,
    int netBalanceCents,
    Instant computedAt
) {
}
