package com.shopverse.cartservice.client.dto;

import java.util.List;

public record BatchProductRequestDto(
        List<Long> productIds
) {
}
