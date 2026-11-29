package com.shopverse.userservice.util;

import com.shopverse.userservice.exception.InvalidTokenException;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Security helper for deriving authoritative user identity from verified JWT tokens.
 */
public final class SecurityUtils {

    private SecurityUtils() {
    }

    public static Long extractUserId(Jwt jwt) {
        if (jwt == null || jwt.getSubject() == null || jwt.getSubject().isBlank()) {
            throw new InvalidTokenException("Valid authenticated Bearer token is required");
        }
        try {
            return Long.valueOf(jwt.getSubject().trim());
        } catch (NumberFormatException ex) {
            throw new InvalidTokenException("Invalid user identifier in authentication token");
        }
    }
}
