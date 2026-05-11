package com.pagamepobre.api.group.dto;

import jakarta.validation.constraints.NotBlank;

public record ClaimGhostMemberRequest(@NotBlank String memberId) {}
