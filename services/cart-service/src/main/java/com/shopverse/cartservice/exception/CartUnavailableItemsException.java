package com.shopverse.cartservice.exception;

import java.util.Collections;
import java.util.List;

public class CartUnavailableItemsException extends RuntimeException {

    private final List<Long> unavailableProductIds;

    public CartUnavailableItemsException(List<Long> unavailableProductIds) {
        super("Cannot checkout: Cart contains unavailable or inactive products (" + unavailableProductIds + "). Please remove these items before checking out.");
        this.unavailableProductIds = unavailableProductIds != null ? Collections.unmodifiableList(unavailableProductIds) : Collections.emptyList();
    }

    public List<Long> getUnavailableProductIds() {
        return unavailableProductIds;
    }
}
