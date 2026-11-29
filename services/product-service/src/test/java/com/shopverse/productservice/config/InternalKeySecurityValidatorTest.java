package com.shopverse.productservice.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InternalKeySecurityValidatorTest {

    @Test
    @DisplayName("Validator: In production environment without INTERNAL_SERVICE_KEY, startup fails with IllegalStateException")
    void shouldFailStartupWhenInternalKeyIsMissingInProduction() {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles("production");

        InternalKeySecurityValidator validator = new InternalKeySecurityValidator(env, null);

        assertThatThrownBy(validator::validateInternalKey)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("FATAL: INTERNAL_SERVICE_KEY environment variable is required outside local development");
    }

    @Test
    @DisplayName("Validator: In production environment with weak or default secret, startup fails with IllegalStateException")
    void shouldFailStartupWhenInternalKeyIsDefaultOrWeakInProduction() {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles("production");

        InternalKeySecurityValidator validator = new InternalKeySecurityValidator(env, "ShopVerseInternalServiceSecretKey12345!");

        assertThatThrownBy(validator::validateInternalKey)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("FATAL: INTERNAL_SERVICE_KEY is using a weak or default value");
    }

    @Test
    @DisplayName("Validator: In production environment with strong secret, validation succeeds")
    void shouldPassValidationWhenInternalKeyIsStrongInProduction() {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles("production");

        String strongSecret = "A_Super_Strong_Randomly_Generated_Internal_Key_2026_XYZ_9876543210!";
        InternalKeySecurityValidator validator = new InternalKeySecurityValidator(env, strongSecret);

        assertThatCode(validator::validateInternalKey).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Validator: In local/test environment, validation succeeds even with development test key")
    void shouldPassValidationInTestProfile() {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles("test");

        InternalKeySecurityValidator validator = new InternalKeySecurityValidator(env, "ShopVerseInternalServiceSecretKey12345!");

        assertThatCode(validator::validateInternalKey).doesNotThrowAnyException();
    }
}

