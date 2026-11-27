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
                .andExpect(jsonPath("$.status").value("SUBMITTED"));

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
