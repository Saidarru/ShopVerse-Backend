package com.shopverse.userservice.service;

import com.shopverse.userservice.dto.InternalUserAddressResponse;
import com.shopverse.userservice.dto.UserAddressRequest;
import com.shopverse.userservice.dto.UserAddressResponse;

import java.util.List;

/**
 * Service interface for managing customer saved address book entries and internal checkout resolution.
 */
public interface UserAddressService {

    List<UserAddressResponse> listAddresses(Long userId);

    UserAddressResponse getAddress(Long userId, Long addressId);

    UserAddressResponse createAddress(Long userId, UserAddressRequest request);

    UserAddressResponse updateAddress(Long userId, Long addressId, UserAddressRequest request);

    UserAddressResponse setDefaultShipping(Long userId, Long addressId);

    UserAddressResponse setDefaultBilling(Long userId, Long addressId);

    void deleteAddress(Long userId, Long addressId);

    InternalUserAddressResponse getAddressForInternalCheckout(Long userId, Long addressId);
}
