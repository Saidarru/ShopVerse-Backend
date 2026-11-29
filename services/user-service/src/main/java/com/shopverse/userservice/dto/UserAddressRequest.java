package com.shopverse.userservice.dto;

import com.shopverse.userservice.entity.AddressLabel;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Validated request payload for creating or updating a customer's saved address.
 */
@Schema(description = "Customer saved address request payload")
public record UserAddressRequest(
        @Schema(description = "Address label (HOME, WORK, or OTHER)", example = "HOME")
        @Pattern(regexp = "^(HOME|WORK|OTHER)$", message = "Address label must be HOME, WORK, or OTHER")
        String label,

        @Schema(description = "Recipient full name", example = "Jane Doe")
        @NotBlank(message = "Recipient name is required")
        @Size(max = 120, message = "Recipient name cannot exceed 120 characters")
        String recipientName,

        @Schema(description = "Contact phone number for delivery", example = "+1-555-010-2000")
        @NotBlank(message = "Phone number is required")
        @Size(max = 25, message = "Phone number cannot exceed 25 characters")
        @Pattern(regexp = "^\\+?[0-9\\s\\-()]{7,25}$", message = "Phone number format is invalid")
        String phone,

        @Schema(description = "Primary street address line", example = "742 Evergreen Terrace")
        @NotBlank(message = "Address line 1 is required")
        @Size(max = 200, message = "Address line 1 cannot exceed 200 characters")
        String line1,

        @Schema(description = "Apartment, suite, or unit number (optional)", example = "Apt 4B")
        @Size(max = 200, message = "Address line 2 cannot exceed 200 characters")
        String line2,

        @Schema(description = "City", example = "Springfield")
        @NotBlank(message = "City is required")
        @Size(max = 100, message = "City cannot exceed 100 characters")
        String city,

        @Schema(description = "State or province", example = "OR")
        @NotBlank(message = "State is required")
        @Size(max = 100, message = "State cannot exceed 100 characters")
        String state,

        @Schema(description = "Postal or ZIP code", example = "97477")
        @NotBlank(message = "Postal code is required")
        @Size(max = 30, message = "Postal code cannot exceed 30 characters")
        String postalCode,

        @Schema(description = "ISO 3166-1 alpha-2 country code", example = "US")
        @NotBlank(message = "Country code is required")
        @Pattern(regexp = "^[A-Z]{2}$", message = "Country code must be a 2-letter ISO code")
        String countryCode,

        @Schema(description = "Set this address as default shipping address", example = "true")
        Boolean defaultShipping,

        @Schema(description = "Set this address as default billing address", example = "false")
        Boolean defaultBilling
) {
    public UserAddressRequest {
        label = (label == null || label.isBlank()) ? AddressLabel.HOME.name() : label.trim().toUpperCase();
        recipientName = recipientName != null ? recipientName.trim() : null;
        phone = phone != null ? phone.trim() : null;
        line1 = line1 != null ? line1.trim() : null;
        line2 = (line2 != null && !line2.isBlank()) ? line2.trim() : null;
        city = city != null ? city.trim() : null;
        state = state != null ? state.trim() : null;
        postalCode = postalCode != null ? postalCode.trim() : null;
        countryCode = countryCode != null ? countryCode.trim().toUpperCase() : null;
    }

    public AddressLabel toLabelEnum() {
        return AddressLabel.valueOf(label);
    }
}
