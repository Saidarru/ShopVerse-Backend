package com.shopverse.cartservice.client.dto;

public record OrderItemDto(
        Long productId,
        Integer quantity
) {
}

