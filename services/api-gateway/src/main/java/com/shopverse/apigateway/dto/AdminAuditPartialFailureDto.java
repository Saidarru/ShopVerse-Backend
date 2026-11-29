package com.shopverse.apigateway.dto;

public record AdminAuditPartialFailureDto(
        String domain,
        String service,
        String error
) {
}
