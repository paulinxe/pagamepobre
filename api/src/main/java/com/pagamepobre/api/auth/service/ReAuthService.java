package com.pagamepobre.api.auth.service;

import com.pagamepobre.api.auth.dto.RegistrationResult;
import com.pagamepobre.api.auth.exception.LoginFailedException;
import com.pagamepobre.api.auth.model.RefreshToken;
import com.pagamepobre.api.auth.repository.RefreshTokenRepository;
import com.pagamepobre.api.auth.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

/**
 * Handles the returning-user branch of POST /api/v1/register.
 *
 * <p>Constant-time guarantee: regardless of whether the userId is syntactically invalid,
 * unknown in the DB, or the password is wrong, this service always runs
 * {@code passwordEncoder.matches()} against a real hash (the stored hash or a dummy hash)
 * before throwing {@link LoginFailedException}. This prevents timing-oracle attacks that
 * would distinguish "user not found" from "wrong password".
 */
@Service
public class ReAuthService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final Sha256Base64 sha256Base64;
    private final Duration refreshTokenTtl;
    // Pre-encoded at construction time so the dummy BCrypt check costs the same as a real one.
    private final String dummyHash;

    public ReAuthService(
        UserRepository userRepository,
        RefreshTokenRepository refreshTokenRepository,
        PasswordEncoder passwordEncoder,
        JwtService jwtService,
        Sha256Base64 sha256Base64,
        @Value("${app.refresh-token.ttl:PT720H}") Duration refreshTokenTtl
    ) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.sha256Base64 = sha256Base64;
        this.refreshTokenTtl = refreshTokenTtl;
        this.dummyHash = passwordEncoder.encode("pagamepobre-dummy-constant-time-sentinel");
    }

    @Transactional
    public RegistrationResult reauthenticate(String userIdString, String password) {
        UUID userId;
        try {
            userId = UUID.fromString(userIdString);
        } catch (IllegalArgumentException e) {
            // Malformed UUID: still run a dummy check to maintain constant-time response.
            passwordEncoder.matches(password, dummyHash);
            throw new LoginFailedException();
        }

        var userOpt = userRepository.findByIdForAuth(userId);
        String hashToVerify = userOpt.map(u -> u.passwordHash()).orElse(dummyHash);
        boolean matches = passwordEncoder.matches(password, hashToVerify);

        if (userOpt.isEmpty() || !matches) {
            throw new LoginFailedException();
        }

        Instant now = Instant.now();
        refreshTokenRepository.revokeAllActiveForUser(userId, now);

        byte[] tokenBytes = new byte[32];
        SECURE_RANDOM.nextBytes(tokenBytes);
        String refreshPlaintext = Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes);
        String tokenHash = sha256Base64.convert(refreshPlaintext);

        refreshTokenRepository.insert(new RefreshToken(
            UUID.randomUUID(), userId, UUID.randomUUID(),
            tokenHash, now, now.plus(refreshTokenTtl), null
        ));

        String accessToken = jwtService.generateToken(userId);
        return new RegistrationResult(userId.toString(), accessToken, refreshPlaintext);
    }
}
