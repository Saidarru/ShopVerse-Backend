package com.shopverse.userservice.dto;

import jakarta.validation.constraints.Size;

public record AdminRevokeSessionsRequest(
        @Size(max = 500, message = "Reason cannot exceed 500 characters")
        String reason
) {
}
