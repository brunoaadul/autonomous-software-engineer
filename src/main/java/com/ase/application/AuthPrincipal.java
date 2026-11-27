package com.ase.application;

import java.util.UUID;

public record AuthPrincipal(
        UUID accountId,
        String email,
        boolean paymentMethodSaved,
        String tokenHash) {
}
