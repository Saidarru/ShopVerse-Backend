package com.shopverse.cartservice.client;

import com.shopverse.cartservice.client.dto.CreateOrderDto;
import com.shopverse.cartservice.client.dto.OrderResponseDto;

public interface OrderClient {

    OrderResponseDto createOrder(CreateOrderDto request, String idempotencyKey, String jwtToken);
}

