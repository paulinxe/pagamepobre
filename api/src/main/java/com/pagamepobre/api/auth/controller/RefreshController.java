package com.pagamepobre.api.auth.controller;

import com.pagamepobre.api.auth.dto.RefreshResponse;
import com.pagamepobre.api.auth.service.RefreshTokenService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;

@RestController
@RequestMapping("/api/v1")
public class RefreshController {

    private final RefreshTokenService refreshTokenService;
    private final boolean cookieSecure;
    private final Duration refreshTokenTtl;

    public RefreshController(
        RefreshTokenService refreshTokenService,
        @Value("${app.cookie.secure:true}") boolean cookieSecure,
        @Value("${app.refresh-token.ttl:PT720H}") Duration refreshTokenTtl
    ) {
        this.refreshTokenService = refreshTokenService;
        this.cookieSecure = cookieSecure;
        this.refreshTokenTtl = refreshTokenTtl;
    }

    @PostMapping("/refresh")
    public ResponseEntity<RefreshResponse> refresh(
        @CookieValue("refresh_token") String refreshPlaintext
    ) {
        var result = refreshTokenService.refresh(refreshPlaintext);

        ResponseCookie cookie = ResponseCookie.from("refresh_token", result.refreshTokenPlaintext())
            .httpOnly(true)
            .secure(cookieSecure)
            .sameSite("Strict")
            .path("/api/v1")
            .maxAge(refreshTokenTtl)
            .build();

        return ResponseEntity.ok()
            .header(HttpHeaders.SET_COOKIE, cookie.toString())
            .body(new RefreshResponse(result.accessToken()));
    }
}
