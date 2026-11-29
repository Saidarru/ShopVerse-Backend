package com.shopverse.paymentservice.config;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;

@Component
public class InternalKeySecurityValidator {

    private static final Logger log = LoggerFactory.getLogger(InternalKeySecurityValidator.class);
    private static final List<String> LOCAL_DEV_PROFILES = List.of("test", "dev", "local");

    private final Environment environment;
    private final String internalKey;

    public InternalKeySecurityValidator(
            Environment environment,
            @Value("${app.service.internal-key:}") String internalKey) {
        this.environment = environment;
        this.internalKey = internalKey;
    }

    @PostConstruct
    public void validateInternalKey() {
        boolean isLocalDev = Arrays.stream(environment.getActiveProfiles())
                .anyMatch(LOCAL_DEV_PROFILES::contains);

        if (!isLocalDev) {
            if (internalKey == null || internalKey.isBlank()) {
                throw new IllegalStateException(
                        "FATAL: INTERNAL_SERVICE_KEY environment variable is required outside local development, but was missing or empty."
                );
            }
            if (internalKey.length() < 32 || internalKey.contains("placeholder") || "ShopVerseInternalServiceSecretKey12345!".equals(internalKey)) {
                throw new IllegalStateException(
                        "FATAL: INTERNAL_SERVICE_KEY is using a weak or default value. A strong secret (at least 32 characters) must be configured."
                );
            }
            log.info("INTERNAL_SERVICE_KEY validation passed for environment.");
        } else {
            log.info("Running in local/test profile. Internal service key presence verified: {}", (internalKey != null && !internalKey.isBlank()));
        }
    }
}

