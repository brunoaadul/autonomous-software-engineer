package com.ase.api;

import com.ase.application.AccountBillingService;
import com.ase.application.ModelProvider;
import com.ase.infrastructure.AccountRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProjectRoadmapControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private AccountBillingService accountBillingService;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private ModelProvider modelProvider;

    @Test
    void persistsRoadmapAndEnforcesOwnershipDependenciesAndTransitions() throws Exception {
        RegisteredAccount owner = register();
        RegisteredAccount other = register();
        enablePaymentMethod(owner.accountId());
        enablePaymentMethod(other.accountId());
        UUID projectId = createProject(owner);
        MvcResult submitted = mockMvc.perform(post("/api/v1/projects/{projectId}/tasks", projectId)
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"description":"Implement the feature and verify its successful behavior with tests."}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.implementationTasks.length()").value(5))
                .andReturn();
        JsonNode task = objectMapper.readTree(submitted.getResponse().getContentAsString());
        UUID taskId = UUID.fromString(task.get("id").asText());

        MvcResult roadmapResult = mockMvc.perform(get(
                        "/api/v1/projects/{projectId}/tasks/{taskId}/roadmap", projectId, taskId)
                        .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(5))
                .andExpect(jsonPath("$[0].status").value("PENDING"))
                .andExpect(jsonPath("$[0].ready").value(true))
                .andExpect(jsonPath("$[0].estimatedHours").isNumber())
                .andExpect(jsonPath("$[1].dependsOn[0]").value(1))
                .andExpect(jsonPath("$[1].ready").value(false))
                .andReturn();
        JsonNode steps = objectMapper.readTree(roadmapResult.getResponse().getContentAsString());
        UUID firstStepId = UUID.fromString(steps.get(0).get("id").asText());
        UUID secondStepId = UUID.fromString(steps.get(1).get("id").asText());

        mockMvc.perform(get("/api/v1/projects/{projectId}/tasks/{taskId}/roadmap", projectId, taskId)
                        .header("Authorization", "Bearer " + other.token()))
                .andExpect(status().isNotFound());
        updateStep(owner, projectId, taskId, secondStepId, "IN_PROGRESS", null)
                .andExpect(status().isConflict());
        updateStep(owner, projectId, taskId, firstStepId, "IN_PROGRESS", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.startedAt").isNotEmpty());
        updateStep(owner, projectId, taskId, firstStepId, "BLOCKED", null)
                .andExpect(status().isBadRequest());
        updateStep(owner, projectId, taskId, firstStepId, "BLOCKED", "Waiting for input")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statusReason").value("Waiting for input"));
        updateStep(owner, projectId, taskId, firstStepId, "IN_PROGRESS", null)
                .andExpect(status().isOk());
        updateStep(owner, projectId, taskId, firstStepId, "COMPLETED", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completedAt").isNotEmpty());
        updateStep(owner, projectId, taskId, secondStepId, "IN_PROGRESS", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ready").value(true));
        updateStep(owner, projectId, taskId, secondStepId, "PENDING", null)
                .andExpect(status().isConflict());

        MvcResult persisted = mockMvc.perform(get(
                        "/api/v1/projects/{projectId}/tasks/{taskId}/roadmap", projectId, taskId)
                        .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isOk())
                .andReturn();
        assertEquals("COMPLETED", objectMapper.readTree(persisted.getResponse().getContentAsString())
                .get(0).get("status").asText());
    }

    private org.springframework.test.web.servlet.ResultActions updateStep(
            RegisteredAccount account,
            UUID projectId,
            UUID taskId,
            UUID stepId,
            String status,
            String reason) throws Exception {
        String request = objectMapper.writeValueAsString(new UpdateProjectRoadmapStepRequest(
                com.ase.domain.ProjectRoadmapStepStatus.valueOf(status),
                reason));
        return mockMvc.perform(put(
                        "/api/v1/projects/{projectId}/tasks/{taskId}/roadmap/{stepId}/status",
                        projectId,
                        taskId,
                        stepId)
                        .header("Authorization", "Bearer " + account.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request));
    }

    private UUID createProject(RegisteredAccount account) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/projects")
                        .header("Authorization", "Bearer " + account.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Roadmap project","description":"An integration test project.","objective":"Verify roadmap persistence."}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText());
    }

    private RegisteredAccount register() throws Exception {
        String email = "roadmap-" + UUID.randomUUID() + "@example.com";
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"StrongPassword123!"}
                                """.formatted(email)))
                .andExpect(status().isCreated())
                .andReturn();
        return new RegisteredAccount(
                accountRepository.findByEmail(email).orElseThrow().getId(),
                objectMapper.readTree(result.getResponse().getContentAsString())
                        .get("accessToken").asText());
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
