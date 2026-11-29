package com.ase.application;

import java.time.Instant;
import java.util.UUID;

public record AuthPrincipal(
        UUID accountId,
        String email,
        boolean paymentMethodSaved,
        boolean trialActive,
        Instant trialEndsAt,
        boolean admin,
        String tokenHash) {
}
