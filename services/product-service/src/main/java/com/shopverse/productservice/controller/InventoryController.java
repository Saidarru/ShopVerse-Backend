package com.shopverse.productservice.controller;

import com.shopverse.productservice.dto.ReservationReleaseRequest;
import com.shopverse.productservice.dto.ReservationRequest;
import com.shopverse.productservice.dto.ReservationResponse;
import com.shopverse.productservice.service.InventoryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@RestController
@RequestMapping("/api/v1/inventory")
@Validated
@Tag(name = "Inventory Reservation Management", description = "Endpoints for atomic inventory reservations, confirmations, releases, and status inquiries")
public class InventoryController {

    private static final Logger log = LoggerFactory.getLogger(InventoryController.class);

    private final InventoryService inventoryService;
    private final String internalServiceKey;

    public InventoryController(
            InventoryService inventoryService,
            @Value("${app.service.internal-key:}") String internalServiceKey) {
        this.inventoryService = inventoryService;
        this.internalServiceKey = internalServiceKey;
    }

    private void validateInternalKey(String providedKey) {
        if (internalServiceKey == null || internalServiceKey.isBlank()) {
            log.warn("Unauthorized inventory access attempt: internal service key is not configured on this instance");
            throw new AccessDeniedException("Internal service authentication is not configured");
        }
        if (providedKey == null || providedKey.isBlank()) {
            log.warn("Unauthorized inventory access attempt: missing X-Internal-Service-Key header");
            throw new AccessDeniedException("Missing required internal service key");
        }

        byte[] expectedBytes = internalServiceKey.getBytes(StandardCharsets.UTF_8);
        byte[] actualBytes = providedKey.getBytes(StandardCharsets.UTF_8);

        if (!MessageDigest.isEqual(expectedBytes, actualBytes)) {
            log.warn("Unauthorized inventory access attempt: invalid X-Internal-Service-Key provided");
            throw new AccessDeniedException("Invalid internal service key");
        }
    }

    @PostMapping("/reserve")
    @Operation(summary = "Reserve inventory", description = "Atomically decrements stock and creates an inventory reservation with price and SKU snapshot. Concurrency-safe and idempotent.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Inventory successfully reserved",
                    content = @Content(schema = @Schema(implementation = ReservationResponse.class))),
            @ApiResponse(responseCode = "400", description = "Invalid request or product not ACTIVE",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "Forbidden: missing or invalid internal service key",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "Product not found",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "Insufficient stock or conflict",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ResponseEntity<ReservationResponse> reserve(
            @RequestHeader(value = "X-Internal-Service-Key", required = false) String internalKey,
            @Valid @RequestBody ReservationRequest request) {
        validateInternalKey(internalKey);
        ReservationResponse response = inventoryService.reserve(request);
        URI location = URI.create("/api/v1/inventory/" + response.reservationId());
        return ResponseEntity.created(location).body(response);
    }

    @PostMapping("/{reservationId}/confirm")
    @Operation(summary = "Confirm reservation", description = "Confirms an existing inventory reservation upon order commit/payment. Idempotent.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Reservation confirmed",
                    content = @Content(schema = @Schema(implementation = ReservationResponse.class))),
            @ApiResponse(responseCode = "403", description = "Forbidden: missing or invalid internal service key",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "Reservation not found",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "Reservation was already released or expired",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ResponseEntity<ReservationResponse> confirm(
            @RequestHeader(value = "X-Internal-Service-Key", required = false) String internalKey,
            @Parameter(description = "Unique reservation identifier", example = "ORD-20261026-ABCD12-P1")
            @PathVariable("reservationId") String reservationId) {
        validateInternalKey(internalKey);
        ReservationResponse response = inventoryService.confirm(reservationId);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{reservationId}/release")
    @Operation(summary = "Release reservation", description = "Releases an inventory reservation and restores product stock. Idempotent (never restores stock twice).")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Reservation released and stock restored",
                    content = @Content(schema = @Schema(implementation = ReservationResponse.class))),
            @ApiResponse(responseCode = "403", description = "Forbidden: missing or invalid internal service key",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "Reservation not found",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ResponseEntity<ReservationResponse> release(
            @RequestHeader(value = "X-Internal-Service-Key", required = false) String internalKey,
            @Parameter(description = "Unique reservation identifier", example = "ORD-20261026-ABCD12-P1")
            @PathVariable("reservationId") String reservationId,
            @RequestBody(required = false) ReservationReleaseRequest request) {
        validateInternalKey(internalKey);
        ReservationResponse response = inventoryService.release(reservationId, request);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{reservationId}")
    @Operation(summary = "Get reservation status", description = "Retrieves authoritative status and timestamps for an inventory reservation.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Reservation found",
                    content = @Content(schema = @Schema(implementation = ReservationResponse.class))),
            @ApiResponse(responseCode = "403", description = "Forbidden: missing or invalid internal service key",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "Reservation not found",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ResponseEntity<ReservationResponse> getReservation(
            @RequestHeader(value = "X-Internal-Service-Key", required = false) String internalKey,
            @Parameter(description = "Unique reservation identifier", example = "ORD-20261026-ABCD12-P1")
            @PathVariable("reservationId") String reservationId) {
        validateInternalKey(internalKey);
        ReservationResponse response = inventoryService.getReservation(reservationId);
        return ResponseEntity.ok(response);
    }
}


