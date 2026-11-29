package com.ase.application;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

@Service
public class AdminSecretEncryptionService {

    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;
    private final byte[] key;
    private final SecureRandom secureRandom = new SecureRandom();

    public AdminSecretEncryptionService(
            @Value("${app.admin.encryption-key:}") String configuredKey) {
        if (configuredKey == null || configuredKey.isBlank()) {
            this.key = null;
            return;
        }
        try {
            this.key = Base64.getDecoder().decode(configuredKey.strip());
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("APP_ADMIN_ENCRYPTION_KEY must be Base64 encoded.", exception);
        }
        if (key.length != 32) {
            throw new IllegalArgumentException("APP_ADMIN_ENCRYPTION_KEY must decode to exactly 32 bytes.");
        }
    }

    public boolean isConfigured() {
        return key != null;
    }

    public String encrypt(String plaintext) {
        requireKey();
        byte[] nonce = new byte[NONCE_BYTES];
        secureRandom.nextBytes(nonce);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_BITS, nonce));
            byte[] encrypted = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            byte[] output = Arrays.copyOf(nonce, nonce.length + encrypted.length);
            System.arraycopy(encrypted, 0, output, nonce.length, encrypted.length);
            return Base64.getEncoder().encodeToString(output);
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Provider credential encryption failed.", exception);
        }
    }

    public String decrypt(String ciphertext) {
        requireKey();
        try {
            byte[] input = Base64.getDecoder().decode(ciphertext);
            if (input.length <= NONCE_BYTES) {
                throw new IllegalArgumentException("Encrypted provider credential is invalid.");
            }
            byte[] nonce = Arrays.copyOfRange(input, 0, NONCE_BYTES);
            byte[] encrypted = Arrays.copyOfRange(input, NONCE_BYTES, input.length);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_BITS, nonce));
            return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException exception) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "The stored provider credential could not be decrypted. Check APP_ADMIN_ENCRYPTION_KEY.",
                    exception);
        }
    }

    private void requireKey() {
        if (!isConfigured()) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Set APP_ADMIN_ENCRYPTION_KEY to a Base64-encoded 32-byte key before saving provider credentials.");
        }
    }
}
