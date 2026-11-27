package com.ase.api;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

public record AnswerProjectTaskClarificationsRequest(
        @NotNull
        @Size(min = 1, max = 3)
        List<@NotBlank @Size(max = 2000) String> answers) {
}
