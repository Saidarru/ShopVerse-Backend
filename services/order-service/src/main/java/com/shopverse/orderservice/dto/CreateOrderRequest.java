package com.shopverse.orderservice.dto;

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
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Schema(description = "Order checkout and placement request")
public record CreateOrderRequest(
        @Schema(description = "List of items to purchase")
        @NotEmpty(message = "Order must contain at least one item")
        List<@Valid OrderItemRequest> items,

        @Schema(description = "Delivery shipping address (required unless shippingAddressId is provided)", example = "742 Evergreen Terrace, Springfield, OR 97477")
        @Size(max = 500, message = "Shipping address cannot exceed 500 characters")
        String shippingAddress,

        @Schema(description = "Billing address (defaults to shipping address if omitted)", example = "742 Evergreen Terrace, Springfield, OR 97477")
        @Size(max = 500, message = "Billing address cannot exceed 500 characters")
        String billingAddress,

        @Schema(description = "Customer-reviewed expected total amount", example = "199.98")
        @NotNull(message = "Expected total amount is required")
        @DecimalMin(value = "0.01", message = "Expected total amount must be positive")
        BigDecimal expectedTotalAmount,

        @Schema(description = "Customer-reviewed expected currency", example = "USD")
        @NotBlank(message = "Expected currency is required")
        String expectedCurrency,

        @Schema(description = "Customer-reviewed expected item snapshot for checkout price validation")
        @NotNull(message = "Expected items list is required")
        @NotEmpty(message = "Expected items list cannot be empty")
        List<@Valid ExpectedOrderItemRequest> expectedItems,

        @Schema(description = "Optional saved shipping address ID from customer address book", example = "101")
        @Positive(message = "Shipping address ID must be positive")
        Long shippingAddressId,

        @Schema(description = "Optional saved billing address ID from customer address book", example = "102")
        @Positive(message = "Billing address ID must be positive")
        Long billingAddressId
) {
        public CreateOrderRequest(
                List<OrderItemRequest> items,
                String shippingAddress,
                String billingAddress,
                BigDecimal expectedTotalAmount,
                String expectedCurrency,
                List<ExpectedOrderItemRequest> expectedItems
        ) {
                this(items, shippingAddress, billingAddress, expectedTotalAmount, expectedCurrency, expectedItems, null, null);
        }

        @AssertTrue(message = "Either shippingAddressId or shippingAddress must be provided")
        public boolean isShippingDestinationProvided() {
                return shippingAddressId != null || (shippingAddress != null && !shippingAddress.isBlank());
        }
        public CreateOrderRequest {
                if (expectedTotalAmount == null || expectedTotalAmount.compareTo(BigDecimal.ZERO) <= 0) {
                        throw new IllegalArgumentException("Expected total amount is required and must be positive");
                }
                if (expectedCurrency == null || expectedCurrency.isBlank()) {
                        throw new IllegalArgumentException("Expected currency is required");
                }
                if (expectedItems == null || expectedItems.isEmpty()) {
                        throw new IllegalArgumentException("Expected items snapshot is required and cannot be empty");
                }
                if (items != null) {
                        Set<Long> seenItems = new HashSet<>();
                        for (OrderItemRequest item : items) {
                                if (item != null && item.productId() != null) {
                                        if (!seenItems.add(item.productId())) {
                                                throw new IllegalArgumentException("Duplicate product ID in items: " + item.productId());
                                        }
                                }
                        }
                }
                if (expectedItems != null) {
                        Set<Long> seenExpected = new HashSet<>();
                        for (ExpectedOrderItemRequest item : expectedItems) {
                                if (item != null && item.productId() != null) {
                                        if (!seenExpected.add(item.productId())) {
                                                throw new IllegalArgumentException("Duplicate product ID in expected items: " + item.productId());
                                        }
                                }
                        }
                }
        }
}



