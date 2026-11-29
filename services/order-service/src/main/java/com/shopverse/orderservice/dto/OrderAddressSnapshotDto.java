package com.shopverse.orderservice.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Immutable structured snapshot of a customer's delivery or billing address captured at checkout.
 */
@Schema(description = "Immutable structured address snapshot stored on an order")
public record OrderAddressSnapshotDto(
        Long sourceAddressId,
        String label,
        String recipientName,
        String phone,
        String line1,
        String line2,
        String city,
        String state,
        String postalCode,
        String countryCode,
        String formattedAddress
) {
}
