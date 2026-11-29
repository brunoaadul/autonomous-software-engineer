package com.ase.application;

import com.ase.api.AdminAccountResponse;
import com.ase.api.AdminAccountStatusRequest;
import com.ase.api.AdminOverviewResponse;
import com.ase.api.AdminOperationResponse;
import com.ase.api.AdminProjectResponse;
import com.ase.api.AdminProviderResponse;
import com.ase.api.AdminProviderUpdateRequest;
import com.ase.domain.Account;
import com.ase.domain.LlmProviderConfiguration;
import com.ase.domain.LlmProviderType;
import com.ase.domain.Project;
import com.ase.infrastructure.AccountRepository;
import com.ase.infrastructure.AdminModelProvider;
import com.ase.infrastructure.ApiSessionRepository;
import com.ase.infrastructure.LlmProviderConfigurationRepository;
import com.ase.infrastructure.ProjectRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class AdminService {

    private static final int ADMIN_LIST_LIMIT = 100;
    private static final String DEFAULT_OLLAMA_URL = "http://localhost:11434";
    private static final String DEFAULT_OLLAMA_MODEL = "qwen2.5-coder:7b";

    private final AccountRepository accountRepository;
    private final ProjectRepository projectRepository;
    private final ApiSessionRepository sessionRepository;
    private final LlmProviderConfigurationRepository providerRepository;
    private final AdminSecretEncryptionService encryptionService;
    private final ObjectProvider<AdminModelProvider> modelProvider;
    private final Set<String> adminEmails;

    public AdminService(
            AccountRepository accountRepository,
            ProjectRepository projectRepository,
            ApiSessionRepository sessionRepository,
            LlmProviderConfigurationRepository providerRepository,
            AdminSecretEncryptionService encryptionService,
            ObjectProvider<AdminModelProvider> modelProvider,
            @org.springframework.beans.factory.annotation.Value("${app.admin.emails:}") String configuredAdmins) {
        this.accountRepository = accountRepository;
        this.projectRepository = projectRepository;
        this.sessionRepository = sessionRepository;
        this.providerRepository = providerRepository;
        this.encryptionService = encryptionService;
        this.modelProvider = modelProvider;
        this.adminEmails = Arrays.stream(configuredAdmins.split(","))
                .map(String::strip)
                .filter(email -> !email.isEmpty())
                .map(email -> email.toLowerCase(Locale.ROOT))
                .collect(Collectors.toUnmodifiableSet());
    }

    @Transactional(readOnly = true)
    public AdminOverviewResponse overview() {
        String activeProvider = providerRepository.findByActiveTrueAndEnabledTrue()
                .map(configuration -> configuration.getProvider().name())
                .orElse("NOT_CONFIGURED");
        return new AdminOverviewResponse(
                accountRepository.count(),
                accountRepository.countByEnabledTrue(),
                projectRepository.count(),
                activeProvider,
                encryptionService.isConfigured());
    }

    @Transactional(readOnly = true)
    public List<AdminProviderResponse> providers() {
        return Arrays.stream(LlmProviderType.values())
                .map(type -> providerRepository.findById(type)
                        .map(this::toProviderResponse)
                        .orElseGet(() -> defaultProvider(type)))
                .toList();
    }

    @Transactional
    public AdminProviderResponse updateProvider(String providerName, AdminProviderUpdateRequest request) {
        LlmProviderType type = parseProvider(providerName);
        String model = request.model() == null ? "" : request.model().strip();
        if (model.isBlank() || model.length() > 200 || model.chars().anyMatch(Character::isISOControl)) {
            throw badRequest("Enter a valid model or deployment name.");
        }
        String baseUrl = normalizeBaseUrl(type, request.baseUrl());
        String apiVersion = request.apiVersion() == null ? "" : request.apiVersion().strip();
        if (type == LlmProviderType.AZURE_OPENAI && apiVersion.isBlank()) {
            apiVersion = "2024-10-21";
        }

        LlmProviderConfiguration configuration = providerRepository.findById(type)
                .orElseGet(() -> new LlmProviderConfiguration(type, baseUrl, model));
        String encryptedApiKey = configuration.getEncryptedApiKey();
        if (request.clearApiKey()) {
            encryptedApiKey = null;
        } else if (request.apiKey() != null && !request.apiKey().isBlank()) {
            String apiKey = request.apiKey().strip();
            if (apiKey.length() > 4096 || apiKey.chars().anyMatch(Character::isISOControl)) {
                throw badRequest("The provider credential is invalid.");
            }
            encryptedApiKey = encryptionService.encrypt(apiKey);
        }

        if (request.active() && !request.enabled()) {
            throw badRequest("An active provider must be enabled.");
        }
        if (type == LlmProviderType.AZURE_OPENAI
                && !model.matches("[A-Za-z0-9._-]{1,200}")) {
            throw badRequest("Azure OpenAI model must be a valid deployment name.");
        }
        if ((request.enabled() || request.active())
                && type.requiresApiKey()
                && (encryptedApiKey == null || encryptedApiKey.isBlank())) {
            throw badRequest("Save an API key before enabling this provider.");
        }
        if (request.active()) {
            providerRepository.findAll().stream()
                    .filter(existing -> existing.isActive())
                    .forEach(existing -> existing.setActive(false));
            providerRepository.flush();
        }
        configuration.configure(
                baseUrl,
                model,
                apiVersion.isBlank() ? null : apiVersion,
                encryptedApiKey,
                request.enabled(),
                request.active());
        return toProviderResponse(providerRepository.save(configuration));
    }

    @Transactional(readOnly = true)
    public List<AdminAccountResponse> users() {
        return accountRepository.findAllByOrderByCreatedAtDesc(PageRequest.of(0, ADMIN_LIST_LIMIT))
                .stream()
                .map(account -> new AdminAccountResponse(
                        account.getId(),
                        account.getEmail(),
                        account.isEnabled(),
                        adminEmails.contains(account.getEmail().toLowerCase(Locale.ROOT)),
                        account.hasSavedPaymentMethod(),
                        account.getCreatedAt(),
                        account.getTrialEndsAt()))
                .toList();
    }

    @Transactional
    public AdminAccountResponse updateAccount(
            java.util.UUID actingAdminId,
            java.util.UUID targetAccountId,
            AdminAccountStatusRequest request) {
        Account account = accountRepository.findById(targetAccountId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found."));
        boolean enabled = request.enabled();
        if (!enabled && (actingAdminId.equals(targetAccountId)
                || adminEmails.contains(account.getEmail().toLowerCase(Locale.ROOT)))) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "An administrator account cannot be disabled.");
        }
        account.setEnabled(enabled);
        if (!enabled) {
            sessionRepository.deleteAllByAccount_Id(targetAccountId);
        }
        return new AdminAccountResponse(
                account.getId(),
                account.getEmail(),
                account.isEnabled(),
                adminEmails.contains(account.getEmail().toLowerCase(Locale.ROOT)),
                account.hasSavedPaymentMethod(),
                account.getCreatedAt(),
                account.getTrialEndsAt());
    }

    @Transactional(readOnly = true)
    public List<AdminProjectResponse> projects() {
        return projectRepository.findAllByOrderByCreatedAtDesc(PageRequest.of(0, ADMIN_LIST_LIMIT))
                .stream()
                .map(this::toProjectResponse)
                .toList();
    }

    public AdminOperationResponse testProvider(String providerName) {
        LlmProviderType type = parseProvider(providerName);
        AdminModelProvider configuredProvider = modelProvider.getIfAvailable();
        if (configuredProvider == null) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Set app.ai.provider=admin to enable dashboard-managed model providers.");
        }
        configuredProvider.test(type);
        return new AdminOperationResponse(true, "Provider connection and model response verified.");
    }

    private AdminProviderResponse toProviderResponse(LlmProviderConfiguration configuration) {
        return new AdminProviderResponse(
                configuration.getProvider().name(),
                displayName(configuration.getProvider()),
                configuration.getBaseUrl(),
                configuration.getModel(),
                configuration.getApiVersion(),
                configuration.isEnabled(),
                configuration.isActive(),
                configuration.getProvider() == LlmProviderType.OLLAMA || configuration.hasApiKey(),
                configuration.getUpdatedAt());
    }

    private AdminProviderResponse defaultProvider(LlmProviderType type) {
        return new AdminProviderResponse(
                type.name(),
                displayName(type),
                defaultBaseUrl(type),
                type == LlmProviderType.OLLAMA ? DEFAULT_OLLAMA_MODEL : "",
                type == LlmProviderType.AZURE_OPENAI ? "2024-10-21" : null,
                false,
                false,
                false,
                null);
    }

    private AdminProjectResponse toProjectResponse(Project project) {
        return new AdminProjectResponse(
                project.getId(),
                project.getName(),
                project.getAccount().getEmail(),
                project.getRepositoryUrl(),
                project.getCreatedAt());
    }

    private static String displayName(LlmProviderType type) {
        return switch (type) {
            case OPENAI -> "OpenAI";
            case ANTHROPIC -> "Anthropic";
            case GOOGLE -> "Google Gemini";
            case AZURE_OPENAI -> "Azure OpenAI";
            case OPENAI_COMPATIBLE -> "OpenAI-compatible";
            case OLLAMA -> "Ollama (local)";
        };
    }

    private static String defaultBaseUrl(LlmProviderType type) {
        return switch (type) {
            case OPENAI -> "https://api.openai.com/v1";
            case ANTHROPIC -> "https://api.anthropic.com/v1";
            case GOOGLE -> "https://generativelanguage.googleapis.com/v1beta";
            case AZURE_OPENAI, OPENAI_COMPATIBLE -> "";
            case OLLAMA -> DEFAULT_OLLAMA_URL;
        };
    }

    private static LlmProviderType parseProvider(String provider) {
        try {
            return LlmProviderType.fromPath(provider);
        } catch (IllegalArgumentException exception) {
            throw badRequest(exception.getMessage());
        }
    }

    private static String normalizeBaseUrl(LlmProviderType type, String value) {
        String input = value == null || value.isBlank() ? defaultBaseUrl(type) : value.strip();
        if (input.isBlank()) {
            throw badRequest("A provider base URL is required.");
        }
        try {
            URI uri = URI.create(input);
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            boolean localHttpProvider = (type == LlmProviderType.OLLAMA
                    || type == LlmProviderType.OPENAI_COMPATIBLE)
                    && "http".equals(scheme)
                    && uri.getHost() != null
                    && Set.of("localhost", "127.0.0.1", "::1").contains(uri.getHost().toLowerCase(Locale.ROOT));
            if ((!localHttpProvider && !"https".equals(scheme))
                    || uri.getHost() == null
                    || uri.getUserInfo() != null
                    || uri.getQuery() != null
                    || uri.getFragment() != null) {
                throw badRequest("Provider URLs must use HTTPS. HTTP is allowed only for loopback Ollama or compatible endpoints.");
            }
            return input.replaceAll("/+$", "");
        } catch (IllegalArgumentException exception) {
            throw badRequest("Enter a valid provider base URL.");
        }
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
