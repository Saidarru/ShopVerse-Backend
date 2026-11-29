package com.shopverse.aiservice.exception;

import java.util.regex.Pattern;

/**
 * Diagnostic classifier and sanitizer for AI Provider errors (Google Gemini, OpenAI, Anthropic, Spring AI).
 * Categorizes provider failures into actionable operational classes (daily quota, RPM,
 * TPM, spend limit, auth, invalid model, timeout, unavailability), generates user-friendly
 * non-leaking messages, and strictly redacts credentials from diagnostic logs.
 */
public final class AiExceptionClassifier {

    private static final Pattern API_KEY_PATTERN = Pattern.compile("AIza[0-9A-Za-z_\\-]{20,}");
    private static final Pattern KEY_PARAM_PATTERN = Pattern.compile("(?i)(key|api_key|token|secret)=[^&\\s,\";]+");
    private static final Pattern BEARER_PATTERN = Pattern.compile("(?i)bearer\\s+[a-zA-Z0-9_\\.\\-]+");

    public enum AiErrorType {
        DAILY_QUOTA_EXHAUSTED,
        RPM_RATE_LIMITED,
        TPM_RATE_LIMITED,
        SPEND_LIMIT_EXHAUSTED,
        INVALID_API_KEY,
        INVALID_MODEL,
        SERVICE_UNAVAILABLE,
        NETWORK_TIMEOUT,
        UNKNOWN_ERROR
    }

    public record AiErrorInfo(
            AiErrorType errorType,
            String userMessage,
            boolean shouldRetry,
            String sanitizedLogMessage
    ) {}

    private AiExceptionClassifier() {
        // Utility class
    }

    /**
     * Inspects the throwable and its causal chain to categorize the failure and produce
     * a sanitized diagnostic summary and user message.
     */
    public static AiErrorInfo classify(Throwable throwable) {
        if (throwable == null) {
            return new AiErrorInfo(
                    AiErrorType.UNKNOWN_ERROR,
                    "The AI assistant is temporarily unavailable. Please try again shortly.",
                    false,
                    "Unknown null throwable encountered"
            );
        }

        StringBuilder fullTextBuilder = new StringBuilder();
        Throwable current = throwable;
        while (current != null) {
            if (current.getMessage() != null) {
                fullTextBuilder.append(current.getMessage()).append(" | ");
            }
            fullTextBuilder.append(current.getClass().getName()).append(" | ");
            current = current.getCause();
        }

        String rawErrorText = fullTextBuilder.toString();
        String lower = rawErrorText.toLowerCase();
        String sanitizedText = sanitize(rawErrorText);

        // 1. Daily request quota exhausted (e.g. Free tier 20 RPD on gemini, OpenAI free credits)
        if (lower.contains("generate_content_free_tier_requests")
                || (lower.contains("quota exceeded") && (lower.contains("free_tier") || lower.contains("metric") || lower.contains("resource_exhausted") || lower.contains("daily")))
                || lower.contains("free_tier_requests")
                || lower.contains("insufficient_quota")
                || lower.contains("daily request quota")) {
            return new AiErrorInfo(
                    AiErrorType.DAILY_QUOTA_EXHAUSTED,
                    "AI service usage limit has been reached. Please try again after the quota resets.",
                    false,
                    "AI Provider / Gemini Daily Quota Exhausted: " + sanitizedText
            );
        }

        // 2. Spend / Budget limit exhausted
        if (lower.contains("billing") || lower.contains("spend limit") || lower.contains("budget exceeded")
                || lower.contains("billing_disabled") || lower.contains("credit_limit") || lower.contains("billing_not_active")) {
            return new AiErrorInfo(
                    AiErrorType.SPEND_LIMIT_EXHAUSTED,
                    "AI service budget limit has been reached. Please contact the platform administrator.",
                    false,
                    "AI Provider Billing/Spend Limit Exhausted: " + sanitizedText
            );
        }

        // 3. Tokens Per Minute (TPM) rate limit
        if (lower.contains("tokens per minute") || lower.contains("tpm") || lower.contains("tokens_per_minute")) {
            return new AiErrorInfo(
                    AiErrorType.TPM_RATE_LIMITED,
                    "The AI assistant request limit was briefly reached. Please try again in a moment.",
                    true,
                    "AI Provider TPM Rate Limited: " + sanitizedText
            );
        }

        // 4. Requests Per Minute (RPM) rate limit or generic 429
        if (lower.contains("requests per minute") || lower.contains("rpm") || lower.contains("requests_per_minute")
                || (lower.contains("rate limit") && !lower.contains("daily"))
                || lower.contains("rate_limit_exceeded")
                || lower.contains("429")
                || lower.contains("too many requests")) {
            return new AiErrorInfo(
                    AiErrorType.RPM_RATE_LIMITED,
                    "The AI assistant is temporarily receiving high traffic. Please try again in a few moments.",
                    true,
                    "AI Provider RPM Rate Limited: " + sanitizedText
            );
        }

        // 5. Authentication / Invalid API key
        if (lower.contains("api_key_invalid") || lower.contains("api key not valid")
                || lower.contains("unauthenticated") || lower.contains("401") || lower.contains("invalid api key")
                || lower.contains("invalid_api_key") || lower.contains("authentication_error") || lower.contains("incorrect api key")) {
            return new AiErrorInfo(
                    AiErrorType.INVALID_API_KEY,
                    "AI service authentication configuration error. Please contact the platform administrator.",
                    false,
                    "AI Provider Authentication Failure (API key invalid/missing): " + sanitizedText
            );
        }

        // 6. Invalid / Unsupported model
        if (lower.contains("model_not_found") || (lower.contains("not found") && lower.contains("model"))
                || (lower.contains("not supported") && lower.contains("model")) || lower.contains("unsupported model")
                || lower.contains("model_permission_error") || lower.contains("invalid_model")) {
            return new AiErrorInfo(
                    AiErrorType.INVALID_MODEL,
                    "Configured AI model is currently unavailable or unsupported. Please check model configuration.",
                    false,
                    "AI Provider Model Configuration Error: " + sanitizedText
            );
        }

        // 7. Network / Socket Timeout
        if (lower.contains("sockettimeoutexception") || lower.contains("connecttimeoutexception")
                || lower.contains("timed out") || lower.contains("deadline exceeded")
                || lower.contains("timeout")) {
            return new AiErrorInfo(
                    AiErrorType.NETWORK_TIMEOUT,
                    "AI service response timed out. Please try again shortly.",
                    true,
                    "AI Provider Network Timeout: " + sanitizedText
            );
        }

        // 8. Service Unavailable (503 / 500)
        if (lower.contains("503") || lower.contains("unavailable") || lower.contains("service unavailable")
                || lower.contains("overloaded_error") || lower.contains("server_error")
                || lower.contains("500") || lower.contains("internal server error")) {
            return new AiErrorInfo(
                    AiErrorType.SERVICE_UNAVAILABLE,
                    "The AI assistant is temporarily unavailable. Please try again shortly.",
                    true,
                    "AI Provider Service Unavailable: " + sanitizedText
            );
        }

        // Fallback / Unknown
        return new AiErrorInfo(
                AiErrorType.UNKNOWN_ERROR,
                "The AI assistant is temporarily unavailable. Please try again shortly.",
                false,
                "AI Provider General Failure: " + sanitizedText
        );
    }

    /**
     * Sanitizes diagnostic messages by redacting API keys, secret query parameters, and auth tokens.
     */
    public static String sanitize(String message) {
        if (message == null) {
            return "";
        }
        String redacted = API_KEY_PATTERN.matcher(message).replaceAll("***REDACTED_API_KEY***");
        redacted = KEY_PARAM_PATTERN.matcher(redacted).replaceAll("$1=***REDACTED***");
        redacted = BEARER_PATTERN.matcher(redacted).replaceAll("Bearer ***REDACTED***");
        return redacted;
    }
}
