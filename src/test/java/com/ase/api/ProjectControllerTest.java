package com.ase.api;

import com.ase.application.AccountBillingService;
import com.ase.infrastructure.AccountRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProjectControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private AccountBillingService accountBillingService;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void createsAndListsProjectsOnlyForTheOwningAccount() throws Exception {
        RegisteredAccount first = register("first");
        RegisteredAccount second = register("second");
        enablePaymentMethod(first.accountId());
        enablePaymentMethod(second.accountId());

        mockMvc.perform(post("/api/v1/projects")
                        .header("Authorization", "Bearer " + first.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Compiler migration",
                                  "description": "Move the compiler to the supported release.",
                                  "objective": "Keep existing source and tests passing."
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.name").value("Compiler migration"))
                .andExpect(jsonPath("$.objective").value("Keep existing source and tests passing."));

        mockMvc.perform(get("/api/v1/projects")
                        .header("Authorization", "Bearer " + first.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].name").value("Compiler migration"));

        mockMvc.perform(get("/api/v1/projects")
                        .header("Authorization", "Bearer " + second.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void rejectsBlankProjectFields() throws Exception {
        RegisteredAccount account = register("validation");
        enablePaymentMethod(account.accountId());

        mockMvc.perform(post("/api/v1/projects")
                        .header("Authorization", "Bearer " + account.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":" ","description":"Description","objective":"Objective"}
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void submitsRequestsUnderOwnedProjectsWithoutStartingExecution() throws Exception {
        RegisteredAccount owner = register("request-owner");
        RegisteredAccount other = register("request-other");
        enablePaymentMethod(owner.accountId());
        enablePaymentMethod(other.accountId());
        UUID projectId = createProject(owner);

        mockMvc.perform(post("/api/v1/projects/{projectId}/tasks", projectId)
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"description":"Add a CSV export endpoint and cover it with tests."}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.description").value("Add a CSV export endpoint and cover it with tests."))
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.interpretation").isNotEmpty())
                .andExpect(jsonPath("$.clarifications").isArray())
                .andExpect(jsonPath("$.implementationPlan").isArray())
                .andExpect(jsonPath("$.implementationPlan.length()").value(org.hamcrest.Matchers.greaterThanOrEqualTo(5)));

        mockMvc.perform(get("/api/v1/projects/{projectId}/tasks", projectId)
                        .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        mockMvc.perform(get("/api/v1/projects/{projectId}/tasks", projectId)
                        .header("Authorization", "Bearer " + other.token()))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/v1/projects/{projectId}/tasks", projectId)
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"description":" "}
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsUntrustedCodebaseUrlsAndScopesInspectionToOwner() throws Exception {
        RegisteredAccount owner = register("codebase-owner");
        RegisteredAccount other = register("codebase-other");
        enablePaymentMethod(owner.accountId());
        enablePaymentMethod(other.accountId());
        UUID projectId = createProject(owner);

        mockMvc.perform(put("/api/v1/projects/{projectId}/codebase", projectId)
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"repositoryUrl\":\"http://example.com/project.git\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/v1/projects/{projectId}/codebase", projectId)
                        .header("Authorization", "Bearer " + other.token()))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/v1/projects/{projectId}/codebase", projectId)
                        .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.projectId").value(projectId.toString()))
                .andExpect(jsonPath("$.repositoryUrl").doesNotExist());
    }

    @Test
    void approvesAndRejectsSubmittedTaskPlansWithOwnerIsolation() throws Exception {
        RegisteredAccount owner = register("review-owner");
        RegisteredAccount other = register("review-other");
        enablePaymentMethod(owner.accountId());
        enablePaymentMethod(other.accountId());
        UUID projectId = createProject(owner);

        MvcResult result = mockMvc.perform(post("/api/v1/projects/{projectId}/tasks", projectId)
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"description\":\"Add a CSV export endpoint and tests.\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        UUID taskId = UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString())
                .get("id").asText());

        mockMvc.perform(put("/api/v1/projects/{projectId}/tasks/{taskId}/review", projectId, taskId)
                        .header("Authorization", "Bearer " + other.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"APPROVE\"}"))
                .andExpect(status().isNotFound());

        mockMvc.perform(put("/api/v1/projects/{projectId}/tasks/{taskId}/review", projectId, taskId)
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"APPROVE\"}"))
                .andExpect(status().isConflict());

        mockMvc.perform(put("/api/v1/projects/{projectId}/tasks/{taskId}/clarifications", projectId, taskId)
                        .header("Authorization", "Bearer " + other.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"answers\":[\"Not the owner.\",\"Still not the owner.\"]}"))
                .andExpect(status().isNotFound());

        mockMvc.perform(put("/api/v1/projects/{projectId}/tasks/{taskId}/clarifications", projectId, taskId)
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"answers\":[\"Only one answer.\"]}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put("/api/v1/projects/{projectId}/tasks/{taskId}/clarifications", projectId, taskId)
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"answers\":[\"Project administrators need this export.\",\"Return a downloadable CSV with a header and data rows.\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.clarificationAnswers.length()").value(2))
                .andExpect(jsonPath("$.interpretation").value(org.hamcrest.Matchers.containsString("downloadable CSV")));

        mockMvc.perform(put("/api/v1/projects/{projectId}/tasks/{taskId}/review", projectId, taskId)
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"APPROVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.reviewedAt").isNotEmpty());

        mockMvc.perform(put("/api/v1/projects/{projectId}/tasks/{taskId}/review", projectId, taskId)
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"APPROVE\"}"))
                .andExpect(status().isConflict());

        MvcResult rejectedResult = mockMvc.perform(post("/api/v1/projects/{projectId}/tasks", projectId)
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"description\":\"Update the data model.\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        UUID rejectedTaskId = UUID.fromString(objectMapper.readTree(rejectedResult.getResponse().getContentAsString())
                .get("id").asText());

        mockMvc.perform(put("/api/v1/projects/{projectId}/tasks/{taskId}/review", projectId, rejectedTaskId)
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"REJECT\",\"reason\":\"\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put("/api/v1/projects/{projectId}/tasks/{taskId}/review", projectId, rejectedTaskId)
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"REJECT\",\"reason\":\"Acceptance criteria are still unclear.\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.reviewReason").value("Acceptance criteria are still unclear."));
    }

    @Test
    void tracksTaskProgressWithValidTransitionsAndOwnerScopedHistory() throws Exception {
        RegisteredAccount owner = register("progress-owner");
        RegisteredAccount other = register("progress-other");
        enablePaymentMethod(owner.accountId());
        enablePaymentMethod(other.accountId());
        UUID projectId = createProject(owner);

        MvcResult submitted = mockMvc.perform(post("/api/v1/projects/{projectId}/tasks", projectId)
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"description":"Implement the audit endpoint with acceptance criteria and tests, then verify the response remains stable."}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.clarifications.length()").value(0))
                .andReturn();
        UUID taskId = UUID.fromString(objectMapper.readTree(submitted.getResponse().getContentAsString())
                .get("id").asText());

        mockMvc.perform(put("/api/v1/projects/{projectId}/tasks/{taskId}/status", projectId, taskId)
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"START\"}"))
                .andExpect(status().isConflict());

        mockMvc.perform(put("/api/v1/projects/{projectId}/tasks/{taskId}/review", projectId, taskId)
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"APPROVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));

        mockMvc.perform(put("/api/v1/projects/{projectId}/tasks/{taskId}/status", projectId, taskId)
                        .header("Authorization", "Bearer " + other.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"START\"}"))
                .andExpect(status().isNotFound());

        mockMvc.perform(put("/api/v1/projects/{projectId}/tasks/{taskId}/status", projectId, taskId)
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"START\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"));

        mockMvc.perform(put("/api/v1/projects/{projectId}/tasks/{taskId}/status", projectId, taskId)
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"BLOCK\",\"reason\":\"Waiting for API credentials.\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BLOCKED"));

        mockMvc.perform(put("/api/v1/projects/{projectId}/tasks/{taskId}/status", projectId, taskId)
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"COMPLETE\"}"))
                .andExpect(status().isConflict());

        mockMvc.perform(put("/api/v1/projects/{projectId}/tasks/{taskId}/status", projectId, taskId)
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"RESUME\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"));

        mockMvc.perform(put("/api/v1/projects/{projectId}/tasks/{taskId}/status", projectId, taskId)
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"COMPLETE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        mockMvc.perform(get("/api/v1/projects/{projectId}/tasks/{taskId}/history", projectId, taskId)
                        .header("Authorization", "Bearer " + other.token()))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/v1/projects/{projectId}/tasks/{taskId}/history", projectId, taskId)
                        .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(6))
                .andExpect(jsonPath("$[0].toStatus").value("SUBMITTED"))
                .andExpect(jsonPath("$[3].reason").value("Waiting for API credentials."))
                .andExpect(jsonPath("$[5].toStatus").value("COMPLETED"));
    }

    @Test
    void summarizesProjectProgressByStatusAndRestrictsAccessToOwner() throws Exception {
        RegisteredAccount owner = register("progress-summary-owner");
        RegisteredAccount other = register("progress-summary-other");
        enablePaymentMethod(owner.accountId());
        enablePaymentMethod(other.accountId());
        UUID projectId = createProject(owner);

        mockMvc.perform(get("/api/v1/projects/{projectId}/progress", projectId)
                        .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalTasks").value(0))
                .andExpect(jsonPath("$.completionPercent").value(0));

        UUID completedTaskId = submitTaskWithoutClarifications(owner, projectId);
        mockMvc.perform(put("/api/v1/projects/{projectId}/tasks/{taskId}/review", projectId, completedTaskId)
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"APPROVE\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(put("/api/v1/projects/{projectId}/tasks/{taskId}/status", projectId, completedTaskId)
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"START\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(put("/api/v1/projects/{projectId}/tasks/{taskId}/status", projectId, completedTaskId)
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"COMPLETE\"}"))
                .andExpect(status().isOk());

        UUID activeTaskId = submitTaskWithoutClarifications(owner, projectId);
        mockMvc.perform(put("/api/v1/projects/{projectId}/tasks/{taskId}/review", projectId, activeTaskId)
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"APPROVE\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(put("/api/v1/projects/{projectId}/tasks/{taskId}/status", projectId, activeTaskId)
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"START\"}"))
                .andExpect(status().isOk());

        submitTaskWithoutClarifications(owner, projectId);

        mockMvc.perform(get("/api/v1/projects/{projectId}/progress", projectId)
                        .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalTasks").value(3))
                .andExpect(jsonPath("$.submittedTasks").value(1))
                .andExpect(jsonPath("$.inProgressTasks").value(1))
                .andExpect(jsonPath("$.completedTasks").value(1))
                .andExpect(jsonPath("$.completionPercent").value(33));

        mockMvc.perform(get("/api/v1/projects/{projectId}/progress", projectId)
                        .header("Authorization", "Bearer " + other.token()))
                .andExpect(status().isNotFound());
    }

    private UUID submitTaskWithoutClarifications(RegisteredAccount account, UUID projectId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/projects/{projectId}/tasks", projectId)
                        .header("Authorization", "Bearer " + account.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"description":"Implement the audit endpoint with acceptance criteria and tests, then verify the response remains stable."}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.clarifications.length()").value(0))
                .andReturn();
        return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString())
                .get("id").asText());
    }

    private UUID createProject(RegisteredAccount account) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/projects")
                        .header("Authorization", "Bearer " + account.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Task intake project",
                                  "description": "A test project for task intake.",
                                  "objective": "Keep requests private to the project owner."
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString())
                .get("id").asText());
    }

    private RegisteredAccount register(String prefix) throws Exception {
        String email = prefix + "-" + UUID.randomUUID() + "@example.com";
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"StrongPassword123!"}
                                """.formatted(email)))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode response = objectMapper.readTree(result.getResponse().getContentAsString());
        return new RegisteredAccount(
                accountRepository.findByEmail(email).orElseThrow().getId(),
                response.get("accessToken").asText());
    }

    private void enablePaymentMethod(UUID accountId) {
        accountBillingService.savePaymentMethod(
                accountId,
                "cus_" + UUID.randomUUID(),
                "pm_" + UUID.randomUUID());
    }

    private record RegisteredAccount(UUID accountId, String token) {
    }
}
