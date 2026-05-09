package com.pagamepobre.api.expense.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

public record UpdateExpenseRequest(
    @NotBlank String payerId,
    @Positive int amountCents,
    @NotBlank @Size(min = 1, max = 200) String description,
    @NotEmpty @Size(min = 2) List<String> participantIds
) {
}
