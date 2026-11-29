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
import java.util.Set;
import java.util.Locale;
import java.util.Arrays;

@Service
public class SessionService {

    private final ApiSessionRepository sessionRepository;
    private final Duration sessionTtl;
    private final Set<String> adminEmails;
    private final SecureRandom secureRandom = new SecureRandom();

    public SessionService(
            ApiSessionRepository sessionRepository,
            @Value("${app.auth.session-ttl}") Duration sessionTtl,
            @Value("${app.admin.emails:}") String adminEmails) {
        this.sessionRepository = sessionRepository;
        this.sessionTtl = sessionTtl;
        this.adminEmails = Arrays.stream(adminEmails.split(","))
                .map(String::strip)
                .filter(email -> !email.isEmpty())
                .map(email -> email.toLowerCase(Locale.ROOT))
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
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
                    if (!account.isEnabled()) {
                        return null;
                    }
                    return new AuthPrincipal(
                            account.getId(),
                            account.getEmail(),
                            account.hasSavedPaymentMethod(),
                            account.isTrialActive(),
                            account.getTrialEndsAt(),
                            adminEmails.contains(account.getEmail().toLowerCase(Locale.ROOT)),
                            session.getTokenHash());
                })
                .filter(java.util.Objects::nonNull);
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
