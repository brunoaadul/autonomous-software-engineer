package com.ase.api;

import java.time.Instant;
import java.util.UUID;

public record AdminAccountResponse(
        UUID accountId,
        String email,
        boolean enabled,
        boolean admin,
        boolean paymentMethodSaved,
        Instant createdAt,
        Instant trialEndsAt) {
}
