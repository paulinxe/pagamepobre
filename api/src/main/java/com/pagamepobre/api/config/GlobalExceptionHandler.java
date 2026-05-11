package com.pagamepobre.api.config;

import com.pagamepobre.api.auth.dto.ApiErrorCode;
import com.pagamepobre.api.auth.dto.ApiErrorDetail;
import com.pagamepobre.api.auth.dto.ApiErrorResponse;
import com.pagamepobre.api.auth.exception.LoginFailedException;
import com.pagamepobre.api.auth.exception.RefreshTokenInvalidException;
import com.pagamepobre.api.auth.exception.RegisterUserIdNotAllowedException;
import com.pagamepobre.api.exception.AlreadyMemberException;
import com.pagamepobre.api.exception.DisplayNameTakenException;
import com.pagamepobre.api.exception.ForbiddenException;
import com.pagamepobre.api.exception.GhostMemberAlreadyClaimedException;
import com.pagamepobre.api.exception.NotFoundException;
import com.pagamepobre.api.exception.PendingJoinExistsException;
import org.springframework.dao.DuplicateKeyException;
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

    @ExceptionHandler(AlreadyMemberException.class)
    public ResponseEntity<ApiErrorResponse> handleAlreadyMember(AlreadyMemberException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(new ApiErrorResponse(ApiErrorCode.ALREADY_MEMBER.name(), ex.getMessage()));
    }

    @ExceptionHandler(DisplayNameTakenException.class)
    public ResponseEntity<ApiErrorResponse> handleDisplayNameTaken(DisplayNameTakenException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(new ApiErrorResponse(ApiErrorCode.DISPLAY_NAME_TAKEN.name(), ex.getMessage()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiErrorResponse> handleIllegalArgument(IllegalArgumentException ex) {
        return ResponseEntity.badRequest()
            .body(new ApiErrorResponse(ApiErrorCode.VALIDATION_ERROR.name(), ex.getMessage()));
    }

    @ExceptionHandler(GhostMemberAlreadyClaimedException.class)
    public ResponseEntity<ApiErrorResponse> handleGhostMemberAlreadyClaimed(GhostMemberAlreadyClaimedException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(new ApiErrorResponse(ApiErrorCode.GHOST_MEMBER_ALREADY_CLAIMED.name(), ex.getMessage()));
    }

    @ExceptionHandler(PendingJoinExistsException.class)
    public ResponseEntity<ApiErrorResponse> handlePendingJoinExists(PendingJoinExistsException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(new ApiErrorResponse(ApiErrorCode.PENDING_JOIN_EXISTS.name(), ex.getMessage()));
    }

    @ExceptionHandler(DuplicateKeyException.class)
    public ResponseEntity<ApiErrorResponse> handleDuplicateKey(DuplicateKeyException ex) {
        String message = ex.getMessage();
        if (message != null && message.contains("idx_group_members_group_display_name_unique")) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ApiErrorResponse(ApiErrorCode.DISPLAY_NAME_TAKEN.name(), "This display name is already taken in the group"));
        }
        if (message != null && message.contains("expenses_idempotency_key_key")) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ApiErrorResponse(ApiErrorCode.DUPLICATE_IDEMPOTENCY_KEY.name(), "This idempotency key has already been used"));
        }
        // Default: UNIQUE(group_id, user_id) race condition
        return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(new ApiErrorResponse(ApiErrorCode.ALREADY_MEMBER.name(), "You are already a member of this group"));
    }
}
