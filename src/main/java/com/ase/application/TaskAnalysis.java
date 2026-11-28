package com.ase.application;

import java.util.List;

public record TaskAnalysis(
        String interpretation,
        List<String> clarificationQuestions,
        List<String> acceptanceCriteria,
        List<String> assumptions,
        List<String> conflicts,
        List<String> implementationPlan) {
}
