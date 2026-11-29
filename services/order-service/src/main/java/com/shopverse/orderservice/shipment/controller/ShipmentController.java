package com.shopverse.orderservice.shipment.controller;

import com.shopverse.orderservice.entity.Order;
import com.shopverse.orderservice.entity.OrderStatus;
import com.shopverse.orderservice.exception.InvalidOrderStateException;
import com.shopverse.orderservice.exception.OrderNotFoundException;
import com.shopverse.orderservice.repository.OrderRepository;
import com.shopverse.orderservice.shipment.dto.CreateShipmentRequest;
import com.shopverse.orderservice.shipment.dto.IngestTrackingEventRequest;
import com.shopverse.orderservice.shipment.dto.ShipmentHistoryResponse;
import com.shopverse.orderservice.shipment.dto.ShipmentResponse;
import com.shopverse.orderservice.shipment.dto.ShipmentTrackingEventResponse;
import com.shopverse.orderservice.shipment.service.ShipmentService;
import com.shopverse.orderservice.util.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Shipments", description = "Shipment lifecycle and carrier tracking management")
@SecurityRequirement(name = "bearerAuth")
public class ShipmentController {

    private static final Logger log = LoggerFactory.getLogger(ShipmentController.class);

    private final ShipmentService shipmentService;
    private final OrderRepository orderRepository;

    public ShipmentController(ShipmentService shipmentService, OrderRepository orderRepository) {
        this.shipmentService = shipmentService;
        this.orderRepository = orderRepository;
    }

    @PostMapping("/shipments")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Create shipment for an eligible confirmed order (Admin only)")
    public ResponseEntity<ShipmentResponse> createShipment(
            @Valid @RequestBody CreateShipmentRequest request) {

        log.info("Admin request to create shipment for order {}", request.orderNumber());
        Order order = orderRepository.findByOrderNumber(request.orderNumber())
                .orElseThrow(() -> new OrderNotFoundException("orderNumber " + request.orderNumber()));

        if (order.getStatus() != OrderStatus.CONFIRMED && order.getStatus() != OrderStatus.PROCESSING) {
            throw new InvalidOrderStateException("Shipment can only be created for CONFIRMED or PROCESSING orders. Current status: " + order.getStatus());
        }

        String recipientName = request.recipientName() != null ? request.recipientName() : "Customer";
        String shippingAddress = request.shippingAddress() != null ? request.shippingAddress() : order.getShippingAddress();

        ShipmentResponse response = shipmentService.createShipmentForOrder(
                order.getId(),
                order.getOrderNumber(),
                order.getUserId(),
                recipientName,
                shippingAddress,
                request.carrier()
        );

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/shipments/{trackingNumber}")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Get shipment details by tracking number")
    public ResponseEntity<ShipmentResponse> getShipmentByTrackingNumber(
            @PathVariable String trackingNumber,
            @AuthenticationPrincipal Jwt jwt) {

        Long currentUserId = SecurityUtils.extractUserId(jwt);
        boolean isAdmin = SecurityUtils.isAdmin(jwt);

        ShipmentResponse response = shipmentService.getShipmentByTrackingNumber(trackingNumber, currentUserId, isAdmin);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/shipments/{trackingNumber}/tracking")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Get shipment tracking history and audit log")
    public ResponseEntity<ShipmentHistoryResponse> getShipmentTrackingHistory(
            @PathVariable String trackingNumber,
            @AuthenticationPrincipal Jwt jwt) {

        Long currentUserId = SecurityUtils.extractUserId(jwt);
        boolean isAdmin = SecurityUtils.isAdmin(jwt);

        ShipmentHistoryResponse response = shipmentService.getShipmentHistory(trackingNumber, currentUserId, isAdmin);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/orders/{orderNumber}/shipment")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Get shipment for an order")
    public ResponseEntity<ShipmentResponse> getShipmentForOrder(
            @PathVariable String orderNumber,
            @AuthenticationPrincipal Jwt jwt) {

        Long currentUserId = SecurityUtils.extractUserId(jwt);
        boolean isAdmin = SecurityUtils.isAdmin(jwt);

        ShipmentResponse response = shipmentService.getShipmentByOrderNumber(orderNumber, currentUserId, isAdmin);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/shipments/{trackingNumber}/events")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Ingest carrier tracking update event")
    public ResponseEntity<ShipmentTrackingEventResponse> ingestTrackingEvent(
            @PathVariable String trackingNumber,
            @Valid @RequestBody IngestTrackingEventRequest request) {

        log.info("Received tracking event update for trackingNumber={}, externalEventId={}, status={}",
                trackingNumber, request.externalEventId(), request.status());

        ShipmentTrackingEventResponse response = shipmentService.ingestTrackingEvent(trackingNumber, request);
        return ResponseEntity.ok(response);
    }
}
