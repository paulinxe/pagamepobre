package com.pagamepobre.api.auth.dto;

public record ApiErrorDetail(String field, String message, Object rejectedValue) {}
