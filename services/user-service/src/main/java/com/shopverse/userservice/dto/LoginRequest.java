package com.shopverse.userservice.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

@Schema(description = "User login credentials payload")
public record LoginRequest(
        @NotBlank(message = "Email is required")
        @Email(message = "Invalid email format")
        @Schema(description = "Registered email address", example = "jane.doe@example.com")
        String email,

        @NotBlank(message = "Password is required")
        @Schema(description = "Raw user password", example = "Password@123")
        String password
) {}

