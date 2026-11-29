package com.shopverse.aiservice.exception;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.SocketTimeoutException;

import static org.assertj.core.api.Assertions.assertThat;

class AiExceptionClassifierTest {

    @Test
    @DisplayName("Should classify Google GenAI daily free-tier quota exhaustion")
    void dailyQuotaExhaustion_classifiedCorrectly() {
        String rawError = """
                429 Too Many Requests: [Quota exceeded for metric: generativelanguage.googleapis.com/generate_content_free_tier_requests, \
                limit: 20, model: gemini-3.6-flash]
                """;
        RuntimeException ex = new RuntimeException(rawError);

        AiExceptionClassifier.AiErrorInfo info = AiExceptionClassifier.classify(ex);

        assertThat(info.errorType()).isEqualTo(AiExceptionClassifier.AiErrorType.DAILY_QUOTA_EXHAUSTED);
        assertThat(info.userMessage()).isEqualTo("AI service usage limit has been reached. Please try again after the quota resets.");
        assertThat(info.shouldRetry()).isFalse();
        assertThat(info.sanitizedLogMessage()).contains("Gemini Daily Quota Exhausted");
    }

    @Test
    @DisplayName("Should classify RPM rate limiting")
    void rpmRateLimit_classifiedCorrectly() {
        RuntimeException ex = new RuntimeException("429 Too Many Requests: requests per minute rate limit exceeded");

        AiExceptionClassifier.AiErrorInfo info = AiExceptionClassifier.classify(ex);

        assertThat(info.errorType()).isEqualTo(AiExceptionClassifier.AiErrorType.RPM_RATE_LIMITED);
        assertThat(info.userMessage()).contains("high traffic. Please try again in a few moments");
        assertThat(info.shouldRetry()).isTrue();
    }

    @Test
    @DisplayName("Should classify TPM rate limiting")
    void tpmRateLimit_classifiedCorrectly() {
        RuntimeException ex = new RuntimeException("429 Too Many Requests: tokens per minute limit reached");

        AiExceptionClassifier.AiErrorInfo info = AiExceptionClassifier.classify(ex);

        assertThat(info.errorType()).isEqualTo(AiExceptionClassifier.AiErrorType.TPM_RATE_LIMITED);
        assertThat(info.userMessage()).contains("request limit was briefly reached");
        assertThat(info.shouldRetry()).isTrue();
    }

    @Test
    @DisplayName("Should classify billing and spend limit exhaustion")
    void spendLimit_classifiedCorrectly() {
        RuntimeException ex = new RuntimeException("Billing account quota or spend limit exceeded for project");

        AiExceptionClassifier.AiErrorInfo info = AiExceptionClassifier.classify(ex);

        assertThat(info.errorType()).isEqualTo(AiExceptionClassifier.AiErrorType.SPEND_LIMIT_EXHAUSTED);
        assertThat(info.userMessage()).contains("budget limit has been reached");
        assertThat(info.shouldRetry()).isFalse();
    }

    @Test
    @DisplayName("Should classify invalid API key and unauthenticated errors")
    void invalidApiKey_classifiedCorrectly() {
        RuntimeException ex = new RuntimeException("401 UNAUTHENTICATED: API_KEY_INVALID provided in request");

        AiExceptionClassifier.AiErrorInfo info = AiExceptionClassifier.classify(ex);

        assertThat(info.errorType()).isEqualTo(AiExceptionClassifier.AiErrorType.INVALID_API_KEY);
        assertThat(info.userMessage()).contains("authentication configuration error");
        assertThat(info.shouldRetry()).isFalse();
    }

    @Test
    @DisplayName("Should classify unsupported or missing model errors")
    void invalidModel_classifiedCorrectly() {
        RuntimeException ex = new RuntimeException("404 NOT_FOUND: models/gemini-unknown is not found or not supported");

        AiExceptionClassifier.AiErrorInfo info = AiExceptionClassifier.classify(ex);

        assertThat(info.errorType()).isEqualTo(AiExceptionClassifier.AiErrorType.INVALID_MODEL);
        assertThat(info.userMessage()).contains("Configured AI model is currently unavailable or unsupported");
        assertThat(info.shouldRetry()).isFalse();
    }

    @Test
    @DisplayName("Should classify network and socket timeout errors")
    void networkTimeout_classifiedCorrectly() {
        SocketTimeoutException cause = new SocketTimeoutException("Read timed out");
        RuntimeException ex = new RuntimeException("HTTP request failed", cause);

        AiExceptionClassifier.AiErrorInfo info = AiExceptionClassifier.classify(ex);

        assertThat(info.errorType()).isEqualTo(AiExceptionClassifier.AiErrorType.NETWORK_TIMEOUT);
        assertThat(info.userMessage()).contains("response timed out");
        assertThat(info.shouldRetry()).isTrue();
    }

    @Test
    @DisplayName("Should classify 503 service unavailable errors")
    void serviceUnavailable_classifiedCorrectly() {
        RuntimeException ex = new RuntimeException("503 UNAVAILABLE: The service is temporarily overloaded");

        AiExceptionClassifier.AiErrorInfo info = AiExceptionClassifier.classify(ex);

        assertThat(info.errorType()).isEqualTo(AiExceptionClassifier.AiErrorType.SERVICE_UNAVAILABLE);
        assertThat(info.userMessage()).contains("temporarily unavailable");
        assertThat(info.shouldRetry()).isTrue();
    }

    @Test
    @DisplayName("Should sanitize and redact API keys and credentials in log messages")
    void secretSanitization_redactsCredentials() {
        String leakedString = "Call failed with raw key AIzaSyA1B2C3D4E5F6G7H8I9J0K1L2M3N4O5P6 and api_key=secretKey123 and Bearer my-secret-jwt-token";
        String sanitized = AiExceptionClassifier.sanitize(leakedString);

        assertThat(sanitized).doesNotContain("AIzaSyA1B2C3D4E5F6G7H8I9J0K1L2M3N4O5P6");
        assertThat(sanitized).doesNotContain("secretKey123");
        assertThat(sanitized).doesNotContain("my-secret-jwt-token");
        assertThat(sanitized).contains("***REDACTED_API_KEY***");
        assertThat(sanitized).contains("api_key=***REDACTED***");
        assertThat(sanitized).contains("Bearer ***REDACTED***");
    }
}
