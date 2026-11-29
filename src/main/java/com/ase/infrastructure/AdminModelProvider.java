package com.ase.infrastructure;

import com.ase.application.AdminSecretEncryptionService;
import com.ase.application.ModelProvider;
import com.ase.domain.LlmProviderConfiguration;
import com.ase.domain.LlmProviderType;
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
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;

@Component
@ConditionalOnProperty(name = "app.ai.provider", havingValue = "admin", matchIfMissing = true)
public class AdminModelProvider implements ModelProvider {

    private static final int MAX_RESPONSE_BYTES = 256 * 1024;
    private static final String ANTHROPIC_VERSION = "2023-06-01";

    private final LlmProviderConfigurationRepository configurationRepository;
    private final AdminSecretEncryptionService encryptionService;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final Duration requestTimeout;

    public AdminModelProvider(
            LlmProviderConfigurationRepository configurationRepository,
            AdminSecretEncryptionService encryptionService,
            ObjectMapper objectMapper,
            @Value("${app.ai.ollama.connect-timeout:PT10S}") Duration connectTimeout,
            @Value("${app.ai.ollama.request-timeout:PT2M}") Duration requestTimeout) {
        this.configurationRepository = configurationRepository;
        this.encryptionService = encryptionService;
        this.objectMapper = objectMapper;
        this.requestTimeout = requestTimeout;
        this.httpClient = HttpClient.newBuilder().connectTimeout(connectTimeout).build();
    }

    @Override
    public String generate(String systemPrompt, String userPrompt) {
        LlmProviderConfiguration configuration = configurationRepository.findByActiveTrueAndEnabledTrue()
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "No active LLM provider is configured in the admin dashboard."));
        return generate(configuration, systemPrompt, userPrompt);
    }

    public void test(LlmProviderType provider) {
        LlmProviderConfiguration configuration = configurationRepository.findById(provider)
                .filter(LlmProviderConfiguration::isEnabled)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Configure and enable this provider before testing it."));
        String response = generate(configuration, "Return only the word OK.", "Reply with OK.");
        if (response.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "The provider returned an empty response.");
        }
    }

    private String generate(
            LlmProviderConfiguration configuration,
            String systemPrompt,
            String userPrompt) {
        LlmProviderType provider = configuration.getProvider();
        String apiKey = null;
        if (provider.requiresApiKey()) {
            if (!configuration.hasApiKey()) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "The active provider has no API key.");
            }
            apiKey = encryptionService.decrypt(configuration.getEncryptedApiKey());
        }

        HttpRequest request = createRequest(configuration, apiKey, systemPrompt, userPrompt);
        try {
            HttpResponse<InputStream> response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream body = response.body()) {
                if (response.statusCode() < 200 || response.statusCode() >= 300) {
                    throw new ResponseStatusException(
                            HttpStatus.BAD_GATEWAY,
                            "The configured LLM provider returned HTTP " + response.statusCode() + ".");
                }
                byte[] responseBytes = body.readNBytes(MAX_RESPONSE_BYTES + 1);
                if (responseBytes.length > MAX_RESPONSE_BYTES) {
                    throw new ResponseStatusException(
                            HttpStatus.BAD_GATEWAY,
                            "The LLM provider response exceeded the allowed size.");
                }
                return extractContent(provider, objectMapper.readTree(responseBytes));
            }
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "The LLM provider request failed.", exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "The LLM request was interrupted.", exception);
        }
    }

    private HttpRequest createRequest(
            LlmProviderConfiguration configuration,
            String apiKey,
            String systemPrompt,
            String userPrompt) {
        LlmProviderType provider = configuration.getProvider();
        ObjectNode body = objectMapper.createObjectNode();
        URI endpoint;
        HttpRequest.Builder request;

        switch (provider) {
            case OPENAI, OPENAI_COMPATIBLE -> {
                endpoint = endpoint(configuration.getBaseUrl(), "chat/completions");
                body.put("model", configuration.getModel());
                body.put("stream", false);
                body.putArray("messages")
                        .addObject().put("role", "system").put("content", systemPrompt);
                body.withArray("messages")
                        .addObject().put("role", "user").put("content", userPrompt);
                request = HttpRequest.newBuilder(endpoint)
                        .header("Authorization", "Bearer " + apiKey);
            }
            case AZURE_OPENAI -> {
                String deployment = URLEncoder.encode(configuration.getModel(), StandardCharsets.UTF_8)
                        .replace("+", "%20");
                endpoint = endpoint(
                        configuration.getBaseUrl(),
                        "openai/deployments/" + deployment + "/chat/completions?api-version="
                                + URLEncoder.encode(configuration.getApiVersion(), StandardCharsets.UTF_8));
                body.put("stream", false);
                body.putArray("messages")
                        .addObject().put("role", "system").put("content", systemPrompt);
                body.withArray("messages")
                        .addObject().put("role", "user").put("content", userPrompt);
                request = HttpRequest.newBuilder(endpoint).header("api-key", apiKey);
            }
            case ANTHROPIC -> {
                endpoint = endpoint(configuration.getBaseUrl(), "messages");
                body.put("model", configuration.getModel());
                body.put("max_tokens", 4096);
                body.put("system", systemPrompt);
                body.putArray("messages")
                        .addObject().put("role", "user").put("content", userPrompt);
                request = HttpRequest.newBuilder(endpoint)
                        .header("x-api-key", apiKey)
                        .header("anthropic-version", ANTHROPIC_VERSION);
            }
            case GOOGLE -> {
                String model = URLEncoder.encode(configuration.getModel(), StandardCharsets.UTF_8)
                        .replace("+", "%20");
                endpoint = endpoint(configuration.getBaseUrl(), "models/" + model + ":generateContent");
                body.putObject("systemInstruction").putArray("parts").addObject().put("text", systemPrompt);
                body.putArray("contents").addObject()
                        .put("role", "user")
                        .putArray("parts").addObject().put("text", userPrompt);
                request = HttpRequest.newBuilder(endpoint).header("x-goog-api-key", apiKey);
            }
            case OLLAMA -> {
                endpoint = endpoint(configuration.getBaseUrl(), "api/chat");
                body.put("model", configuration.getModel());
                body.put("stream", false);
                body.put("format", "json");
                body.putArray("messages")
                        .addObject().put("role", "system").put("content", systemPrompt);
                body.withArray("messages")
                        .addObject().put("role", "user").put("content", userPrompt);
                request = HttpRequest.newBuilder(endpoint);
            }
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported LLM provider.");
        }

        try {
            request.timeout(requestTimeout)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(objectMapper.writeValueAsBytes(body)));
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("The LLM request could not be serialized.", exception);
        }
        return request.build();
    }

    private static URI endpoint(String baseUrl, String path) {
        String normalizedBase = baseUrl.endsWith("/") ? baseUrl : baseUrl + "/";
        return URI.create(normalizedBase).resolve(path);
    }

    private static String extractContent(LlmProviderType provider, JsonNode response) {
        JsonNode content = switch (provider) {
            case OPENAI, OPENAI_COMPATIBLE, AZURE_OPENAI ->
                    response.path("choices").path(0).path("message").path("content");
            case ANTHROPIC -> firstText(response.path("content"));
            case GOOGLE -> firstText(response.path("candidates").path(0).path("content").path("parts"));
            case OLLAMA -> response.path("message").path("content");
        };
        if (!content.isTextual() || content.asText().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "The LLM provider returned no text content.");
        }
        return content.asText();
    }

    private static JsonNode firstText(JsonNode values) {
        if (!values.isArray()) {
            return values;
        }
        for (JsonNode value : values) {
            JsonNode text = value.path("text");
            if (text.isTextual() && !text.asText().isBlank()) {
                return text;
            }
        }
        return values;
    }
}
