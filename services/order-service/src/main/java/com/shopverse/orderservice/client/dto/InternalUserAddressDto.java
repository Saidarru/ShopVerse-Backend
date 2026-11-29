package com.shopverse.orderservice.client.dto;

/**
 * Response payload from User Service internal checkout address lookup endpoint.
 */
public record InternalUserAddressDto(
        Long id,
        Long userId,
        String label,
        String recipientName,
        String phone,
        String line1,
        String line2,
        String city,
        String state,
        String postalCode,
        String countryCode,
        boolean defaultShipping,
        boolean defaultBilling,
        String formattedAddress
) {
}
