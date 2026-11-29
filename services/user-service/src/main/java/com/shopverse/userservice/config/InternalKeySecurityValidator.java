package com.shopverse.userservice.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Validates internal service-to-service API keys using constant-time byte comparison.
 */
@Component
public class InternalKeySecurityValidator {

    private static final Logger log = LoggerFactory.getLogger(InternalKeySecurityValidator.class);

    private final String expectedInternalKey;

    public InternalKeySecurityValidator(@Value("${app.service.internal-key:}") String expectedInternalKey) {
        this.expectedInternalKey = expectedInternalKey != null ? expectedInternalKey.trim() : "";
    }

    public void validateInternalKey(String providedKey) {
        if (expectedInternalKey.isBlank()) {
            log.error("Internal service key is not configured on User Service; failing closed for internal endpoint access");
            throw new AccessDeniedException("Internal service authentication is not configured");
        }
        if (providedKey == null || providedKey.isBlank()) {
            log.warn("Rejected internal address request: missing X-Internal-Service-Key header");
            throw new AccessDeniedException("Missing internal service key");
        }

        byte[] expectedBytes = expectedInternalKey.getBytes(StandardCharsets.UTF_8);
        byte[] providedBytes = providedKey.trim().getBytes(StandardCharsets.UTF_8);
        if (!MessageDigest.isEqual(expectedBytes, providedBytes)) {
            log.warn("Rejected internal address request: invalid X-Internal-Service-Key");
            throw new AccessDeniedException("Invalid internal service key");
        }
    }
}
