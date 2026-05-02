package com.pagamepobre.api.auth.service;

import com.pagamepobre.api.auth.dto.RefreshResult;
import com.pagamepobre.api.auth.exception.RefreshTokenInvalidException;
import com.pagamepobre.api.auth.model.RefreshToken;
import com.pagamepobre.api.auth.repository.RefreshTokenRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

@Service
public class RefreshTokenService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final RefreshTokenRepository refreshTokenRepository;
    private final JwtService jwtService;
    private final Sha256Base64 sha256Base64;
    private final Duration refreshTokenTtl;

    public RefreshTokenService(
        RefreshTokenRepository refreshTokenRepository,
        JwtService jwtService,
        Sha256Base64 sha256Base64,
        @Value("${app.refresh-token.ttl:PT720H}") Duration refreshTokenTtl
    ) {
        this.refreshTokenRepository = refreshTokenRepository;
        this.jwtService = jwtService;
        this.sha256Base64 = sha256Base64;
        this.refreshTokenTtl = refreshTokenTtl;
    }

    // noRollbackFor ensures family revocations (theft detection) and expired-token cleanup
    // are committed even when we throw to produce a 401 response.
    @Transactional(noRollbackFor = RefreshTokenInvalidException.class)
    public RefreshResult refresh(String refreshToken) {
        String tokenHash = sha256Base64.convert(refreshToken);
        RefreshToken existing = refreshTokenRepository.findByTokenHash(tokenHash)
            .orElseThrow(RefreshTokenInvalidException::new);

        Instant now = Instant.now();

        if (existing.revokedAt() != null) {
            // Token was already consumed — revoke the entire family (theft detection).
            refreshTokenRepository.revokeFamilyByFamilyId(existing.familyId(), now);
            throw new RefreshTokenInvalidException();
        }

        refreshTokenRepository.revokeById(existing.id(), now);

        if (now.isAfter(existing.expiresAt())) {
            throw new RefreshTokenInvalidException();
        }

        byte[] tokenBytes = new byte[32];
        SECURE_RANDOM.nextBytes(tokenBytes);
        String newPlaintext = Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes);
        String newHash = sha256Base64.convert(newPlaintext);

        refreshTokenRepository.insert(new RefreshToken(
            UUID.randomUUID(), existing.userId(), existing.familyId(),
            newHash, now, now.plus(refreshTokenTtl), null
        ));

        String accessToken = jwtService.generateToken(existing.userId());
        return new RefreshResult(accessToken, newPlaintext);
    }
}
