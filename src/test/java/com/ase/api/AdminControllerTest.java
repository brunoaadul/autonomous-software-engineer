package com.ase.api;

import com.ase.application.AdminSecretEncryptionService;
import com.ase.domain.LlmProviderConfiguration;
import com.ase.domain.LlmProviderType;
import com.ase.infrastructure.AccountRepository;
import com.ase.infrastructure.LlmProviderConfigurationRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "app.admin.emails=admin@example.com",
        "app.admin.encryption-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
})
class AdminControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private LlmProviderConfigurationRepository providerRepository;

    @Autowired
    private AdminSecretEncryptionService encryptionService;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void restrictsAdministrationEncryptsProviderKeysAndRevokesDisabledUserSessions() throws Exception {
        RegisteredAccount admin = register("admin@example.com");
        RegisteredAccount user = register("regular-" + UUID.randomUUID() + "@example.com");

        mockMvc.perform(get("/api/v1/admin/overview")
                        .header("Authorization", "Bearer " + user.token()))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/admin/overview")
                        .header("Authorization", "Bearer " + admin.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.encryptionConfigured").value(true));

        String secret = "unit-test-provider-secret";
        MvcResult saved = mockMvc.perform(put("/api/v1/admin/providers/OPENAI")
                        .header("Authorization", "Bearer " + admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "baseUrl":"https://api.openai.com/v1",
                                  "model":"gpt-4o-mini",
                                  "apiKey":"%s",
                                  "enabled":true,
                                  "active":true,
                                  "clearApiKey":false
                                }
                                """.formatted(secret)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.credentialConfigured").value(true))
                .andReturn();
        String savedBody = saved.getResponse().getContentAsString();
        assertFalse(savedBody.contains(secret));
        LlmProviderConfiguration stored = providerRepository.findById(LlmProviderType.OPENAI).orElseThrow();
        assertFalse(stored.getEncryptedApiKey().contains(secret));
        assertEquals(secret, encryptionService.decrypt(stored.getEncryptedApiKey()));

        mockMvc.perform(get("/api/v1/admin/providers")
                        .header("Authorization", "Bearer " + admin.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].active").value(true));

        UUID adminId = accountRepository.findByEmail(admin.email()).orElseThrow().getId();
        mockMvc.perform(put("/api/v1/admin/users/{accountId}", adminId)
                        .header("Authorization", "Bearer " + admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"enabled":false}
                                """))
                .andExpect(status().isConflict());

        UUID userId = accountRepository.findByEmail(user.email()).orElseThrow().getId();
        mockMvc.perform(put("/api/v1/admin/users/{accountId}", userId)
                        .header("Authorization", "Bearer " + admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"enabled":false}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false));

        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + user.token()))
                .andExpect(status().isUnauthorized());
        assertFalse(accountRepository.findById(userId).orElseThrow().isEnabled());
    }

    private RegisteredAccount register(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"StrongPassword123!"}
                                """.formatted(email)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode response = objectMapper.readTree(result.getResponse().getContentAsString());
        return new RegisteredAccount(email, response.get("accessToken").asText());
    }

    private record RegisteredAccount(String email, String token) {
    }
}
