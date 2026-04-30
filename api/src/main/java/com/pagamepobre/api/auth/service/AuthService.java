package com.pagamepobre.api.auth.service;

import com.pagamepobre.api.auth.dto.RegistrationResult;
import com.pagamepobre.api.auth.model.RefreshToken;
import com.pagamepobre.api.auth.model.User;
import com.pagamepobre.api.auth.repository.RefreshTokenRepository;
import com.pagamepobre.api.auth.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

@Service
public class AuthService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final Duration refreshTokenTtl;

    public AuthService(
        UserRepository userRepository,
        RefreshTokenRepository refreshTokenRepository,
        PasswordEncoder passwordEncoder,
        JwtService jwtService,
        @Value("${app.refresh-token.ttl:PT720H}") Duration refreshTokenTtl
    ) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.refreshTokenTtl = refreshTokenTtl;
    }

    // TX boundary: both inserts (users + refresh_tokens) commit or roll back together.
    // Order: insert user → generate refresh token → insert refresh token → issue JWT.
    // Do NOT retry token generation if the user insert fails — let the whole TX roll back
    // and return the error to the caller. The refresh plaintext is never stored; only its
    // SHA-256 hash goes to the DB. The plaintext is returned to the controller exactly once
    // so it can set the Set-Cookie header.
    @Transactional
    public RegistrationResult registerNewUser(String password) {
        UUID userId = UUID.randomUUID();
        String passwordHash = passwordEncoder.encode(password);

        Instant now = Instant.now();
        userRepository.insert(new User(userId, passwordHash, now));

        byte[] tokenBytes = new byte[32];
        SECURE_RANDOM.nextBytes(tokenBytes);
        String refreshPlaintext = Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes);
        String tokenHash = sha256Base64(refreshPlaintext);

        refreshTokenRepository.insert(new RefreshToken(
            UUID.randomUUID(), userId, UUID.randomUUID(),
            tokenHash, now, now.plus(refreshTokenTtl), null
        ));

        String accessToken = jwtService.generateToken(userId);
        return new RegistrationResult(userId.toString(), accessToken, refreshPlaintext);
    }

    private static String sha256Base64(String input) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                .digest(input.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
