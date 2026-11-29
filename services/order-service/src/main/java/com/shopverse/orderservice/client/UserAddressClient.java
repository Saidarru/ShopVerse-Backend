package com.shopverse.orderservice.client;

import com.shopverse.orderservice.client.dto.InternalUserAddressDto;

/**
 * Internal HTTP client for resolving saved customer addresses from User Service during checkout.
 */
public interface UserAddressClient {

    /**
     * Resolves and verifies ownership of a saved address for a customer.
     *
     * @param userId    authenticated customer ID
     * @param addressId saved address ID
     * @return verified address snapshot DTO
     */
    InternalUserAddressDto resolveUserAddress(Long userId, Long addressId);
}
