package com.ase.application;

import com.ase.domain.Account;
import com.ase.domain.ApiSession;
import com.ase.infrastructure.ApiSessionRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

@Service
public class SessionService {

    private final ApiSessionRepository sessionRepository;
    private final Duration sessionTtl;
    private final SecureRandom secureRandom = new SecureRandom();

    public SessionService(
            ApiSessionRepository sessionRepository,
            @Value("${app.auth.session-ttl}") Duration sessionTtl) {
        this.sessionRepository = sessionRepository;
        this.sessionTtl = sessionTtl;
    }

    @Transactional
    public IssuedSession issue(Account account) {
        byte[] tokenBytes = new byte[32];
        secureRandom.nextBytes(tokenBytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes);
        Instant expiresAt = Instant.now().plus(sessionTtl);
        sessionRepository.save(new ApiSession(hashToken(token), account, expiresAt));
        return new IssuedSession(token, expiresAt);
    }

    @Transactional(readOnly = true)
    public Optional<AuthPrincipal> authenticate(String token) {
        return sessionRepository.findByTokenHashAndExpiresAtAfter(hashToken(token), Instant.now())
                .map(session -> {
                    Account account = session.getAccount();
                    return new AuthPrincipal(
                            account.getId(),
                            account.getEmail(),
                            account.hasSavedPaymentMethod(),
                            session.getTokenHash());
                });
    }

    @Transactional
    public void revokeTokenHash(String tokenHash) {
        sessionRepository.deleteById(tokenHash);
    }

    public static String hashToken(String token) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available.", exception);
        }
    }

    public record IssuedSession(String token, Instant expiresAt) {
    }
}
