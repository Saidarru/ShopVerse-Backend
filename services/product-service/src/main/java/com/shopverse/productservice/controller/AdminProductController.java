package com.shopverse.productservice.controller;

import com.shopverse.productservice.dto.AdminAuditLogResponse;
import com.shopverse.productservice.dto.AdminCategorySummaryResponse;
import com.shopverse.productservice.dto.AdminProductMetricsResponse;
import com.shopverse.productservice.dto.AdminStockAdjustmentRequest;
import com.shopverse.productservice.dto.PagedResponse;
import com.shopverse.productservice.dto.ProductResponse;
import com.shopverse.productservice.entity.ProductStatus;
import com.shopverse.productservice.service.AdminAuditLogService;
import com.shopverse.productservice.service.AdminProductService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/products")
@Validated
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin Product Operations", description = "Administrator catalog search, stock governance, category metrics, and audit logs")
public class AdminProductController {

    private final AdminProductService adminProductService;
    private final AdminAuditLogService auditLogService;

    public AdminProductController(AdminProductService adminProductService, AdminAuditLogService auditLogService) {
        this.adminProductService = adminProductService;
        this.auditLogService = auditLogService;
    }

    @GetMapping
    @Operation(summary = "Search admin product catalog with stock-state filters")
    public ResponseEntity<PagedResponse<ProductResponse>> searchProducts(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "id,desc") String sort,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) ProductStatus status,
            @RequestParam(defaultValue = "ALL") String stockState,
            @RequestParam(defaultValue = "10") int lowStockThreshold) {
        return ResponseEntity.ok(
                adminProductService.searchProducts(page, size, sort, q, category, status, stockState, lowStockThreshold)
        );
    }

    @GetMapping("/metrics")
    @Operation(summary = "Get product catalog and inventory health metrics")
    public ResponseEntity<AdminProductMetricsResponse> getMetrics(
            @RequestParam(defaultValue = "10") int lowStockThreshold) {
        return ResponseEntity.ok(adminProductService.getMetrics(lowStockThreshold));
    }

    @GetMapping("/categories")
    @Operation(summary = "Get category counts and stock breakdowns")
    public ResponseEntity<List<AdminCategorySummaryResponse>> getCategorySummaries() {
        return ResponseEntity.ok(adminProductService.getCategorySummaries());
    }

    @PatchMapping("/{id}/stock")
    @Operation(summary = "Atomically adjust product stock with audit trail")
    public ResponseEntity<ProductResponse> adjustStock(
            @PathVariable Long id,
            @Valid @RequestBody AdminStockAdjustmentRequest request) {
        return ResponseEntity.ok(adminProductService.adjustStock(id, request));
    }

    @GetMapping("/audit-logs")
    @Operation(summary = "Query immutable product audit logs")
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
