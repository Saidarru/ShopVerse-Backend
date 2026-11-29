package com.shopverse.apigateway.filter;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSVerifier;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Gateway-level JWT validation filter.
 * Evaluates public allowlists, verifies RS256 signature using the RSA public key,
 * validates token expiration, issuer, and audience, strips untrusted client-supplied identity headers,
 * and extracts verified claims to forward downstream as X-User-Id, X-User-Email, and X-User-Roles.
 * Preserves the original Authorization Bearer header for downstream defense-in-depth.
 * Implements both WebFilter and GlobalFilter to ensure strict enforcement across all execution paths.
 */
@Component
public class JwtValidationGlobalFilter implements WebFilter, GlobalFilter, Ordered {

    private static final Logger log = LoggerFactory.getLogger(JwtValidationGlobalFilter.class);
    private static final String BEARER_PREFIX = "Bearer ";
    public static final String JWT_VALIDATED_ATTR = "ShopVerseJwtValidated";
    public static final String VERIFIED_ADMIN_ATTR = "ShopVerseVerifiedAdmin";
    public static final String VERIFIED_ROLES_ATTR = "ShopVerseVerifiedRoles";
    public static final String VERIFIED_USER_ID_ATTR = "ShopVerseVerifiedUserId";

    public static final String HEADER_USER_ID = "X-User-Id";
    public static final String HEADER_USER_EMAIL = "X-User-Email";
    public static final String HEADER_USER_ROLES = "X-User-Roles";
    public static final String HEADER_USER_ROLE = "X-User-Role";

    private final JWSVerifier verifier;
    private final String expectedIssuer;
    private final String expectedAudience;
    private final ObjectMapper objectMapper;
    private final AntPathMatcher pathMatcher = new AntPathMatcher();

    public JwtValidationGlobalFilter(
            RSAPublicKey publicKey,
            @Value("${shopverse.jwt.issuer:shopverse-user-service}") String expectedIssuer,
            @Value("${shopverse.jwt.audience:shopverse-services}") String expectedAudience,
            ObjectMapper objectMapper) {
        this.verifier = new RSASSAVerifier(publicKey);
        this.expectedIssuer = expectedIssuer;
        this.expectedAudience = expectedAudience;
        this.objectMapper = objectMapper;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        return processFilter(exchange, chain::filter);
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        return processFilter(exchange, chain::filter);
    }

    private Mono<Void> processFilter(ServerWebExchange exchange, Function<ServerWebExchange, Mono<Void>> next) {
        if (exchange.getAttribute(JWT_VALIDATED_ATTR) != null) {
            return next.apply(exchange);
        }

        ServerHttpRequest request = exchange.getRequest();
        String path = request.getURI().getRawPath();
        HttpMethod method = request.getMethod();

        // 1. Sanitize untrusted client headers: always strip any client-supplied X-User-* headers
        ServerHttpRequest.Builder sanitizedRequestBuilder = request.mutate()
                .headers(httpHeaders -> {
                    httpHeaders.remove(HEADER_USER_ID);
                    httpHeaders.remove(HEADER_USER_EMAIL);
                    httpHeaders.remove(HEADER_USER_ROLES);
                    httpHeaders.remove(HEADER_USER_ROLE);
                });

        // 2. Allow public routes without mandatory JWT verification (headers already sanitized)
        if (isPublicRoute(path, method)) {
            exchange.getAttributes().put(JWT_VALIDATED_ATTR, true);
            ServerWebExchange sanitizedExchange = exchange.mutate()
                    .request(sanitizedRequestBuilder.build())
                    .build();
            return next.apply(sanitizedExchange);
        }

        // 3. Extract Authorization header
        String authHeader = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (authHeader == null || !authHeader.startsWith(BEARER_PREFIX)) {
            log.warn("Unauthorized access attempt to protected endpoint {} {}: Missing or invalid Bearer header",
                    method, path);
            return unauthorizedResponse(exchange, "Authentication required: missing or malformed Bearer token");
        }

        String token = authHeader.substring(BEARER_PREFIX.length()).trim();
        if (token.isEmpty()) {
            return unauthorizedResponse(exchange, "Authentication required: empty Bearer token");
        }

        // 4. Parse & Verify JWT Signature, Expiry, Issuer, and Audience using RS256
        String userId;
        String email;
        String rolesString;
        Set<String> normalizedRoles = new LinkedHashSet<>();
        boolean hasAdminRole;
        try {
            SignedJWT signedJWT = SignedJWT.parse(token);

            // Algorithm check: Must be RS256
            if (!JWSAlgorithm.RS256.equals(signedJWT.getHeader().getAlgorithm())) {
                log.warn("Invalid JWT algorithm '{}' for protected endpoint {} {}",
                        signedJWT.getHeader().getAlgorithm(), method, path);
                return unauthorizedResponse(exchange, "Invalid token algorithm: RS256 required");
            }

            // Signature check: Verify with RSA Public Key
            if (!signedJWT.verify(this.verifier)) {
                log.warn("Invalid JWT signature for protected endpoint {} {}", method, path);
                return unauthorizedResponse(exchange, "Invalid token signature");
            }

            JWTClaimsSet claims = signedJWT.getJWTClaimsSet();

            // Expiration check
            Date expirationTime = claims.getExpirationTime();
            if (expirationTime == null || expirationTime.before(Date.from(Instant.now()))) {
                log.warn("Expired JWT token presented for protected endpoint {} {}", method, path);
                return unauthorizedResponse(exchange, "Token has expired");
            }

            // Issuer check
            String issuer = claims.getIssuer();
            if (issuer == null || !expectedIssuer.equals(issuer)) {
                log.warn("Invalid JWT issuer '{}' for protected endpoint {} {}", issuer, method, path);
                return unauthorizedResponse(exchange, "Invalid token issuer");
            }

            // Audience check
            List<String> audience = claims.getAudience();
            if (audience == null || !audience.contains(expectedAudience)) {
                log.warn("Invalid JWT audience '{}' for protected endpoint {} {}", audience, method, path);
                return unauthorizedResponse(exchange, "Invalid token audience");
            }

            // Extract claims
            userId = claims.getSubject();
            email = claims.getStringClaim("email");
            List<String> rolesList = claims.getStringListClaim("roles");
            if (rolesList != null) {
                for (String role : rolesList) {
                    if (role != null && !role.isBlank()) {
                        String trimmed = role.trim();
                        normalizedRoles.add(trimmed.startsWith("ROLE_") ? trimmed : "ROLE_" + trimmed);
                    }
                }
            }
            String singleRole = claims.getStringClaim("role");
            if (singleRole != null && !singleRole.isBlank()) {
                String trimmed = singleRole.trim();
                normalizedRoles.add(trimmed.startsWith("ROLE_") ? trimmed : "ROLE_" + trimmed);
            }
            if (normalizedRoles.isEmpty()) {
                normalizedRoles.add("ROLE_USER");
            }
            rolesString = String.join(",", normalizedRoles);
            // Strictly allow ADMIN/ROLE_ADMIN only — never grant ADMIN privileges to SERVICE role
            hasAdminRole = normalizedRoles.stream().anyMatch(r -> "ROLE_ADMIN".equalsIgnoreCase(r));

        } catch (Exception ex) {
            log.warn("JWT token parsing/validation failure for protected endpoint {} {}: {}",
                    method, path, ex.getMessage());
            return unauthorizedResponse(exchange, "Malformed or invalid JWT token");
        }

        // Enforce strict block for external callers hitting internal endpoints or internal payment callbacks
        if (!HttpMethod.OPTIONS.equals(method) && isBlockedExternalPath(path)) {
            log.warn("Forbidden external access attempt to internal endpoint {} {} by principal userId={}",
                    method, path, userId);
            return forbiddenResponse(exchange, "External access to internal endpoints is forbidden");
        }

        // Enforce ADMIN role at edge for all /api/v1/admin/** paths
        if (!HttpMethod.OPTIONS.equals(method) && isAdminRoute(path) && !hasAdminRole) {
            log.warn("Forbidden admin route access attempt {} {} by non-admin principal userId={} roles={}",
                    method, path, userId, rolesString);
            return forbiddenResponse(exchange, "Administrator role required for this endpoint");
        }

        // 5. Valid token: Extract claims and inject verified X-User-* headers downstream
        if (userId != null) {
            sanitizedRequestBuilder.header(HEADER_USER_ID, userId);
        }
        if (email != null) {
            sanitizedRequestBuilder.header(HEADER_USER_EMAIL, email);
        }
        if (rolesString != null) {
            sanitizedRequestBuilder.header(HEADER_USER_ROLES, rolesString);
        }

        exchange.getAttributes().put(JWT_VALIDATED_ATTR, true);
        exchange.getAttributes().put(VERIFIED_ADMIN_ATTR, hasAdminRole);
        exchange.getAttributes().put(VERIFIED_ROLES_ATTR, Set.copyOf(normalizedRoles));
        if (userId != null) {
            exchange.getAttributes().put(VERIFIED_USER_ID_ATTR, userId);
        }
        ServerWebExchange mutatedExchange = exchange.mutate()
                .request(sanitizedRequestBuilder.build())
                .build();

        return next.apply(mutatedExchange);
    }

    /**
     * Determines whether an incoming request matches the public allowlist.
     */
    public boolean isPublicRoute(String path, HttpMethod method) {
        if (method == null) {
            return false;
        }

        // Always allow CORS preflight requests
        if (HttpMethod.OPTIONS.equals(method)) {
            return true;
        }

        // Actuator health, info, and prometheus endpoints
        if (pathMatcher.match("/actuator/health", path) || pathMatcher.match("/actuator/health/**", path) || pathMatcher.match("/actuator/info", path) || pathMatcher.match("/actuator/prometheus", path)) {
            return true;
        }

        // OpenAPI & Swagger documentation
        if (pathMatcher.match("/v3/api-docs/**", path) ||
            pathMatcher.match("/swagger-ui/**", path) ||
            pathMatcher.match("/swagger-ui.html", path)) {
            return true;
        }

        // User Service: Authentication endpoints (login, refresh, logout)
        if (HttpMethod.POST.equals(method) && pathMatcher.match("/api/v1/auth/**", path)) {
            return true;
        }

        // User Service: Public registration endpoints
        if (HttpMethod.POST.equals(method) &&
                (pathMatcher.match("/api/v1/users", path) || pathMatcher.match("/api/v1/users/register", path))) {
            return true;
        }

        // Payment Service: Public Razorpay webhook endpoint
        if (HttpMethod.POST.equals(method) &&
                (pathMatcher.match("/api/v1/payments/webhook", path) || pathMatcher.match("/api/v1/payments/webhook/**", path))) {
            return true;
        }

        // Product Service: Public catalogue browsing & search
        if (HttpMethod.GET.equals(method) && pathMatcher.match("/api/v1/products/**", path)) {
            return true;
        }

        // Product Service: Public batch catalogue lookup
        if (HttpMethod.POST.equals(method) && pathMatcher.match("/api/v1/products/batch", path)) {
            return true;
        }

        return false;
    }

    public boolean isBlockedExternalPath(String path) {
        return pathMatcher.match("/api/v1/internal", path)
                || pathMatcher.match("/api/v1/internal/**", path)
                || pathMatcher.match("/api/v1/orders/*/payment-callback", path);
    }

    public boolean isAdminRoute(String path) {
        return pathMatcher.match("/api/v1/admin", path)
                || pathMatcher.match("/api/v1/admin/**", path)
                || pathMatcher.match("/api/v1/ai/admin", path)
                || pathMatcher.match("/api/v1/ai/admin/**", path)
                || pathMatcher.match("/api/v1/ai/mcp/admin", path)
                || pathMatcher.match("/api/v1/ai/mcp/admin/**", path);
    }

    private Mono<Void> unauthorizedResponse(ServerWebExchange exchange, String detail) {
        return writeProblemResponse(exchange, HttpStatus.UNAUTHORIZED, "Unauthorized", detail);
    }

    private Mono<Void> forbiddenResponse(ServerWebExchange exchange, String detail) {
        return writeProblemResponse(exchange, HttpStatus.FORBIDDEN, "Forbidden", detail);
    }

    private Mono<Void> writeProblemResponse(ServerWebExchange exchange, HttpStatus status, String title, String detail) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);

        String correlationId = exchange.getAttributeOrDefault(
                CorrelationIdGlobalFilter.CORRELATION_ID_ATTR,
                "unknown"
        );

        Map<String, Object> errorBody = new LinkedHashMap<>();
        errorBody.put("type", "about:blank");
        errorBody.put("title", title);
        errorBody.put("status", status.value());
        errorBody.put("detail", detail);
        errorBody.put("instance", exchange.getRequest().getURI().getRawPath());
        errorBody.put("timestamp", Instant.now().toString());
        errorBody.put("correlationId", correlationId);

        byte[] bytes;
        try {
            bytes = objectMapper.writeValueAsBytes(errorBody);
        } catch (JsonProcessingException e) {
            bytes = ("{\"status\":" + status.value() + ",\"title\":\"" + title + "\"}").getBytes(StandardCharsets.UTF_8);
        }

        DataBuffer buffer = response.bufferFactory().wrap(bytes);
        return response.writeWith(Mono.just(buffer));
    }

    @Override
    public int getOrder() {
        // Runs after CorrelationId and Logging filters, but before route dispatch
        return Ordered.HIGHEST_PRECEDENCE + 20;
    }
}
