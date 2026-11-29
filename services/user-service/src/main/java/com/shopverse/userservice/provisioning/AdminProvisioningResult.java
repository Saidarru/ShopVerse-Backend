package com.shopverse.userservice.provisioning;

/**
 * Result outcome of an administrator provisioning attempt.
 */
public class AdminProvisioningResult {

    public enum Status {
        SUCCESS,
        ABORTED,
        FAILED
    }

    private final Status status;
    private final Long userId;
    private final String email;
    private final String message;

    private AdminProvisioningResult(Status status, Long userId, String email, String message) {
        this.status = status;
        this.userId = userId;
        this.email = email;
        this.message = message;
    }

    public static AdminProvisioningResult success(Long userId, String email, String message) {
        return new AdminProvisioningResult(Status.SUCCESS, userId, email, message);
    }

    public static AdminProvisioningResult aborted(String message) {
        return new AdminProvisioningResult(Status.ABORTED, null, null, message);
    }

    public static AdminProvisioningResult failed(String message) {
        return new AdminProvisioningResult(Status.FAILED, null, null, message);
    }

    public boolean isSuccess() {
        return status == Status.SUCCESS;
    }

    public boolean isAborted() {
        return status == Status.ABORTED;
    }

    public boolean isFailed() {
        return status == Status.FAILED;
    }

    public Status getStatus() {
        return status;
    }

    public Long getUserId() {
        return userId;
    }

    public String getEmail() {
        return email;
    }

    public String getMessage() {
        return message;
    }

    @Override
    public String toString() {
        return "AdminProvisioningResult{" +
                "status=" + status +
                ", userId=" + userId +
                ", email='" + email + '\'' +
                ", message='" + message + '\'' +
                '}';
    }
}

