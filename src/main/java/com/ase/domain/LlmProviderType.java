package com.ase.domain;

import java.util.Locale;

public enum LlmProviderType {
    OPENAI,
    ANTHROPIC,
    GOOGLE,
    AZURE_OPENAI,
    OPENAI_COMPATIBLE,
    OLLAMA;

    public static LlmProviderType fromPath(String value) {
        try {
            return valueOf(value.strip().replace('-', '_').toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException | NullPointerException exception) {
            throw new IllegalArgumentException("Unsupported LLM provider.");
        }
    }

    public boolean requiresApiKey() {
        return this != OLLAMA;
    }
}
