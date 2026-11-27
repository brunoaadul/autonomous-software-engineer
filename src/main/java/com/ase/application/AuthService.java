package com.ase.application;

import com.ase.api.AuthResponse;
import com.ase.domain.Account;
import com.ase.infrastructure.AccountRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

@Service
public class AuthService {

    private final AccountRepository accountRepository;
    private final PasswordEncoder passwordEncoder;
    private final SessionService sessionService;

    public AuthService(
            AccountRepository accountRepository,
            PasswordEncoder passwordEncoder,
            SessionService sessionService) {
        this.accountRepository = accountRepository;
        this.passwordEncoder = passwordEncoder;
        this.sessionService = sessionService;
    }

    @Transactional
    public AuthResponse register(String email, String password) {
        String normalizedEmail = normalizeEmail(email);
        validatePasswordLength(password);
        if (accountRepository.existsByEmail(normalizedEmail)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An account with this email already exists.");
        }

        Account account = new Account(normalizedEmail, passwordEncoder.encode(password));
        try {
            accountRepository.saveAndFlush(account);
        } catch (DataIntegrityViolationException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An account with this email already exists.", exception);
        }

        return toAuthResponse(account, sessionService.issue(account));
    }

    @Transactional
    public AuthResponse login(String email, String password) {
        String normalizedEmail = normalizeEmail(email);
        validatePasswordLength(password);
        Account account = accountRepository.findByEmail(normalizedEmail)
                .filter(candidate -> passwordEncoder.matches(password, candidate.getPasswordHash()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password."));
        return toAuthResponse(account, sessionService.issue(account));
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private static void validatePasswordLength(String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password must not exceed 72 UTF-8 bytes.");
        }
    }

    private static AuthResponse toAuthResponse(Account account, SessionService.IssuedSession session) {
        return new AuthResponse(account.getId(), account.getEmail(), session.token(), "Bearer", session.expiresAt());
    }
}
