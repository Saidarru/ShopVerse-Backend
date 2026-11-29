package com.shopverse.cartservice.client.dto;

/**
 * Immutable structured address snapshot returned from Order Service on created orders.
 */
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
