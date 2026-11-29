package com.shopverse.aiservice.util;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.Optional;

/**
 * Utility for extracting verified user identity strictly from the authenticated JWT token.
 * Prevents user identity spoofing from query parameters or request body.
 */
public final class SecurityUtils {

    private SecurityUtils() {
    }

    public static Optional<String> getAuthenticatedUserId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof Jwt jwt) {
            String subject = jwt.getSubject();
            if (subject != null && !subject.isBlank()) {
                return Optional.of(subject.trim());
            }
        }
        return Optional.empty();
    }

    public static String requireAuthenticatedUserId() {
        return getAuthenticatedUserId()
                .orElseThrow(() -> new IllegalStateException("Authentication token is missing or has an empty subject."));
    }
}
