package com.ase.infrastructure;

import com.ase.application.ModelProvider;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class OllamaModelProviderTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void sendsJsonChatRequestAndReturnsLocalModelContent() throws Exception {
        AtomicReference<String> requestBody = new AtomicReference<>();
        HttpServer server = startServer(200, """
                {"message":{"content":"{\\"interpretation\\":\\"Implement change\\",\\"clarificationQuestions\\":[],\\"implementationPlan\\":[\\"Test\\"]}"}}
                """, requestBody);
        try {
            ModelProvider provider = providerFor(server);

            String result = provider.generate("system prompt", "user prompt");

            JsonNode sent = objectMapper.readTree(requestBody.get());
            assertEquals("qwen2.5-coder:7b", sent.path("model").asText());
            assertEquals("json", sent.path("format").asText());
            assertEquals("system prompt", sent.path("messages").get(0).path("content").asText());
            assertEquals("user prompt", sent.path("messages").get(1).path("content").asText());
            assertEquals("""
                    {"interpretation":"Implement change","clarificationQuestions":[],"implementationPlan":["Test"]}
                    """.trim(), result);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void rejectsNonLoopbackOllamaUrls() {
        assertThrows(IllegalArgumentException.class, () -> new OllamaModelProvider(
                objectMapper,
                "http://example.com:11434",
                "model",
                Duration.ofSeconds(1),
                Duration.ofSeconds(1)));
    }

    @Test
    void reportsNonSuccessfulOllamaResponses() throws Exception {
        HttpServer server = startServer(500, "{\"error\":\"unavailable\"}", new AtomicReference<>());
        try {
            ModelProvider provider = providerFor(server);
            assertThrows(ResponseStatusException.class, () -> provider.generate("system", "user"));
        } finally {
            server.stop(0);
        }
    }

    private HttpServer startServer(
            int status,
            String response,
            AtomicReference<String> requestBody) throws IOException {
        HttpServer server = HttpServer.create(
                new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        server.createContext("/api/chat", exchange -> {
            byte[] request = exchange.getRequestBody().readAllBytes();
            requestBody.set(new String(request, StandardCharsets.UTF_8));
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            byte[] body = response.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        return server;
    }

    private ModelProvider providerFor(HttpServer server) {
        return new OllamaModelProvider(
                objectMapper,
                "http://127.0.0.1:" + server.getAddress().getPort(),
                "qwen2.5-coder:7b",
                Duration.ofSeconds(1),
                Duration.ofSeconds(2));
    }
}
