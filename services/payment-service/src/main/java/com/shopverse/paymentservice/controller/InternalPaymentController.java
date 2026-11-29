package com.shopverse.paymentservice.controller;

import com.shopverse.paymentservice.dto.InternalRefundRequest;
import com.shopverse.paymentservice.dto.PaymentResponse;
import com.shopverse.paymentservice.exception.PaymentAccessDeniedException;
import com.shopverse.paymentservice.service.PaymentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@RestController
@RequestMapping("/api/v1/internal/payments")
@Tag(name = "Internal Payment Operations", description = "Service-to-service endpoints secured via shared internal key")
public class InternalPaymentController {

    private static final Logger log = LoggerFactory.getLogger(InternalPaymentController.class);

    private final PaymentService paymentService;
    private final String internalServiceKey;

    public InternalPaymentController(
            PaymentService paymentService,
            @Value("${app.service.internal-key:}") String internalServiceKey) {
        this.paymentService = paymentService;
        this.internalServiceKey = internalServiceKey;
    }

    @PostMapping("/{paymentId}/refund")
    @Operation(summary = "Process internal service refund", description = "Executes refund requested by internal microservices (e.g., Order Service)")
    public ResponseEntity<PaymentResponse> processInternalRefund(
            @PathVariable String paymentId,
            @RequestHeader(value = "X-Internal-Service-Key", required = false) String providedKey,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody InternalRefundRequest request) {

        validateInternalKey(providedKey);

        if (idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("Idempotency-Key header must not be blank");
        }

        PaymentResponse response = paymentService.processInternalRefund(paymentId, idempotencyKey, request);
        return ResponseEntity.ok(response);
    }

    private void validateInternalKey(String providedKey) {
        if (internalServiceKey == null || internalServiceKey.isBlank()) {
            log.warn("Unauthorized internal service request: internal service key is not configured on this instance");
            throw new PaymentAccessDeniedException("Internal service authentication is not configured");
        }
        if (providedKey == null || providedKey.isBlank()) {
            log.warn("Unauthorized internal service request: missing X-Internal-Service-Key header");
            throw new PaymentAccessDeniedException("Missing required internal service key");
        }

        byte[] expectedBytes = internalServiceKey.getBytes(StandardCharsets.UTF_8);
        byte[] actualBytes = providedKey.getBytes(StandardCharsets.UTF_8);

        if (!MessageDigest.isEqual(expectedBytes, actualBytes)) {
            log.warn("Unauthorized internal service request: invalid X-Internal-Service-Key provided");
            throw new PaymentAccessDeniedException("Invalid internal service key");
        }
    }
}

