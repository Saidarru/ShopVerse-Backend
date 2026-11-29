package com.shopverse.notificationservice.service;

/**
 * Result representation of an email dispatch operation.
 */
public record EmailDeliveryResult(
        Status status,
        String recipient,
        String message
) {
    public enum Status {
        DELIVERED,
        SKIPPED,
        FAILED
    }

    public static EmailDeliveryResult delivered(String recipient) {
        return new EmailDeliveryResult(Status.DELIVERED, recipient, "Email successfully transmitted to SMTP gateway.");
    }

    public static EmailDeliveryResult skipped(String recipient, String reason) {
        return new EmailDeliveryResult(Status.SKIPPED, recipient, reason);
    }

    public static EmailDeliveryResult failed(String recipient, String error) {
        return new EmailDeliveryResult(Status.FAILED, recipient, error);
    }
}

