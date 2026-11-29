package com.shopverse.paymentservice.controller;

import com.shopverse.paymentservice.dto.PaymentResponse;
import com.shopverse.paymentservice.dto.ProcessPaymentRequest;
import com.shopverse.paymentservice.dto.RefundRequest;
import com.shopverse.paymentservice.dto.VerifyPaymentRequest;
import com.shopverse.paymentservice.service.PaymentService;
import com.shopverse.paymentservice.util.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/payments")
@Tag(name = "Payment Management", description = "Endpoints for processing payments, looking up transaction records, and initiating refunds")
@SecurityRequirement(name = "BearerAuth")
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping
    @Operation(summary = "Process a payment", description = "Authorizes and processes a payment idempotently for an order")
    public ResponseEntity<PaymentResponse> processPayment(
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @RequestHeader(value = "X-Mock-Payment-Outcome", required = false) String outcomeOverride,
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody ProcessPaymentRequest request) {

        Long authenticatedUserId = SecurityUtils.extractUserId(jwt);
        boolean isAdmin = SecurityUtils.isAdmin(jwt);
        String customerJwt = jwt != null ? jwt.getTokenValue() : null;

        PaymentResponse response = paymentService.processPayment(
                idempotencyKey,
                request,
                authenticatedUserId,
                isAdmin,
                outcomeOverride,
                customerJwt
        );

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/verify")
    @Operation(summary = "Verify frontend Razorpay payment signature", description = "Verifies Razorpay payment signature from client checkout modal")
    public ResponseEntity<PaymentResponse> verifyPayment(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody VerifyPaymentRequest request) {

        Long authenticatedUserId = SecurityUtils.extractUserId(jwt);
        boolean isAdmin = SecurityUtils.isAdmin(jwt);

        PaymentResponse response = paymentService.verifyPayment(request, authenticatedUserId, isAdmin);
        return ResponseEntity.ok(response);
    }

    @PostMapping(value = "/webhook", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Handle incoming webhook from Razorpay", description = "Verifies HMAC signature and processes payment events asynchronously")
    public ResponseEntity<Void> handleWebhook(
            @RequestHeader(value = "X-Razorpay-Signature", required = false) String signature,
            @RequestBody byte[] rawPayload) {

        paymentService.processWebhook(rawPayload, signature);
        return ResponseEntity.ok().build();
    }

    @GetMapping("/{paymentId}")
    @Operation(summary = "Get payment by ID", description = "Retrieves payment details by unique payment ID")
    public ResponseEntity<PaymentResponse> getPaymentById(
            @PathVariable String paymentId,
            @AuthenticationPrincipal Jwt jwt) {

        Long authenticatedUserId = SecurityUtils.extractUserId(jwt);
        boolean isAdmin = SecurityUtils.isAdmin(jwt);

        PaymentResponse response = paymentService.getPaymentById(paymentId, authenticatedUserId, isAdmin);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/order/{orderNumber}")
    @Operation(summary = "Get payment by order number", description = "Retrieves payment details for an order (used by user or Saga recovery)")
    public ResponseEntity<PaymentResponse> getPaymentByOrderNumber(
            @PathVariable String orderNumber,
            @AuthenticationPrincipal Jwt jwt) {

        Long authenticatedUserId = SecurityUtils.extractUserId(jwt);
        boolean isAdmin = SecurityUtils.isAdmin(jwt);

        PaymentResponse response = paymentService.getPaymentByOrderNumber(orderNumber, authenticatedUserId, isAdmin);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{paymentId}/refund")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Refund a payment", description = "Refunds a completed payment (Admin only)")
    public ResponseEntity<PaymentResponse> refundPayment(
            @PathVariable String paymentId,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody(required = false) RefundRequest request) {

        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("Idempotency-Key header is required for refunds");
        }
        RefundRequest req = request != null ? request : new RefundRequest(null, "Admin initiated refund");
        PaymentResponse response = paymentService.refundPayment(paymentId, idempotencyKey.trim(), req);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/admin/refunds/pending")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Get pending and failed refunds", description = "Retrieves pending and failed refunds requiring operational attention (Admin only)")
    public ResponseEntity<java.util.List<PaymentResponse>> getPendingRefundsForAdmin() {
        java.util.List<PaymentResponse> responses = paymentService.getPendingRefundsForAdmin();
        return ResponseEntity.ok(responses);
    }
}
