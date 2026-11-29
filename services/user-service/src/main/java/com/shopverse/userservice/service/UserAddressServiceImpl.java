package com.shopverse.userservice.service;

import com.shopverse.userservice.dto.InternalUserAddressResponse;
import com.shopverse.userservice.dto.UserAddressRequest;
import com.shopverse.userservice.dto.UserAddressResponse;
import com.shopverse.userservice.entity.User;
import com.shopverse.userservice.entity.UserAddress;
import com.shopverse.userservice.exception.ResourceNotFoundException;
import com.shopverse.userservice.repository.UserAddressRepository;
import com.shopverse.userservice.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Transactional implementation of customer saved address management.
 * Enforces strict JWT-derived user ownership and atomic default shipping/billing uniqueness.
 */
@Service
public class UserAddressServiceImpl implements UserAddressService {

    private static final Logger log = LoggerFactory.getLogger(UserAddressServiceImpl.class);

    private final UserAddressRepository addressRepository;
    private final UserRepository userRepository;

    public UserAddressServiceImpl(UserAddressRepository addressRepository, UserRepository userRepository) {
        this.addressRepository = addressRepository;
        this.userRepository = userRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public List<UserAddressResponse> listAddresses(Long userId) {
        if (!userRepository.existsById(userId)) {
            throw new ResourceNotFoundException("User not found with ID: " + userId);
        }
        return addressRepository.findByUserIdOrderByDefaultShippingDescDefaultBillingDescUpdatedAtDescIdDesc(userId)
                .stream()
                .map(UserAddressResponse::fromEntity)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public UserAddressResponse getAddress(Long userId, Long addressId) {
        UserAddress address = addressRepository.findByIdAndUserId(addressId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Address not found with ID: " + addressId));
        return UserAddressResponse.fromEntity(address);
    }

    @Override
    @Transactional
    public UserAddressResponse createAddress(Long userId, UserAddressRequest request) {
        userRepository.findByIdWithLock(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with ID: " + userId));

        boolean setDefaultShipping = Boolean.TRUE.equals(request.defaultShipping());
        boolean setDefaultBilling = Boolean.TRUE.equals(request.defaultBilling());

        if (setDefaultShipping) {
            addressRepository.clearDefaultShippingForUser(userId);
        }
        if (setDefaultBilling) {
            addressRepository.clearDefaultBillingForUser(userId);
        }

        // Re-acquire managed reference after any modifying clearAutomatically queries
        User managedUser = userRepository.getReferenceById(userId);
        UserAddress address = UserAddress.create(
                managedUser,
                request.toLabelEnum(),
                request.recipientName(),
                request.phone(),
                request.line1(),
                request.line2(),
                request.city(),
                request.state(),
                request.postalCode(),
                request.countryCode(),
                setDefaultShipping,
                setDefaultBilling
        );

        UserAddress saved = addressRepository.saveAndFlush(address);
        log.info("Created saved address: userId={}, addressId={}, label={}, defaultShipping={}, defaultBilling={}",
                userId, saved.getId(), saved.getLabel(), saved.isDefaultShipping(), saved.isDefaultBilling());
        return UserAddressResponse.fromEntity(saved);
    }

    @Override
    @Transactional
    public UserAddressResponse updateAddress(Long userId, Long addressId, UserAddressRequest request) {
        userRepository.findByIdWithLock(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with ID: " + userId));

        addressRepository.findByIdAndUserId(addressId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Address not found with ID: " + addressId));

        boolean setDefaultShipping = Boolean.TRUE.equals(request.defaultShipping());
        boolean setDefaultBilling = Boolean.TRUE.equals(request.defaultBilling());

        if (setDefaultShipping) {
            addressRepository.clearDefaultShippingForUser(userId);
        }
        if (setDefaultBilling) {
            addressRepository.clearDefaultBillingForUser(userId);
        }

        // Reload managed entity cleanly after clearAutomatically update statements
        UserAddress target = addressRepository.findByIdAndUserId(addressId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Address not found with ID: " + addressId));

        target.updateDetails(
                request.toLabelEnum(),
                request.recipientName(),
                request.phone(),
                request.line1(),
                request.line2(),
                request.city(),
                request.state(),
                request.postalCode(),
                request.countryCode(),
                setDefaultShipping,
                setDefaultBilling
        );

        UserAddress saved = addressRepository.saveAndFlush(target);
        log.info("Updated saved address: userId={}, addressId={}, label={}, defaultShipping={}, defaultBilling={}",
                userId, saved.getId(), saved.getLabel(), saved.isDefaultShipping(), saved.isDefaultBilling());
        return UserAddressResponse.fromEntity(saved);
    }

    @Override
    @Transactional
    public UserAddressResponse setDefaultShipping(Long userId, Long addressId) {
        userRepository.findByIdWithLock(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with ID: " + userId));

        addressRepository.findByIdAndUserId(addressId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Address not found with ID: " + addressId));

        addressRepository.clearDefaultShippingForUser(userId);

        UserAddress target = addressRepository.findByIdAndUserId(addressId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Address not found with ID: " + addressId));
        target.setDefaultShipping(true);

        UserAddress saved = addressRepository.saveAndFlush(target);
        log.info("Set default shipping address: userId={}, addressId={}", userId, saved.getId());
        return UserAddressResponse.fromEntity(saved);
    }

    @Override
    @Transactional
    public UserAddressResponse setDefaultBilling(Long userId, Long addressId) {
        userRepository.findByIdWithLock(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with ID: " + userId));

        addressRepository.findByIdAndUserId(addressId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Address not found with ID: " + addressId));

        addressRepository.clearDefaultBillingForUser(userId);

        UserAddress target = addressRepository.findByIdAndUserId(addressId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Address not found with ID: " + addressId));
        target.setDefaultBilling(true);

        UserAddress saved = addressRepository.saveAndFlush(target);
        log.info("Set default billing address: userId={}, addressId={}", userId, saved.getId());
        return UserAddressResponse.fromEntity(saved);
    }

    @Override
    @Transactional
    public void deleteAddress(Long userId, Long addressId) {
        userRepository.findByIdWithLock(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with ID: " + userId));

        UserAddress existing = addressRepository.findByIdAndUserId(addressId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Address not found with ID: " + addressId));

        boolean wasDefaultShipping = existing.isDefaultShipping();
        boolean wasDefaultBilling = existing.isDefaultBilling();

        addressRepository.delete(existing);
        addressRepository.flush();

        log.info("Deleted saved address: userId={}, addressId={}, wasDefaultShipping={}, wasDefaultBilling={}",
                userId, addressId, wasDefaultShipping, wasDefaultBilling);
    }

    @Override
    @Transactional(readOnly = true)
    public InternalUserAddressResponse getAddressForInternalCheckout(Long userId, Long addressId) {
        UserAddress address = addressRepository.findByIdAndUserId(addressId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Address not found with ID: " + addressId));
        return InternalUserAddressResponse.fromEntity(address);
    }
}
