package com.shopverse.aiservice.exception;

/**
 * Thrown when an AI turn exceeds configured daily user quotas or global budgets.
 * Mapped to HTTP 429 Too Many Requests in GlobalExceptionHandler.
 */
public class AiQuotaExceededException extends RuntimeException {

    private final String reason;
    private final String quotaType;

    public AiQuotaExceededException(String reason, String quotaType) {
        super(reason);
        this.reason = reason;
        this.quotaType = quotaType;
    }

    public String getReason() {
        return reason;
    }

    public String getQuotaType() {
        return quotaType;
    }
}
