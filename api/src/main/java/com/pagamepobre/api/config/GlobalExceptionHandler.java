package com.pagamepobre.api.config;

import com.pagamepobre.api.auth.dto.ApiErrorCode;
import com.pagamepobre.api.auth.dto.ApiErrorDetail;
import com.pagamepobre.api.auth.dto.ApiErrorResponse;
import com.pagamepobre.api.auth.exception.RegisterUserIdNotAllowedException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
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
}
