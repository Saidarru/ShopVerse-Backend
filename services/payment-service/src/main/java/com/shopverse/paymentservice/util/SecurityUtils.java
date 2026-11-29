package com.shopverse.paymentservice.util;

import org.springframework.security.oauth2.jwt.Jwt;

import java.util.List;

public final class SecurityUtils {

    private SecurityUtils() {
    }

    public static Long extractUserId(Jwt jwt) {
        if (jwt == null) {
            return null;
        }
        Object userIdClaim = jwt.getClaim("userId");
        if (userIdClaim instanceof Number n) {
            return n.longValue();
        } else if (userIdClaim instanceof String s && !s.isBlank()) {
            try {
                return Long.valueOf(s);
            } catch (NumberFormatException ignored) {
            }
        }
        if (jwt.getSubject() != null) {
            try {
                return Long.valueOf(jwt.getSubject());
            } catch (NumberFormatException ignored) {
            }
        }
        return null;
    }

    public static boolean isAdmin(Jwt jwt) {
        if (jwt == null) {
            return false;
        }
        String role = jwt.getClaimAsString("role");
        if ("ADMIN".equalsIgnoreCase(role) || "ROLE_ADMIN".equalsIgnoreCase(role)) {
            return true;
        }
        List<String> roles = jwt.getClaimAsStringList("roles");
        return roles != null && (roles.contains("ADMIN") || roles.contains("ROLE_ADMIN"));
    }
}

