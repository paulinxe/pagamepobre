package com.pagamepobre.api.expense.dto;

public record BalanceEntryResponse(
    String memberId,
    String displayName,
    int netBalanceCents
) {}
