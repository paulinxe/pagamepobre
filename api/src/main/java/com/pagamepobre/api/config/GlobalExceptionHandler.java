package com.pagamepobre.api.config;

import com.pagamepobre.api.auth.dto.ApiErrorCode;
import com.pagamepobre.api.auth.dto.ApiErrorDetail;
import com.pagamepobre.api.auth.dto.ApiErrorResponse;
import com.pagamepobre.api.auth.exception.LoginFailedException;
import com.pagamepobre.api.auth.exception.RefreshTokenInvalidException;
import com.pagamepobre.api.auth.exception.RegisterUserIdNotAllowedException;
import com.pagamepobre.api.exception.ForbiddenException;
import com.pagamepobre.api.exception.NotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestCookieException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.List;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponse> handleValidationErrors(MethodArgumentNotValidException ex) {
        List<ApiErrorDetail> details = ex.getBindingResult().getFieldErrors().stream()
            .map(e -> new ApiErrorDetail(e.getField(), e.getDefaultMessage(), null))
            .toList();

        return ResponseEntity.badRequest()
            .body(new ApiErrorResponse(ApiErrorCode.VALIDATION_ERROR.name(), "Request validation failed", details));
    }

    @ExceptionHandler(RegisterUserIdNotAllowedException.class)
    public ResponseEntity<ApiErrorResponse> handleRegisterUserIdNotAllowed(RegisterUserIdNotAllowedException ex) {
        return ResponseEntity.badRequest()
            .body(new ApiErrorResponse(ApiErrorCode.REGISTER_USER_ID_NOT_ALLOWED.name(), ex.getMessage()));
    }

    @ExceptionHandler(LoginFailedException.class)
    public ResponseEntity<ApiErrorResponse> handleLoginFailed(LoginFailedException ex) {
        return ResponseEntity.badRequest()
            .body(new ApiErrorResponse(ApiErrorCode.LOGIN_FAILED.name(), ex.getMessage()));
    }

    @ExceptionHandler(RefreshTokenInvalidException.class)
    public ResponseEntity<ApiErrorResponse> handleRefreshTokenInvalid(RefreshTokenInvalidException ex) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
            .body(new ApiErrorResponse(ApiErrorCode.REFRESH_TOKEN_INVALID.name(), ex.getMessage()));
    }

    @ExceptionHandler(MissingRequestCookieException.class)
    public ResponseEntity<ApiErrorResponse> handleMissingRefreshCookie() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
            .body(new ApiErrorResponse(ApiErrorCode.REFRESH_TOKEN_INVALID.name(), "Refresh token is invalid, expired, or revoked"));
    }

    @ExceptionHandler(ForbiddenException.class)
    public ResponseEntity<ApiErrorResponse> handleForbidden(ForbiddenException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
            .body(new ApiErrorResponse(ApiErrorCode.FORBIDDEN.name(), ex.getMessage()));
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiErrorResponse> handleAccessDenied(AccessDeniedException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
            .body(new ApiErrorResponse(ApiErrorCode.FORBIDDEN.name(), ex.getMessage()));
    }

    @ExceptionHandler(NotFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleNotFound(NotFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
            .body(new ApiErrorResponse(ApiErrorCode.NOT_FOUND.name(), ex.getMessage()));
    }
}
