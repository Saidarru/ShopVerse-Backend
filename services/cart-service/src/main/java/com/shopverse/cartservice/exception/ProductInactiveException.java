package com.shopverse.cartservice.exception;

public class ProductInactiveException extends RuntimeException {

    private final Long productId;

    public ProductInactiveException(Long productId) {
        super("Product with ID " + productId + " is currently inactive or unavailable for purchase");
        this.productId = productId;
    }

    public Long getProductId() {
        return productId;
    }
}

