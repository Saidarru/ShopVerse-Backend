package com.shopverse.userservice.dto;

import com.shopverse.userservice.entity.Role;
import com.shopverse.userservice.entity.User;
import com.shopverse.userservice.entity.UserStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

@Schema(description = "User profile representation")
public record UserResponse(
        @Schema(description = "Unique user ID", example = "1")
        Long id,

        @Schema(description = "User's full name", example = "Jane Doe")
        String name,

        @Schema(description = "Email address", example = "jane.doe@example.com")
        String email,

        @Schema(description = "User contact phone number", example = "+1-555-0199")
        String phone,

        @Schema(description = "Assigned user role", example = "USER")
        Role role,

        @Schema(description = "Account lifecycle status", example = "ACTIVE")
        UserStatus status,

        @Schema(description = "Actor who made the latest change", example = "system")
        String modifiedBy,

        @Schema(description = "Account creation local timestamp", example = "2026-10-19T10:00:00")
        LocalDateTime createdAt,

        @Schema(description = "Account last update local timestamp", example = "2026-10-19T10:00:00")
        LocalDateTime updatedAt
) {

    public static UserResponse fromEntity(User user) {
        return new UserResponse(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getPhone(),
                user.getRole(),
                user.getStatus(),
                user.getModifiedBy(),
                user.getCreatedAt(),
                user.getUpdatedAt()
        );
    }
}
