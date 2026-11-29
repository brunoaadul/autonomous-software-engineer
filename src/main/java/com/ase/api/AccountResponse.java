package com.ase.api;

import java.time.Instant;
import java.util.UUID;

public record AccountResponse(
        UUID accountId,
        String email,
        boolean paymentMethodSaved,
        boolean trialActive,
        Instant trialEndsAt,
        boolean admin) {
}
