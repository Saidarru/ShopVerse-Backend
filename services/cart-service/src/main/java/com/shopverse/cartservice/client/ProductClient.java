package com.shopverse.cartservice.client;

import com.shopverse.cartservice.client.dto.BatchProductResponseDto;
import com.shopverse.cartservice.client.dto.ProductDto;

import java.util.List;

public interface ProductClient {

    ProductDto getProductById(Long productId);

    BatchProductResponseDto getProductsBatch(List<Long> productIds);
}

