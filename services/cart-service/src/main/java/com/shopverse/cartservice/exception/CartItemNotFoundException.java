package com.shopverse.cartservice.exception;

public class CartItemNotFoundException extends RuntimeException {

    private final Long productId;

    public CartItemNotFoundException(Long productId) {
        super("Cart item with productId " + productId + " was not found in your cart");
        this.productId = productId;
    }

    public Long getProductId() {
        return productId;
    }
}

