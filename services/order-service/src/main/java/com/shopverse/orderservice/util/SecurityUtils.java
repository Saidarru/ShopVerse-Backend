package com.shopverse.orderservice.util;

import org.springframework.security.oauth2.jwt.Jwt;

import java.util.List;

public final class SecurityUtils {

    private SecurityUtils() {
    }

    public static Long extractUserId(Jwt jwt) {
        if (jwt == null || jwt.getSubject() == null) {
            throw new IllegalArgumentException("JWT subject must not be null");
        }
        try {
            return Long.valueOf(jwt.getSubject());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid JWT subject format, expected Long user ID: " + jwt.getSubject());
        }
    }

    public static String extractEmail(Jwt jwt) {
        if (jwt == null) {
            return "unknown@shopverse.com";
        }
        String email = jwt.getClaimAsString("email");
        return (email != null && !email.isBlank()) ? email : "user-" + jwt.getSubject() + "@shopverse.com";
    }

    public static boolean isAdmin(Jwt jwt) {
        if (jwt == null) {
            return false;
        }
        String role = jwt.getClaimAsString("role");
        if ("ADMIN".equalsIgnoreCase(role)) {
            return true;
        }
        List<String> roles = jwt.getClaimAsStringList("roles");
        return roles != null && (roles.contains("ADMIN") || roles.contains("ROLE_ADMIN"));
    }
}

