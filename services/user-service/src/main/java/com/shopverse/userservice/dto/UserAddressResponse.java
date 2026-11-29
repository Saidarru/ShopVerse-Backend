package com.shopverse.userservice.dto;

import com.shopverse.userservice.entity.AddressLabel;
import com.shopverse.userservice.entity.UserAddress;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/**
 * Customer-facing representation of a saved address book entry.
 */
@Schema(description = "Customer saved address response payload")
public record UserAddressResponse(
        @Schema(description = "Unique address identifier", example = "101")
        Long id,

        @Schema(description = "Owning user identifier", example = "42")
        Long userId,

        @Schema(description = "Address label", example = "HOME")
        AddressLabel label,

        @Schema(description = "Recipient name", example = "Jane Doe")
        String recipientName,

        @Schema(description = "Contact phone number", example = "+1-555-010-2000")
        String phone,

        @Schema(description = "Primary street address line", example = "742 Evergreen Terrace")
        String line1,

        @Schema(description = "Secondary street address line", example = "Apt 4B")
        String line2,

        @Schema(description = "City", example = "Springfield")
        String city,

        @Schema(description = "State or province", example = "OR")
        String state,

        @Schema(description = "Postal or ZIP code", example = "97477")
        String postalCode,

        @Schema(description = "2-letter ISO country code", example = "US")
        String countryCode,

        @Schema(description = "Whether this is the default shipping address", example = "true")
        boolean defaultShipping,

        @Schema(description = "Whether this is the default billing address", example = "false")
        boolean defaultBilling,

        @Schema(description = "Formatted single-line summary for checkout preview", example = "Jane Doe, 742 Evergreen Terrace, Apt 4B, Springfield, OR 97477, US (+1-555-010-2000)")
        String formattedAddress,

        @Schema(description = "Creation timestamp")
        LocalDateTime createdAt,

        @Schema(description = "Last modification timestamp")
        LocalDateTime updatedAt
) {
    public static UserAddressResponse fromEntity(UserAddress address) {
        return new UserAddressResponse(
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
                address.toFormattedSingleLine(),
                address.getCreatedAt(),
                address.getUpdatedAt()
        );
    }
}
