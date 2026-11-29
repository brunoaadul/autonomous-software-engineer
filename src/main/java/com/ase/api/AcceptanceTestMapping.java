package com.ase.api;

import java.util.List;

public record AcceptanceTestMapping(
        int criterionIndex,
        List<String> testNames) {
}
