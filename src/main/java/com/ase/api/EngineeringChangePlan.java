package com.ase.api;

import java.util.List;

public record EngineeringChangePlan(
        String summary,
        List<ProposedRepairChange> changes,
        List<AcceptanceTestMapping> acceptanceTests) {
}
