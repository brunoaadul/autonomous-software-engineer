package com.ase.api;

import jakarta.validation.constraints.NotNull;

public record AdminAccountStatusRequest(@NotNull Boolean enabled) {
}
