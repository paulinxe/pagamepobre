package com.pagamepobre.api.expense.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

import java.util.List;

public record ListExpensesResponse(
    List<ExpenseListItem> items,
    @JsonInclude(JsonInclude.Include.ALWAYS) @Nullable String nextCursor,
    long totalAmountCents
) {
}