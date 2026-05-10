package com.pagamepobre.api.expense.dto;

import java.util.List;

public record GroupBalancesResponse(List<BalanceEntryResponse> entries) {}
