package com.shopverse.orderservice.controller;

import com.shopverse.orderservice.dto.CancelOrderRequest;
import com.shopverse.orderservice.dto.CreateOrderRequest;
import com.shopverse.orderservice.dto.OrderResponse;
import com.shopverse.orderservice.dto.PagedResponse;
import com.shopverse.orderservice.service.OrderService;
import com.shopverse.orderservice.util.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/orders")
@Tag(name = "Orders", description = "Order checkout, status retrieval, and lifecycle management APIs")
@SecurityRequirement(name = "bearerAuth")
public class OrderController {

    private final OrderService orderService;
    private final String internalServiceKey;

    public OrderController(
            OrderService orderService,
            @org.springframework.beans.factory.annotation.Value("${app.service.internal-key:}") String internalServiceKey) {
        this.orderService = orderService;
        this.internalServiceKey = internalServiceKey;
    }

    @PostMapping
    @Operation(summary = "Checkout and create a new order", description = "Executes the distributed saga: reserves stock in Product Service, persists Order and Outbox event locally, and confirms reservations.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Order placed and confirmed successfully"),
            @ApiResponse(responseCode = "400", description = "Validation error or missing idempotency header", content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "401", description = "Unauthorized - Valid JWT required"),
            @ApiResponse(responseCode = "409", description = "Inventory reservation failure or idempotency conflict", content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<OrderResponse> createOrder(
            @Parameter(description = "Unique client-generated idempotency key (e.g. UUID)", required = true)
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CreateOrderRequest request,
            @AuthenticationPrincipal Jwt jwt) {

        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Idempotency-Key header is required");
        }

        Long userId = SecurityUtils.extractUserId(jwt);
        String customerEmail = SecurityUtils.extractEmail(jwt);

        OrderResponse response = orderService.createOrder(userId, customerEmail, idempotencyKey.trim(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get order by ID", description = "Retrieves an order by its primary database ID. Accessible only by the order owner or ADMIN.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Order details"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden - Not order owner or admin"),
            @ApiResponse(responseCode = "404", description = "Order not found")
    })
    public ResponseEntity<OrderResponse> getOrderById(
            @PathVariable Long id,
            @AuthenticationPrincipal Jwt jwt) {

        Long currentUserId = SecurityUtils.extractUserId(jwt);
        boolean isAdmin = SecurityUtils.isAdmin(jwt);

        OrderResponse response = orderService.getOrderById(id, currentUserId, isAdmin);
        return ResponseEntity.ok(response);
    }

    @GetMapping
    @Operation(summary = "List orders", description = "Lists orders with pagination. Regular users only see their own orders; ADMIN sees all system orders.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Paginated order list"),
            @ApiResponse(responseCode = "401", description = "Unauthorized")
    })
    public ResponseEntity<PagedResponse<OrderResponse>> getOrders(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal Jwt jwt) {

        Long currentUserId = SecurityUtils.extractUserId(jwt);
        boolean isAdmin = SecurityUtils.isAdmin(jwt);

        int sanitizedPage = Math.max(0, page);
        int sanitizedSize = Math.min(Math.max(1, size), 100);

        PageRequest pageRequest = PageRequest.of(sanitizedPage, sanitizedSize, Sort.by(Sort.Direction.DESC, "createdAt"));
        PagedResponse<OrderResponse> response = orderService.getOrders(currentUserId, isAdmin, pageRequest);

        return ResponseEntity.ok(response);
    }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Cancel an order", description = "Cancels an order if in PENDING_PAYMENT or CONFIRMED status and releases reserved stock in Product Service.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Order cancelled successfully"),
            @ApiResponse(responseCode = "400", description = "Order cannot be cancelled in current status"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden"),
            @ApiResponse(responseCode = "404", description = "Order not found")
    })
    public ResponseEntity<OrderResponse> cancelOrder(
            @PathVariable Long id,
            @RequestBody(required = false) CancelOrderRequest cancelRequest,
            @AuthenticationPrincipal Jwt jwt) {

        Long currentUserId = SecurityUtils.extractUserId(jwt);
        boolean isAdmin = SecurityUtils.isAdmin(jwt);
        String reason = cancelRequest != null ? cancelRequest.reason() : null;

        OrderResponse response = orderService.cancelOrder(id, currentUserId, isAdmin, reason);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{orderNumber}/payment-callback")
    @Operation(summary = "Internal payment status callback from Payment Service Outbox", description = "Asynchronously notifies Order Service of payment completion, expiry, or decline.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Callback processed or idempotently ignored"),
            @ApiResponse(responseCode = "404", description = "Order not found")
    })
    public ResponseEntity<Void> handlePaymentCallback(
            @PathVariable String orderNumber,
            @RequestHeader(value = "X-Internal-Service-Key", required = false) String providedKey,
            @RequestBody com.shopverse.orderservice.dto.PaymentCallbackRequest request) {
        validateInternalKey(providedKey);
        orderService.handlePaymentCallback(orderNumber, request);
        return ResponseEntity.ok().build();
    }

    private void validateInternalKey(String providedKey) {
        if (internalServiceKey == null || internalServiceKey.isBlank()) {
            throw new com.shopverse.orderservice.exception.OrderAccessDeniedException("Internal service authentication is not configured");
        }
        if (providedKey == null || providedKey.isBlank()) {
            throw new com.shopverse.orderservice.exception.OrderAccessDeniedException("Missing required internal service key");
        }
        byte[] expectedBytes = internalServiceKey.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] actualBytes = providedKey.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        if (!java.security.MessageDigest.isEqual(expectedBytes, actualBytes)) {
            throw new com.shopverse.orderservice.exception.OrderAccessDeniedException("Invalid internal service key");
        }
    }

    @GetMapping("/admin/refunds/failed")
    @org.springframework.security.access.prepost.PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Get failed refund outbox entries", description = "Retrieves exhausted refund outbox tasks requiring operational intervention (Admin only)")
    public ResponseEntity<java.util.List<com.shopverse.orderservice.entity.OrderRefundOutbox>> getFailedRefundsForAdmin() {
        return ResponseEntity.ok(orderService.getFailedRefundsForAdmin());
    }
}

