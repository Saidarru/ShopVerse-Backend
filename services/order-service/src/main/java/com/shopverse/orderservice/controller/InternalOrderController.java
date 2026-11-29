package com.shopverse.orderservice.controller;

import com.shopverse.orderservice.dto.InternalOrderDetailsDto;
import com.shopverse.orderservice.dto.InternalOrderSummaryDto;
import com.shopverse.orderservice.exception.OrderAccessDeniedException;
import com.shopverse.orderservice.service.OrderService;
import com.shopverse.orderservice.util.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

@RestController
@RequestMapping("/api/v1/internal/orders")
@Tag(name = "Internal Order Operations", description = "Service-to-service order endpoints secured via shared internal key and customer JWT")
public class InternalOrderController {

    private static final Logger log = LoggerFactory.getLogger(InternalOrderController.class);

    private final OrderService orderService;
    private final String internalServiceKey;
    private final ObjectProvider<JwtDecoder> jwtDecoderProvider;

    public InternalOrderController(
            OrderService orderService,
            @Value("${app.service.internal-key:}") String internalServiceKey,
            ObjectProvider<JwtDecoder> jwtDecoderProvider) {
        this.orderService = orderService;
        this.internalServiceKey = internalServiceKey;
        this.jwtDecoderProvider = jwtDecoderProvider;
    }

    @GetMapping("/recent")
    @Operation(summary = "Get recent orders for authenticated customer",
            description = "Returns the customer's recent orders (default 5, max 10) newest first, secured via internal key and forwarded customer JWT")
    public ResponseEntity<List<InternalOrderSummaryDto>> getRecentOrders(
            @RequestParam(defaultValue = "5") int limit,
            @RequestHeader(value = "X-Internal-Service-Key", required = false) String providedKey,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {

        validateInternalKey(providedKey);
        Jwt jwt = decodeCustomerJwt(authHeader, "recent orders lookup");
        Long tokenUserId = extractVerifiedUserId(jwt);

        int sanitizedLimit = Math.min(Math.max(1, limit), 10);
        List<InternalOrderSummaryDto> summaries = orderService.getRecentOrdersForCustomer(tokenUserId, sanitizedLimit);

        return ResponseEntity.ok(summaries);
    }

    @GetMapping("/{orderNumber}")
    @Operation(summary = "Get internal order details for customer AI and downstream services",
            description = "Provides authoritative order total, owner user ID, currency, line items, and status with dual security: internal service key + customer JWT ownership verification")
    public ResponseEntity<InternalOrderDetailsDto> getInternalOrderDetails(
            @PathVariable String orderNumber,
            @RequestHeader(value = "X-Internal-Service-Key", required = false) String providedKey,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {

        validateInternalKey(providedKey);

        InternalOrderDetailsDto dto = orderService.getInternalOrderDetails(orderNumber);

        validateCustomerOwnership(authHeader, dto, orderNumber);

        return ResponseEntity.ok(dto);
    }

    private void validateCustomerOwnership(String authHeader, InternalOrderDetailsDto dto, String orderNumber) {
        Jwt jwt = decodeCustomerJwt(authHeader, "order [" + orderNumber + "]");
        Long tokenUserId = extractVerifiedUserId(jwt);

        if (!SecurityUtils.isAdmin(jwt) && (dto.userId() == null || !dto.userId().equals(tokenUserId))) {
            log.warn("Customer [{}] attempted to lookup order [{}] owned by [{}]", tokenUserId, orderNumber, dto.userId());
            throw new OrderAccessDeniedException("Customer does not own this order");
        }
    }

    private Jwt decodeCustomerJwt(String authHeader, String operationContext) {
        if (authHeader == null || authHeader.isBlank()) {
            log.warn("Unauthorized internal order request for {}: missing customer authentication token", operationContext);
            throw new OrderAccessDeniedException("Missing customer authentication token");
        }

        String token = authHeader.startsWith("Bearer ") ? authHeader.substring(7).trim() : authHeader.trim();
        JwtDecoder jwtDecoder = jwtDecoderProvider.getIfAvailable();
        if (jwtDecoder == null) {
            log.error("JWT authentication decoder is not configured on Order Service instance");
            throw new OrderAccessDeniedException("JWT authentication decoder is not configured");
        }

        try {
            return jwtDecoder.decode(token);
        } catch (Exception ex) {
            log.warn("Invalid or expired customer JWT token for {}: {}", operationContext, ex.getMessage());
            throw new OrderAccessDeniedException("Invalid or expired customer authentication token");
        }
    }

    private Long extractVerifiedUserId(Jwt jwt) {
        try {
            return SecurityUtils.extractUserId(jwt);
        } catch (Exception ex) {
            log.warn("Malformed customer ID in token: {}", ex.getMessage());
            throw new OrderAccessDeniedException("Invalid customer identity in token: " + ex.getMessage());
        }
    }

    private void validateInternalKey(String providedKey) {
        if (internalServiceKey == null || internalServiceKey.isBlank()) {
            log.warn("Unauthorized internal service request: internal service key is not configured on this instance");
            throw new OrderAccessDeniedException("Internal service authentication is not configured");
        }
        if (providedKey == null || providedKey.isBlank()) {
            log.warn("Unauthorized internal service request: missing X-Internal-Service-Key header");
            throw new OrderAccessDeniedException("Missing required internal service key");
        }

        byte[] expectedBytes = internalServiceKey.getBytes(StandardCharsets.UTF_8);
        byte[] actualBytes = providedKey.getBytes(StandardCharsets.UTF_8);

        if (!MessageDigest.isEqual(expectedBytes, actualBytes)) {
            log.warn("Unauthorized internal service request: invalid X-Internal-Service-Key provided");
            throw new OrderAccessDeniedException("Invalid internal service key");
        }
    }
}
