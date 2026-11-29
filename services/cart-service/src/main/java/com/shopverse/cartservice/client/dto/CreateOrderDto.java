package com.shopverse.cartservice.client.dto;

import java.math.BigDecimal;
import java.util.List;

public record CreateOrderDto(
        List<OrderItemDto> items,
        String shippingAddress,
        String billingAddress,
        BigDecimal expectedTotalAmount,
        String expectedCurrency,
        List<ExpectedOrderItemDto> expectedItems,
        Long shippingAddressId,
        Long billingAddressId
) {
    public CreateOrderDto(
            List<OrderItemDto> items,
            String shippingAddress,
            String billingAddress,
            BigDecimal expectedTotalAmount,
            String expectedCurrency,
            List<ExpectedOrderItemDto> expectedItems
    ) {
        this(items, shippingAddress, billingAddress, expectedTotalAmount, expectedCurrency, expectedItems, null, null);
    }

    public CreateOrderDto(List<OrderItemDto> items, String shippingAddress, String billingAddress) {
        this(items, shippingAddress, billingAddress, null, null, null, null, null);
    }
}
