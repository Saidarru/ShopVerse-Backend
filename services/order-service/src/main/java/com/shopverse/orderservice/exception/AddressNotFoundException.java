package com.shopverse.orderservice.exception;

/**
 * Thrown when a referenced saved address does not exist or is not owned by the authenticated customer.
 */
public class AddressNotFoundException extends RuntimeException {

    private final Long addressId;

    public AddressNotFoundException(Long addressId, String message) {
        super(message);
        this.addressId = addressId;
    }

    public Long getAddressId() {
        return addressId;
    }
}
