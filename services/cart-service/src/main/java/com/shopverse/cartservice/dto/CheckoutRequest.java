package com.shopverse.cartservice.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

@Schema(description = "Checkout request to convert active shopping cart into an order")
public record CheckoutRequest(
        @Schema(description = "Shipping delivery address (required unless shippingAddressId is provided)", example = "742 Evergreen Terrace, Springfield, OR 97477")
        @Size(max = 500, message = "Shipping address cannot exceed 500 characters")
        String shippingAddress,

        @Schema(description = "Billing address (defaults to shipping address if omitted)", example = "742 Evergreen Terrace, Springfield, OR 97477")
        @Size(max = 500, message = "Billing address cannot exceed 500 characters")
        String billingAddress,

        @Schema(description = "Customer-reviewed expected total amount", example = "199.98")
        @NotNull(message = "Expected total amount is required")
        @DecimalMin(value = "0.01", message = "Expected total amount must be positive")
        BigDecimal expectedTotalAmount,

        @Schema(description = "Customer-reviewed expected currency (ISO 4217)", example = "USD")
        @NotBlank(message = "Expected currency is required")
        String expectedCurrency,

        @Schema(description = "List of customer-reviewed items with expected unit prices")
        @NotNull(message = "Expected items snapshot is required")
        @NotEmpty(message = "Expected items snapshot cannot be empty")
        List<@Valid ExpectedCartItemDto> expectedItems,

        @Schema(description = "Optional saved shipping address ID from customer address book", example = "101")
        @Positive(message = "Shipping address ID must be positive")
        Long shippingAddressId,

        @Schema(description = "Optional saved billing address ID from customer address book", example = "102")
        @Positive(message = "Billing address ID must be positive")
        Long billingAddressId
) {
    public CheckoutRequest(
            String shippingAddress,
            String billingAddress,
            BigDecimal expectedTotalAmount,
            String expectedCurrency,
            List<ExpectedCartItemDto> expectedItems
    ) {
        this(shippingAddress, billingAddress, expectedTotalAmount, expectedCurrency, expectedItems, null, null);
    }

    @AssertTrue(message = "Either shippingAddressId or shippingAddress must be provided")
    public boolean isShippingDestinationProvided() {
        return shippingAddressId != null || (shippingAddress != null && !shippingAddress.isBlank());
    }
    public CheckoutRequest {
        if (expectedTotalAmount == null || expectedTotalAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Expected total amount is required and must be positive");
        }
        if (expectedCurrency == null || expectedCurrency.isBlank()) {
            throw new IllegalArgumentException("Expected currency is required");
        }
        if (expectedItems == null || expectedItems.isEmpty()) {
            throw new IllegalArgumentException("Expected items snapshot is required and cannot be empty");
        }
        long uniqueCount = expectedItems.stream()
                .filter(i -> i != null && i.productId() != null)
                .map(ExpectedCartItemDto::productId)
                .distinct()
                .count();
        if (uniqueCount != expectedItems.size()) {
            throw new IllegalArgumentException("Duplicate product IDs found in expected items snapshot");
        }
    }
}

