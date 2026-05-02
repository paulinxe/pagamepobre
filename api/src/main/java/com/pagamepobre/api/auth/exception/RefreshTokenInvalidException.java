package com.pagamepobre.api.auth.exception;

public class RefreshTokenInvalidException extends RuntimeException {

    public RefreshTokenInvalidException() {
        super("Refresh token is invalid, expired, or revoked");
    }
}
