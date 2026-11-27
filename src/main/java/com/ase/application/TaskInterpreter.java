package com.ase.application;

import com.ase.domain.Project;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Component
public class TaskInterpreter {

    public String interpretation(Project project, String description) {
        return interpretation(project, description, List.of());
    }

    public String interpretation(Project project, String description, List<String> clarificationAnswers) {
        String objective = project.getObjective().trim();
        String interpretation = "Implement the requested change for project \"%s\". Project objective: %s"
                .formatted(project.getName().trim(), objective);
        if (!clarificationAnswers.isEmpty()) {
            interpretation += " Requester clarifications: " + String.join(" ", clarificationAnswers);
        }
        return interpretation;
    }

    public List<String> clarificationQuestions(String description) {
        List<String> questions = new ArrayList<>();
        String normalized = description.toLowerCase(Locale.ROOT);

        if (description.strip().length() < 80) {
            questions.add("Which users or system behaviors should this change affect?");
        }
        if (!normalized.contains("test") && !normalized.contains("verify")) {
            questions.add("How should the completed change be verified?");
        }
        if (!normalized.contains("error") && !normalized.contains("success")
                && !normalized.contains("accept") && !normalized.contains("when")) {
            questions.add("What exact outcome or acceptance criterion should indicate success?");
        }
        return questions;
    }

    public List<String> implementationPlan(String description) {
        return implementationPlan(description, List.of());
    }

    public List<String> implementationPlan(String description, List<String> clarificationAnswers) {
        String normalized = (description + " " + String.join(" ", clarificationAnswers))
                .toLowerCase(Locale.ROOT);
        List<String> plan = new ArrayList<>(List.of(
                "Analyze the request and identify affected components.",
                "Inspect the relevant existing implementation.",
                "Implement the requested change.",
                "Add or update focused regression tests.",
                "Run validation and summarize the result."));

        if (normalized.contains("database") || normalized.contains("schema")
                || normalized.contains("migration")) {
            plan.add(2, "Review and update the data model and migrations.");
        }
        if (normalized.contains("api") || normalized.contains("endpoint")
                || normalized.contains("controller")) {
            plan.add(2, "Update the API contract and request or response handling.");
        }
        if (normalized.contains("ui") || normalized.contains("frontend")
                || normalized.contains("screen") || normalized.contains("page")) {
            plan.add(2, "Update the user interface and interaction states.");
        }
        return plan;
    }
}
