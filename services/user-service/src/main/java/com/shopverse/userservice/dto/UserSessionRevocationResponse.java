package com.shopverse.userservice.dto;

public record UserSessionRevocationResponse(
        Long userId,
        int revokedTokenCount,
        String message
) {
}
