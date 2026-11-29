package com.shopverse.userservice.controller;

import com.shopverse.userservice.dto.UserAddressRequest;
import com.shopverse.userservice.dto.UserAddressResponse;
import com.shopverse.userservice.service.UserAddressService;
import com.shopverse.userservice.util.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;

/**
 * Authenticated customer address book endpoints scoped strictly to JWT principal identity.
 */
@RestController
@RequestMapping("/api/v1/users/me/addresses")
@Tag(name = "Customer Address Book", description = "Self-service saved shipping and billing address book endpoints")
public class UserAddressController {

    private final UserAddressService userAddressService;

    public UserAddressController(UserAddressService userAddressService) {
        this.userAddressService = userAddressService;
    }

    @GetMapping
    @Operation(summary = "List saved addresses", description = "Returns all saved addresses belonging to the authenticated customer")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Addresses retrieved successfully"),
            @ApiResponse(responseCode = "401", description = "Unauthorized", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ResponseEntity<List<UserAddressResponse>> listAddresses(@AuthenticationPrincipal Jwt jwt) {
        Long userId = SecurityUtils.extractUserId(jwt);
        return ResponseEntity.ok(userAddressService.listAddresses(userId));
    }

    @PostMapping
    @Operation(summary = "Create saved address", description = "Adds a new saved address to the authenticated customer's address book")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Address created successfully"),
            @ApiResponse(responseCode = "400", description = "Validation error", content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "401", description = "Unauthorized", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ResponseEntity<UserAddressResponse> createAddress(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody UserAddressRequest request) {
        Long userId = SecurityUtils.extractUserId(jwt);
        UserAddressResponse created = userAddressService.createAddress(userId, request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{addressId}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @GetMapping("/{addressId}")
    @Operation(summary = "Get saved address", description = "Fetches a single saved address owned by the authenticated customer")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Address found"),
            @ApiResponse(responseCode = "404", description = "Address not found", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ResponseEntity<UserAddressResponse> getAddress(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long addressId) {
        Long userId = SecurityUtils.extractUserId(jwt);
        return ResponseEntity.ok(userAddressService.getAddress(userId, addressId));
    }

    @PutMapping("/{addressId}")
    @Operation(summary = "Update saved address", description = "Updates an existing saved address owned by the authenticated customer")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Address updated successfully"),
            @ApiResponse(responseCode = "400", description = "Validation error", content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "Address not found", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ResponseEntity<UserAddressResponse> updateAddress(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long addressId,
            @Valid @RequestBody UserAddressRequest request) {
        Long userId = SecurityUtils.extractUserId(jwt);
        return ResponseEntity.ok(userAddressService.updateAddress(userId, addressId, request));
    }

    @PatchMapping("/{addressId}/default-shipping")
    @Operation(summary = "Set default shipping address", description = "Marks the address as default shipping and clears any previous default shipping address")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Default shipping address updated"),
            @ApiResponse(responseCode = "404", description = "Address not found", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ResponseEntity<UserAddressResponse> setDefaultShipping(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long addressId) {
        Long userId = SecurityUtils.extractUserId(jwt);
        return ResponseEntity.ok(userAddressService.setDefaultShipping(userId, addressId));
    }

    @PatchMapping("/{addressId}/default-billing")
    @Operation(summary = "Set default billing address", description = "Marks the address as default billing and clears any previous default billing address")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Default billing address updated"),
            @ApiResponse(responseCode = "404", description = "Address not found", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ResponseEntity<UserAddressResponse> setDefaultBilling(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long addressId) {
        Long userId = SecurityUtils.extractUserId(jwt);
        return ResponseEntity.ok(userAddressService.setDefaultBilling(userId, addressId));
    }

    @DeleteMapping("/{addressId}")
    @Operation(summary = "Delete saved address", description = "Deletes a saved address owned by the authenticated customer")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "204", description = "Address deleted"),
            @ApiResponse(responseCode = "404", description = "Address not found", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ResponseEntity<Void> deleteAddress(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long addressId) {
        Long userId = SecurityUtils.extractUserId(jwt);
        userAddressService.deleteAddress(userId, addressId);
        return ResponseEntity.noContent().build();
    }
}
