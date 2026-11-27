package com.ase.api;

import java.util.UUID;

public record AccountResponse(UUID accountId, String email, boolean paymentMethodSaved) {
}
