package com.pagamepobre.api.group.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record JoinRequest(
    @NotBlank
    @Size(min = 2, max = 50, message = "Display name must be between 2 and 50 characters")
    String displayName
) {}
