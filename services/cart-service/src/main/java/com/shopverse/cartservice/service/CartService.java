package com.shopverse.cartservice.service;

import com.shopverse.cartservice.client.dto.OrderResponseDto;
import com.shopverse.cartservice.dto.AddToCartRequest;
import com.shopverse.cartservice.dto.CartResponse;
import com.shopverse.cartservice.dto.CheckoutRequest;
import com.shopverse.cartservice.dto.UpdateCartItemRequest;

public interface CartService {

    CartResponse getCart(Long userId);

    CartResponse addItemToCart(Long userId, AddToCartRequest request);

    CartResponse updateItemQuantity(Long userId, Long productId, UpdateCartItemRequest request);

    CartResponse removeItemFromCart(Long userId, Long productId);

    CartResponse clearCart(Long userId);

    OrderResponseDto checkout(Long userId, CheckoutRequest request, String idempotencyKey, String jwtToken);
}

