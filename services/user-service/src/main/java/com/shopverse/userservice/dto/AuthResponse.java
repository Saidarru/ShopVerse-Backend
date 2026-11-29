package com.shopverse.userservice.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Authentication response containing JWT access token and user metadata")
public record AuthResponse(
        @Schema(description = "Signed JWT access token", example = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...")
        String accessToken,

        @Schema(description = "Token type", example = "Bearer")
        String tokenType,

        @Schema(description = "Access token lifetime in seconds", example = "900")
        long expiresIn,

        @Schema(hidden = true)
        @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
        String refreshToken,

        @Schema(description = "Authenticated user profile details")
        UserResponse user
) {}


