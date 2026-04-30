package com.pagamepobre.api.auth.dto;

import java.util.List;

public record ApiErrorResponse(String code, String message, List<ApiErrorDetail> details) {

    public ApiErrorResponse(String code, String message) {
        this(code, message, null);
    }
}
