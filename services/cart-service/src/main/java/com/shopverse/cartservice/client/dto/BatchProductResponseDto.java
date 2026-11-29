package com.shopverse.cartservice.client.dto;

import java.util.Collections;
import java.util.List;

public record BatchProductResponseDto(
        List<BatchProductItemDto> products
) {
    public static BatchProductResponseDto empty() {
        return new BatchProductResponseDto(Collections.emptyList());
    }
}
