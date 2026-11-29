package com.shopverse.userservice.dto;

import com.shopverse.userservice.entity.UserStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(description = "Administrative user account lifecycle status update payload")
public record AdminUpdateUserStatusRequest(
        @NotNull(message = "Target status is required")
        UserStatus status,

        @Size(max = 500, message = "Reason cannot exceed 500 characters")
        String reason
) {
}
