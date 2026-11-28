package com.ase.infrastructure;

import com.ase.application.ModelProvider;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Locale;

@Component
@ConditionalOnProperty(name = "app.ai.provider", havingValue = "ollama")
public class OllamaModelProvider implements ModelProvider {

    private static final int MAX_RESPONSE_BYTES = 64 * 1024;

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final URI chatEndpoint;
    private final String model;
    private final Duration requestTimeout;

    public OllamaModelProvider(
            ObjectMapper objectMapper,
            @Value("${app.ai.ollama.base-url:http://localhost:11434}") String baseUrl,
            @Value("${app.ai.ollama.model:qwen2.5-coder:7b}") String model,
            @Value("${app.ai.ollama.connect-timeout:PT5S}") Duration connectTimeout,
            @Value("${app.ai.ollama.request-timeout:PT2M}") Duration requestTimeout) {
        this.objectMapper = objectMapper;
        this.chatEndpoint = chatEndpoint(baseUrl);
        if (model.isBlank() || connectTimeout.isNegative() || connectTimeout.isZero()
                || requestTimeout.isNegative() || requestTimeout.isZero()) {
            throw new IllegalArgumentException("Ollama model and positive timeouts are required.");
        }
        this.model = model;
        this.requestTimeout = requestTimeout;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(connectTimeout)
                .build();
    }

    @Override
    public String generate(String systemPrompt, String userPrompt) {
        byte[] requestBody;
        try {
            requestBody = objectMapper.writeValueAsBytes(createRequest(systemPrompt, userPrompt));
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("The local model request could not be serialized.", exception);
        }

        HttpRequest request = HttpRequest.newBuilder(chatEndpoint)
                .timeout(requestTimeout)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(requestBody))
                .build();

        try {
            HttpResponse<InputStream> response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream body = response.body()) {
                if (response.statusCode() < 200 || response.statusCode() >= 300) {
                    throw new ResponseStatusException(
                            HttpStatus.SERVICE_UNAVAILABLE,
                            "The local Ollama service returned HTTP " + response.statusCode() + ".");
                }
                byte[] responseBytes = body.readNBytes(MAX_RESPONSE_BYTES + 1);
                if (responseBytes.length > MAX_RESPONSE_BYTES) {
                    throw new ResponseStatusException(
                            HttpStatus.BAD_GATEWAY,
                            "The local model response exceeded the allowed size.");
                }
                return extractContent(objectMapper.readTree(responseBytes));
            }
        } catch (IOException exception) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "The local Ollama service could not be reached or read.",
                    exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "The local Ollama request was interrupted.",
                    exception);
        }
    }

    private ObjectNode createRequest(String systemPrompt, String userPrompt) {
        ObjectNode request = objectMapper.createObjectNode();
        request.put("model", model);
        request.put("stream", false);
        request.put("format", "json");
        request.putArray("messages")
                .addObject()
                .put("role", "system")
                .put("content", systemPrompt);
        request.withArray("messages")
                .addObject()
                .put("role", "user")
                .put("content", userPrompt);
        return request;
    }

    private static String extractContent(JsonNode response) {
        JsonNode content = response.path("message").path("content");
        if (!content.isTextual() || content.asText().isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "The local model returned an empty response.");
        }
        return content.asText();
    }

    private static URI chatEndpoint(String baseUrl) {
        URI base = URI.create(baseUrl);
        String host = base.getHost();
        String normalizedHost = host == null
                ? ""
                : host.replace("[", "").replace("]", "").toLowerCase(Locale.ROOT);
        boolean loopbackHost = normalizedHost.equals("localhost")
                || normalizedHost.equals("127.0.0.1")
                || normalizedHost.equals("::1");
        if (!"http".equalsIgnoreCase(base.getScheme())
                || !loopbackHost
                || base.getUserInfo() != null
                || base.getQuery() != null
                || base.getFragment() != null) {
            throw new IllegalArgumentException("Ollama must use a loopback HTTP URL without credentials.");
        }
        return base.resolve("/api/chat");
    }
}
