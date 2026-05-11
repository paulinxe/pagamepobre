package com.pagamepobre.api.group.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AddGhostMemberRequest(
    @NotBlank @Size(min = 2, max = 50) String displayName
) {}
