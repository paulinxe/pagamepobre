package com.pagamepobre.api.auth.dto;

public enum ApiErrorCode {
    VALIDATION_ERROR,
    REGISTER_USER_ID_NOT_ALLOWED,
    LOGIN_FAILED,
    REFRESH_TOKEN_INVALID,
    UNAUTHORIZED,
    FORBIDDEN,
    NOT_FOUND,
    ALREADY_MEMBER,
    DISPLAY_NAME_TAKEN
}
