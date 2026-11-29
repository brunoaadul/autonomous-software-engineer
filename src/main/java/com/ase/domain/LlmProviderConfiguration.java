package com.ase.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "llm_provider_configurations")
public class LlmProviderConfiguration {

    @Id
    @Enumerated(EnumType.STRING)
    @Column(length = 40)
    private LlmProviderType provider;

    @Column(nullable = false, length = 2000)
    private String baseUrl;

    @Column(nullable = false, length = 200)
    private String model;

    @Column(name = "api_version", length = 100)
    private String apiVersion;

    @Column(name = "encrypted_api_key", length = 8192)
    private String encryptedApiKey;

    @Column(nullable = false)
    private boolean enabled;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected LlmProviderConfiguration() {
    }

    public LlmProviderConfiguration(LlmProviderType provider, String baseUrl, String model) {
        this.provider = provider;
        this.baseUrl = baseUrl;
        this.model = model;
        this.enabled = true;
        this.updatedAt = Instant.now();
    }

    public void configure(
            String baseUrl,
            String model,
            String apiVersion,
            String encryptedApiKey,
            boolean enabled,
            boolean active) {
        this.baseUrl = baseUrl;
        this.model = model;
        this.apiVersion = apiVersion;
        this.encryptedApiKey = encryptedApiKey;
        this.enabled = enabled;
        this.active = active;
        this.updatedAt = Instant.now();
    }

    public void setActive(boolean active) {
        this.active = active;
        this.updatedAt = Instant.now();
    }

    public LlmProviderType getProvider() {
        return provider;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public String getModel() {
        return model;
    }

    public String getApiVersion() {
        return apiVersion;
    }

    public String getEncryptedApiKey() {
        return encryptedApiKey;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public boolean isActive() {
        return active;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public boolean hasApiKey() {
        return encryptedApiKey != null && !encryptedApiKey.isBlank();
    }
}
