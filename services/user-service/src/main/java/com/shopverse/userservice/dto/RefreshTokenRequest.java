package com.shopverse.userservice.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Refresh token request payload (optional if refresh token is provided via HttpOnly cookie)")
public record RefreshTokenRequest(
        @Schema(description = "Cryptographically secure refresh token string", example = "4f8a9b2c3d...")
        String refreshToken
) {}

