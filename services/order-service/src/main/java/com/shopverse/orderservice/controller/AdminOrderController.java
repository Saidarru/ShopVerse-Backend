package com.shopverse.orderservice.controller;

import com.shopverse.orderservice.dto.AdminAuditLogResponse;
import com.shopverse.orderservice.dto.AdminOrderDetailResponse;
import com.shopverse.orderservice.dto.AdminOrderMetricsResponse;
import com.shopverse.orderservice.dto.AdminReasonRequest;
import com.shopverse.orderservice.dto.AdminRefundOutboxDto;
import com.shopverse.orderservice.dto.AdminSagaSummaryDto;
import com.shopverse.orderservice.dto.OrderResponse;
import com.shopverse.orderservice.dto.PagedResponse;
import com.shopverse.orderservice.entity.OrderStatus;
import com.shopverse.orderservice.service.AdminAuditLogService;
import com.shopverse.orderservice.service.AdminOrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;

@RestController
@RequestMapping("/api/v1/admin/orders")
@Validated
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin Order Operations", description = "Administrator order search, saga triage, refund outbox retries, currency metrics, and audit logs")
public class AdminOrderController {

    private final AdminOrderService adminOrderService;
    private final AdminAuditLogService auditLogService;

    public AdminOrderController(AdminOrderService adminOrderService, AdminAuditLogService auditLogService) {
        this.adminOrderService = adminOrderService;
        this.auditLogService = auditLogService;
    }

    @GetMapping
    @Operation(summary = "Search all orders with operational filters")
    public ResponseEntity<PagedResponse<OrderResponse>> searchOrders(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) OrderStatus status,
            @RequestParam(required = false) Long userId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to) {
        return ResponseEntity.ok(adminOrderService.searchOrders(page, size, sort, q, status, userId, from, to));
    }

    @GetMapping("/{orderNumber}")
    @Operation(summary = "Get full order detail including saga, shipment, and refund outbox entries")
    public ResponseEntity<AdminOrderDetailResponse> getOrderDetail(@PathVariable String orderNumber) {
        return ResponseEntity.ok(adminOrderService.getOrderDetail(orderNumber));
    }

    @GetMapping("/metrics")
    @Operation(summary = "Get order status counts and currency-separated revenue totals")
    public ResponseEntity<AdminOrderMetricsResponse> getMetrics() {
        return ResponseEntity.ok(adminOrderService.getOrderMetrics());
    }

    @GetMapping("/sagas/stuck")
    @Operation(summary = "List stuck or manual-intervention order sagas")
    public ResponseEntity<PagedResponse<AdminSagaSummaryDto>> getStuckSagas(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(adminOrderService.getStuckSagas(page, size));
    }

    @GetMapping("/refunds/failed")
    @Operation(summary = "List failed refund outbox entries requiring operator review")
    public ResponseEntity<PagedResponse<AdminRefundOutboxDto>> getFailedRefunds(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(adminOrderService.getFailedRefunds(page, size));
    }

    @PostMapping("/refunds/{outboxId}/retry")
    @Operation(summary = "Idempotently retry a failed refund outbox record")
    public ResponseEntity<AdminRefundOutboxDto> retryFailedRefund(
            @PathVariable Long outboxId,
            @Valid @RequestBody AdminReasonRequest request) {
        return ResponseEntity.ok(adminOrderService.retryFailedRefund(outboxId, request));
    }

    @GetMapping("/audit-logs")
    @Operation(summary = "Query immutable order and shipment audit logs")
    public ResponseEntity<PagedResponse<AdminAuditLogResponse>> getAuditLogs(
            @RequestParam(required = false) String domain,
            @RequestParam(required = false) String actionType,
            @RequestParam(required = false) String actorEmail,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(auditLogService.searchLogs(domain, actionType, actorEmail, q, from, to, page, size));
    }
}
