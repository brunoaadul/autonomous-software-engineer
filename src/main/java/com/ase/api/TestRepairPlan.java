package com.ase.api;

import java.util.List;

public record TestRepairPlan(
        String diagnosis,
        String fixSummary,
        List<ProposedRepairChange> changes) {
}
