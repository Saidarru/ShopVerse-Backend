package com.shopverse.paymentservice.controller;

import com.shopverse.paymentservice.dto.AdminAuditLogResponse;
import com.shopverse.paymentservice.dto.AdminPaymentMetricsResponse;
import com.shopverse.paymentservice.dto.PagedResponse;
import com.shopverse.paymentservice.dto.PaymentResponse;
import com.shopverse.paymentservice.entity.PaymentStatus;
import com.shopverse.paymentservice.service.AdminAuditLogService;
import com.shopverse.paymentservice.service.AdminPaymentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;

@RestController
@RequestMapping("/api/v1/admin/payments")
@Validated
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin Payment Operations", description = "Administrator payment ledger search, refund reconciliation visibility, currency metrics, and audit logs")
public class AdminPaymentController {

    private final AdminPaymentService adminPaymentService;
    private final AdminAuditLogService auditLogService;

    public AdminPaymentController(AdminPaymentService adminPaymentService, AdminAuditLogService auditLogService) {
        this.adminPaymentService = adminPaymentService;
        this.auditLogService = auditLogService;
    }

    @GetMapping
    @Operation(summary = "Search payment transactions with status and method filters")
    public ResponseEntity<PagedResponse<PaymentResponse>> searchPayments(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) PaymentStatus status,
            @RequestParam(required = false) String paymentMethod,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to) {
        return ResponseEntity.ok(
                adminPaymentService.searchPayments(page, size, sort, q, status, paymentMethod, from, to)
        );
    }

    @GetMapping("/refunds/pending")
    @Operation(summary = "List payments in REFUND_PENDING or REFUND_FAILED status")
    public ResponseEntity<PagedResponse<PaymentResponse>> getPendingOrFailedRefunds(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(adminPaymentService.getPendingOrFailedRefunds(page, size));
    }

    @GetMapping("/metrics")
    @Operation(summary = "Get payment counts and captured/refunded volumes grouped by currency")
    public ResponseEntity<AdminPaymentMetricsResponse> getMetrics() {
        return ResponseEntity.ok(adminPaymentService.getMetrics());
    }

    @GetMapping("/audit-logs")
    @Operation(summary = "Query immutable payment admin audit logs")
    public ResponseEntity<PagedResponse<AdminAuditLogResponse>> getAuditLogs(
            @RequestParam(required = false) String actionType,
            @RequestParam(required = false) String actorEmail,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(auditLogService.searchLogs(actionType, actorEmail, q, from, to, page, size));
    }
}
