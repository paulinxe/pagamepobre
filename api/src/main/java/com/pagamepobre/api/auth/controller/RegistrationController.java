package com.pagamepobre.api.auth.controller;

import com.pagamepobre.api.auth.dto.RegisterRequest;
import com.pagamepobre.api.auth.dto.RegisterResponse;
import com.pagamepobre.api.auth.exception.RegisterUserIdNotAllowedException;
import com.pagamepobre.api.auth.service.RegisterUserService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;

@RestController
@RequestMapping("/api/v1")
public class RegistrationController {

    private final RegisterUserService registerUserService;
    private final boolean cookieSecure;
    private final Duration refreshTokenTtl;

    public RegistrationController(
        RegisterUserService registerUserService,
        @Value("${app.cookie.secure:true}") boolean cookieSecure,
        @Value("${app.refresh-token.ttl:PT720H}") Duration refreshTokenTtl
    ) {
        this.registerUserService = registerUserService;
        this.cookieSecure = cookieSecure;
        this.refreshTokenTtl = refreshTokenTtl;
    }

    @PostMapping("/register")
    public ResponseEntity<RegisterResponse> register(@Valid @RequestBody RegisterRequest request) {
        if (request.userId() != null) {
            throw new RegisterUserIdNotAllowedException();
        }

        var result = registerUserService.registerNewUser(request.password());

        ResponseCookie cookie = ResponseCookie.from("refresh_token", result.refreshTokenPlaintext())
            .httpOnly(true)
            .secure(cookieSecure)
            .sameSite("Strict")
            .path("/api/v1")
            .maxAge(refreshTokenTtl)
            .build();

        return ResponseEntity
            .status(HttpStatus.CREATED)
            .header(HttpHeaders.SET_COOKIE, cookie.toString())
            .body(new RegisterResponse(result.userId(), result.accessToken()));
    }
}
