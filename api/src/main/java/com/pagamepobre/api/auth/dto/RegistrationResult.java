package com.pagamepobre.api.auth.dto;

/**
 * Internal service result — never serialised to HTTP.
 * The controller uses {@code refreshTokenPlaintext} to build the Set-Cookie header
 * and places {@code userId} + {@code accessToken} in the JSON body via {@link RegisterResponse}.
 */
public record RegistrationResult(String userId, String accessToken, String refreshTokenPlaintext) {}
