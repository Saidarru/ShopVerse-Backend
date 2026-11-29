package com.shopverse.orderservice.shipment.controller;

import com.shopverse.orderservice.dto.AdminAuditLogResponse;
import com.shopverse.orderservice.dto.AdminShipmentMetricsResponse;
import com.shopverse.orderservice.dto.PagedResponse;
import com.shopverse.orderservice.service.AdminAuditLogService;
import com.shopverse.orderservice.shipment.dto.IngestTrackingEventRequest;
import com.shopverse.orderservice.shipment.dto.ShipmentResponse;
import com.shopverse.orderservice.shipment.dto.ShipmentTrackingEventResponse;
import com.shopverse.orderservice.shipment.entity.ShipmentStatus;
import com.shopverse.orderservice.shipment.service.AdminShipmentService;
import com.shopverse.orderservice.shipment.service.ShipmentService;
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
@RequestMapping("/api/v1/admin/shipments")
@Validated
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin Shipment Operations", description = "Administrator shipment search, carrier metrics, tracking event ingestion, and shipment audit logs")
public class AdminShipmentController {

    private final AdminShipmentService adminShipmentService;
    private final ShipmentService shipmentService;
    private final AdminAuditLogService auditLogService;

    public AdminShipmentController(
            AdminShipmentService adminShipmentService,
            ShipmentService shipmentService,
            AdminAuditLogService auditLogService) {
        this.adminShipmentService = adminShipmentService;
        this.shipmentService = shipmentService;
        this.auditLogService = auditLogService;
    }

    @GetMapping
    @Operation(summary = "Search shipments across orders")
    public ResponseEntity<PagedResponse<ShipmentResponse>> searchShipments(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) ShipmentStatus status,
            @RequestParam(required = false) String carrier) {
        return ResponseEntity.ok(adminShipmentService.searchShipments(page, size, sort, q, status, carrier));
    }

    @GetMapping("/metrics")
    @Operation(summary = "Get shipment status and carrier breakdown metrics")
    public ResponseEntity<AdminShipmentMetricsResponse> getMetrics() {
        return ResponseEntity.ok(adminShipmentService.getMetrics());
    }

    @PostMapping("/{trackingNumber}/events")
    @Operation(summary = "Ingest carrier tracking update as administrator with audit logging")
    public ResponseEntity<ShipmentTrackingEventResponse> ingestTrackingEvent(
            @PathVariable String trackingNumber,
            @Valid @RequestBody IngestTrackingEventRequest request) {
        return ResponseEntity.ok(shipmentService.ingestTrackingEvent(trackingNumber, request));
    }

    @GetMapping("/audit-logs")
    @Operation(summary = "Query immutable shipment audit logs")
    public ResponseEntity<PagedResponse<AdminAuditLogResponse>> getAuditLogs(
            @RequestParam(required = false) String actionType,
            @RequestParam(required = false) String actorEmail,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(auditLogService.searchLogs("SHIPMENT", actionType, actorEmail, q, from, to, page, size));
    }
}
