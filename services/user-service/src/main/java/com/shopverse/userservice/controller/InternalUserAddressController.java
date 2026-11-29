package com.shopverse.userservice.controller;

import com.shopverse.userservice.config.InternalKeySecurityValidator;
import com.shopverse.userservice.dto.InternalUserAddressResponse;
import com.shopverse.userservice.service.UserAddressService;
import io.swagger.v3.oas.annotations.Hidden;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Internal service-to-service endpoint used by Order Service during checkout address resolution.
 */
@RestController
@RequestMapping("/api/v1/internal/users/{userId}/addresses")
@Hidden
public class InternalUserAddressController {

    private final UserAddressService userAddressService;
    private final InternalKeySecurityValidator keySecurityValidator;

    public InternalUserAddressController(
            UserAddressService userAddressService,
            InternalKeySecurityValidator keySecurityValidator) {
        this.userAddressService = userAddressService;
        this.keySecurityValidator = keySecurityValidator;
    }

    @GetMapping("/{addressId}")
    public ResponseEntity<InternalUserAddressResponse> getAddressForCheckout(
            @RequestHeader(value = "X-Internal-Service-Key", required = false) String internalServiceKey,
            @PathVariable Long userId,
            @PathVariable Long addressId) {
        keySecurityValidator.validateInternalKey(internalServiceKey);
        return ResponseEntity.ok(userAddressService.getAddressForInternalCheckout(userId, addressId));
    }
}
