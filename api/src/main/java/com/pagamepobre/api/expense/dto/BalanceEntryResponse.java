package com.pagamepobre.api.expense.dto;

public record BalanceEntryResponse(
    String userId,
    String displayName,
    int netBalanceCents
) {}
