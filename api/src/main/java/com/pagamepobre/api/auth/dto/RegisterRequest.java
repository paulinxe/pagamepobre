package com.pagamepobre.api.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * First-visit registration request. Only {@code password} is accepted from the client.
 * {@code userId} is captured here solely to power the guard in Story 1.2 (AC #4):
 * if the client erroneously sends a userId, the controller throws
 * {@link com.pagamepobre.api.auth.exception.RegisterUserIdNotAllowedException}.
 * The returning-user branch (userId + password) is implemented in Story 1.4.
 */
public record RegisterRequest(
    String userId,

    @NotBlank
    @Size(min = 8, max = 64)
    String password
) {}
