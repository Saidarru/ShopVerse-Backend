package com.shopverse.userservice.dto;

import com.shopverse.userservice.entity.AddressLabel;
import com.shopverse.userservice.entity.UserAddress;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Internal service-to-service representation returned to Order Service during checkout address resolution.
 */
@Schema(description = "Internal resolved customer address snapshot")
public record InternalUserAddressResponse(
        Long id,
        Long userId,
        AddressLabel label,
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
    public static InternalUserAddressResponse fromEntity(UserAddress address) {
        return new InternalUserAddressResponse(
                address.getId(),
                address.resolveUserId(),
                address.getLabel(),
                address.getRecipientName(),
                address.getPhone(),
                address.getLine1(),
                address.getLine2(),
                address.getCity(),
                address.getState(),
                address.getPostalCode(),
                address.getCountryCode(),
                address.isDefaultShipping(),
                address.isDefaultBilling(),
                address.toFormattedSingleLine()
        );
    }
}
