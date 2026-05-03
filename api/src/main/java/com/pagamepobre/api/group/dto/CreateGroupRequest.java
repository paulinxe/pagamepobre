package com.pagamepobre.api.group.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateGroupRequest(
    @NotBlank @Size(min = 2, max = 50) String name,
    @NotBlank @Size(min = 2, max = 50) String displayName
) {}
