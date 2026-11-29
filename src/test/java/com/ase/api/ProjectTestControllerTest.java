package com.ase.api;

import com.ase.application.AccountBillingService;
import com.ase.application.ContainerTestRunner;
import com.ase.application.ModelProvider;
import com.ase.infrastructure.AccountRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProjectTestControllerTest {

    private final List<Path> createdWorkspaces = new ArrayList<>();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private AccountBillingService accountBillingService;

    @Autowired
    private ObjectMapper objectMapper;

    @Value("${app.workspaces.root}")
    private String workspaceRoot;

    @MockitoBean
    private ContainerTestRunner containerTestRunner;

    @MockitoBean
    private ModelProvider modelProvider;

    @AfterEach
    void cleanWorkspaces() throws Exception {
        for (Path workspace : createdWorkspaces) {
            if (Files.exists(workspace)) {
                try (var paths = Files.walk(workspace)) {
                    for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                        Files.deleteIfExists(path);
                    }
                }
            }
        }
    }

    @Test
    void executesAndReportsAnIsolatedTestRunForAnApprovedTask() throws Exception {
        RegisteredAccount account = register("test-run");
        enablePaymentMethod(account.accountId());
        UUID projectId = createProject(account);
        UUID taskId = submitApprovedTask(account, projectId);

        Path projectWorkspace = Path.of(workspaceRoot).resolve(projectId.toString());
        createdWorkspaces.add(projectWorkspace);
        Files.createDirectories(projectWorkspace);
        Files.writeString(projectWorkspace.resolve("pom.xml"), "<project/>");
        Files.writeString(projectWorkspace.resolve(".env"), "TEST_SECRET=do-not-copy");

        when(containerTestRunner.execute(any(), any(), anyString(), any(), anyInt()))
                .thenAnswer(invocation -> {
                    Path sandbox = invocation.getArgument(1);
                    assertTrue(Files.isRegularFile(sandbox.resolve("pom.xml")));
                    assertFalse(Files.exists(sandbox.resolve(".env")));
                    Path report = sandbox.resolve("target/surefire-reports/TEST-Sample.xml");
                    Files.createDirectories(report.getParent());
                    Files.writeString(report,
                            "<testsuite tests=\"3\" failures=\"1\" errors=\"0\" skipped=\"1\"/>");
                    return new ContainerTestRunner.TestProcessResult(
                            1,
                            "Tests run: 3, Failures: 1, Errors: 0, Skipped: 1",
                            false);
                });

        MvcResult started = mockMvc.perform(post(
                        "/api/v1/projects/{projectId}/tasks/{taskId}/test-runs", projectId, taskId)
                        .header("Authorization", "Bearer " + account.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"framework":"MAVEN","timeoutSeconds":60}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.taskId").value(taskId.toString()))
                .andReturn();

        UUID runId = UUID.fromString(objectMapper.readTree(started.getResponse().getContentAsString())
                .get("id").asText());
        JsonNode completed = waitForCompletion(account.token(), projectId, taskId, runId);
        assertEquals("FAILED", completed.get("status").asText());
        assertEquals(3, completed.get("testCount").asInt());
        assertEquals(1, completed.get("failureCount").asInt());
        assertEquals(1, completed.get("skippedCount").asInt());

        mockMvc.perform(get("/api/v1/projects/{projectId}/tasks/{taskId}/test-runs", projectId, taskId)
                        .header("Authorization", "Bearer " + account.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
        mockMvc.perform(get(
                        "/api/v1/projects/{projectId}/tasks/{taskId}/execution-history",
                        projectId,
                        taskId)
                        .header("Authorization", "Bearer " + account.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[0].eventType").value("TEST_RUN"))
                .andExpect(jsonPath("$[0].status").value("FAILED"))
                .andExpect(jsonPath("$[1].eventType").value("TEST_RUN"))
                .andExpect(jsonPath("$[1].status").value("QUEUED"));
    }

    @Test
    void rejectsUnownedTasksAndInvalidTestDirectories() throws Exception {
        RegisteredAccount owner = register("test-owner");
        RegisteredAccount other = register("test-other");
        enablePaymentMethod(owner.accountId());
        enablePaymentMethod(other.accountId());
        UUID projectId = createProject(owner);
        UUID taskId = submitApprovedTask(owner, projectId);

        mockMvc.perform(post(
                        "/api/v1/projects/{projectId}/tasks/{taskId}/test-runs", projectId, taskId)
                        .header("Authorization", "Bearer " + other.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"framework":"MAVEN","timeoutSeconds":60}
                                """))
                .andExpect(status().isNotFound());

        Path projectWorkspace = Path.of(workspaceRoot).resolve(projectId.toString());
        createdWorkspaces.add(projectWorkspace);
        Files.createDirectories(projectWorkspace);
        Files.writeString(projectWorkspace.resolve("pom.xml"), "<project/>");

        mockMvc.perform(post(
                        "/api/v1/projects/{projectId}/tasks/{taskId}/test-runs", projectId, taskId)
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"framework":"MAVEN","workingDirectory":"../outside","timeoutSeconds":60}
                                """))
                .andExpect(status().isBadRequest());

        when(containerTestRunner.execute(any(), any(), anyString(), any(), anyInt()))
                .thenThrow(new IllegalStateException("simulated runner failure"));
        MvcResult started = mockMvc.perform(post(
                        "/api/v1/projects/{projectId}/tasks/{taskId}/test-runs", projectId, taskId)
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"framework":"MAVEN","timeoutSeconds":60}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        UUID runId = UUID.fromString(objectMapper.readTree(started.getResponse().getContentAsString())
                .get("id").asText());
        JsonNode completed = waitForCompletion(owner.token(), projectId, taskId, runId);
        assertEquals("ERROR", completed.get("status").asText());
        assertTrue(completed.get("output").asText().contains("simulated runner failure"));
    }

    @Test
    void appliesOnlyRepairsThatPassAnIsolatedTestRerun() throws Exception {
        RegisteredAccount account = register("test-repair");
        enablePaymentMethod(account.accountId());
        UUID projectId = createProject(account);
        UUID taskId = submitApprovedTask(account, projectId);

        Path projectWorkspace = Path.of(workspaceRoot).resolve(projectId.toString());
        createdWorkspaces.add(projectWorkspace);
        Files.createDirectories(projectWorkspace.resolve("src/main/java/example"));
        Files.writeString(projectWorkspace.resolve("pom.xml"), "<project/>");
        Path sourceFile = projectWorkspace.resolve("src/main/java/example/Calculator.java");
        String originalSource = "package example;\npublic class Calculator { public int value() { return 0; } }";
        String verifiedSource = "package example;\npublic class Calculator { public int value() { return 42; } }";
        String rejectedSource = "package example;\npublic class Calculator { public int value() { return 43; } }";
        Files.writeString(sourceFile, originalSource);

        TestRepairPlan firstPlan = new TestRepairPlan(
                "The calculator returns the default value instead of the expected result.",
                "Return the expected value from Calculator.value.",
                List.of(new ProposedRepairChange("src/main/java/example/Calculator.java", verifiedSource)));
        TestRepairPlan secondPlan = new TestRepairPlan(
                "A later test run exposed another expected value.",
                "Try a different result value.",
                List.of(new ProposedRepairChange("src/main/java/example/Calculator.java", rejectedSource)));
        when(modelProvider.generate(anyString(), anyString()))
                .thenReturn(objectMapper.writeValueAsString(firstPlan), objectMapper.writeValueAsString(secondPlan));

        AtomicInteger executions = new AtomicInteger();
        when(containerTestRunner.execute(any(), any(), anyString(), any(), anyInt()))
                .thenAnswer(invocation -> {
                    int execution = executions.incrementAndGet();
                    Path sandbox = invocation.getArgument(1);
                    Path sandboxSource = sandbox.resolve("src/main/java/example/Calculator.java");
                    if (execution == 2) {
                        assertEquals(verifiedSource, Files.readString(sandboxSource));
                        return new ContainerTestRunner.TestProcessResult(0, "Tests passed.", false);
                    }
                    if (execution == 4) {
                        assertEquals(rejectedSource, Files.readString(sandboxSource));
                        return new ContainerTestRunner.TestProcessResult(1, "The proposed fix still fails.", false);
                    }
                    return new ContainerTestRunner.TestProcessResult(
                            1,
                            "Tests run: 1, Failures: 1, AssertionError: expected a calculated result. attempt-" + execution,
                            false);
                });

        UUID failedRunId = runFailingTest(account, projectId, taskId);
        JsonNode appliedRepair = startAndWaitForRepair(account, projectId, taskId, failedRunId);
        assertEquals("APPLIED", appliedRepair.get("status").asText());
        assertEquals(0, appliedRepair.get("verificationExitCode").asInt());
        assertEquals(verifiedSource, Files.readString(sourceFile));
        mockMvc.perform(get("/api/v1/projects/{projectId}/codebase/files/history", projectId)
                        .header("Authorization", "Bearer " + account.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].path").value("src/main/java/example/Calculator.java"))
                .andExpect(jsonPath("$[0].status").value("APPLIED"));

        UUID secondFailedRunId = runFailingTest(account, projectId, taskId);
        JsonNode rejectedRepair = startAndWaitForRepair(account, projectId, taskId, secondFailedRunId);
        assertEquals("VERIFICATION_FAILED", rejectedRepair.get("status").asText());
        assertEquals(1, rejectedRepair.get("verificationExitCode").asInt());
        assertEquals(verifiedSource, Files.readString(sourceFile));
    }

    @Test
    void implementsAnApprovedTaskOnlyAfterMappedAcceptanceTestsPassInTheSandbox() throws Exception {
        RegisteredAccount account = register("engineering-run");
        enablePaymentMethod(account.accountId());
        UUID projectId = createProject(account);
        UUID taskId = submitApprovedTask(account, projectId);

        Path projectWorkspace = Path.of(workspaceRoot).resolve(projectId.toString());
        createdWorkspaces.add(projectWorkspace);
        Files.createDirectories(projectWorkspace.resolve("src/main/java/example"));
        Files.createDirectories(projectWorkspace.resolve("src/test/java/example"));
        Files.writeString(projectWorkspace.resolve("pom.xml"), "<project/>");
        Files.writeString(projectWorkspace.resolve("src/main/java/example/Feature.java"),
                "package example; public class Feature { public String value() { return \"old\"; } }");

        String testSource = """
                package example;
                class FeatureTest {
                    void testCriterionOne() {}
                    void testCriterionTwo() {}
                    void testCriterionThree() {}
                }
                """;
        String plan = """
                {
                  "summary":"Implemented the requested feature with acceptance tests.",
                  "changes":[
                    {"path":"src/main/java/example/Feature.java","content":"package example; public class Feature { public String value() { return \\"new\\"; } }"},
                    {"path":"src/test/java/example/FeatureTest.java","content":%s}
                  ],
                  "acceptanceTests":[
                    {"criterionIndex":1,"testNames":["testCriterionOne"]},
                    {"criterionIndex":2,"testNames":["testCriterionTwo"]},
                    {"criterionIndex":3,"testNames":["testCriterionThree"]}
                  ]
                }
                """.formatted(objectMapper.writeValueAsString(testSource));
        when(modelProvider.generate(anyString(), anyString())).thenReturn(plan);
        when(containerTestRunner.execute(any(), any(), anyString(), any(), anyInt()))
                .thenAnswer(invocation -> {
                    Path sandbox = invocation.getArgument(1);
                    Path report = sandbox.resolve("target/surefire-reports/TEST-FeatureTest.xml");
                    Files.createDirectories(report.getParent());
                    Files.writeString(report, """
                            <testsuite tests="3" failures="0" errors="0" skipped="0">
                              <testcase name="testCriterionOne"/>
                              <testcase name="testCriterionTwo"/>
                              <testcase name="testCriterionThree"/>
                            </testsuite>
                            """);
                    return new ContainerTestRunner.TestProcessResult(0, "Tests passed.", false);
                });

        MvcResult started = mockMvc.perform(post(
                        "/api/v1/projects/{projectId}/tasks/{taskId}/implementation-runs",
                        projectId,
                        taskId)
                        .header("Authorization", "Bearer " + account.token()))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("QUEUED"))
                .andReturn();
        UUID runId = UUID.fromString(objectMapper.readTree(started.getResponse().getContentAsString())
                .get("id").asText());
        JsonNode completed = waitForEngineeringRun(account.token(), projectId, taskId, runId);

        assertEquals("SUCCEEDED", completed.get("status").asText());
        assertEquals("package example; public class Feature { public String value() { return \"new\"; } }",
                Files.readString(projectWorkspace.resolve("src/main/java/example/Feature.java")));
        assertEquals(testSource, Files.readString(projectWorkspace.resolve("src/test/java/example/FeatureTest.java")));
    }

    private JsonNode waitForCompletion(String token, UUID projectId, UUID taskId, UUID runId) throws Exception {
        long deadline = System.currentTimeMillis() + 5000;
        JsonNode response = null;
        while (System.currentTimeMillis() < deadline) {
            MvcResult result = mockMvc.perform(get(
                            "/api/v1/projects/{projectId}/tasks/{taskId}/test-runs/{runId}",
                            projectId, taskId, runId)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andReturn();
            response = objectMapper.readTree(result.getResponse().getContentAsString());
            if (!response.get("status").asText().equals("QUEUED")
                    && !response.get("status").asText().equals("RUNNING")) {
                return response;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("Test execution did not complete before timeout: " + response);
    }

    private JsonNode waitForEngineeringRun(String token, UUID projectId, UUID taskId, UUID runId)
            throws Exception {
        long deadline = System.currentTimeMillis() + 10000;
        JsonNode response = null;
        while (System.currentTimeMillis() < deadline) {
            MvcResult result = mockMvc.perform(get(
                            "/api/v1/projects/{projectId}/tasks/{taskId}/engineering-runs/{runId}",
                            projectId,
                            taskId,
                            runId)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andReturn();
            response = objectMapper.readTree(result.getResponse().getContentAsString());
            if (!response.get("status").asText().equals("QUEUED")
                    && !response.get("status").asText().equals("RUNNING")) {
                return response;
            }
            Thread.sleep(25);
        }
        throw new AssertionError("Engineering run did not complete before timeout: " + response);
    }

    private UUID runFailingTest(RegisteredAccount account, UUID projectId, UUID taskId) throws Exception {
        MvcResult started = mockMvc.perform(post(
                        "/api/v1/projects/{projectId}/tasks/{taskId}/test-runs", projectId, taskId)
                        .header("Authorization", "Bearer " + account.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"framework":"MAVEN","timeoutSeconds":60}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        UUID runId = UUID.fromString(objectMapper.readTree(started.getResponse().getContentAsString())
                .get("id").asText());
        JsonNode completed = waitForCompletion(account.token(), projectId, taskId, runId);
        assertEquals("FAILED", completed.get("status").asText());
        return runId;
    }

    private JsonNode startAndWaitForRepair(
            RegisteredAccount account,
            UUID projectId,
            UUID taskId,
            UUID runId) throws Exception {
        mockMvc.perform(post(
                        "/api/v1/projects/{projectId}/tasks/{taskId}/test-runs/{runId}/repairs",
                        projectId,
                        taskId,
                        runId)
                        .header("Authorization", "Bearer " + account.token()))
                .andExpect(status().isAccepted());
        long deadline = System.currentTimeMillis() + 10000;
        JsonNode response = null;
        while (System.currentTimeMillis() < deadline) {
            MvcResult result = mockMvc.perform(get(
                            "/api/v1/projects/{projectId}/tasks/{taskId}/test-runs/{runId}/repairs",
                            projectId,
                            taskId,
                            runId)
                            .header("Authorization", "Bearer " + account.token()))
                    .andExpect(status().isOk())
                    .andReturn();
            JsonNode repairs = objectMapper.readTree(result.getResponse().getContentAsString());
            if (!repairs.isEmpty()) {
                response = repairs.get(0);
                String status = response.get("status").asText();
                if (!status.equals("QUEUED") && !status.equals("ANALYZING")
                        && !status.equals("VERIFYING") && !status.equals("APPLYING")) {
                    return response;
                }
            }
            Thread.sleep(25);
        }
        throw new AssertionError("Test repair did not complete before timeout: " + response);
    }

    private UUID submitApprovedTask(RegisteredAccount account, UUID projectId) throws Exception {
        MvcResult submitted = mockMvc.perform(post("/api/v1/projects/{projectId}/tasks", projectId)
                        .header("Authorization", "Bearer " + account.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"description":"Implement the audit endpoint with acceptance criteria and tests, then verify the response remains stable."}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        UUID taskId = UUID.fromString(objectMapper.readTree(submitted.getResponse().getContentAsString())
                .get("id").asText());
        mockMvc.perform(put("/api/v1/projects/{projectId}/tasks/{taskId}/review", projectId, taskId)
                        .header("Authorization", "Bearer " + account.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"APPROVE\"}"))
                .andExpect(status().isOk());
        return taskId;
    }

    private UUID createProject(RegisteredAccount account) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/projects")
                        .header("Authorization", "Bearer " + account.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Test runner project","description":"An integration test project.","objective":"Verify isolated tests."}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText());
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
