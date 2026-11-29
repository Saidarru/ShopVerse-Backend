package com.shopverse.cartservice.controller;

import com.shopverse.cartservice.client.dto.OrderResponseDto;
import com.shopverse.cartservice.dto.AddToCartRequest;
import com.shopverse.cartservice.dto.CartResponse;
import com.shopverse.cartservice.dto.CheckoutRequest;
import com.shopverse.cartservice.dto.UpdateCartItemRequest;
import com.shopverse.cartservice.service.CartService;
import com.shopverse.cartservice.util.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/cart")
@Validated
@Tag(name = "Shopping Cart", description = "Shopping cart lifecycle management, item operations, and checkout coordination APIs")
@SecurityRequirement(name = "bearerAuth")
public class CartController {

    private final CartService cartService;

    public CartController(CartService cartService) {
        this.cartService = cartService;
    }

    @GetMapping
    @Operation(summary = "Get current user's active cart", description = "Retrieves the authenticated user's active shopping cart with live catalogue product pricing and inventory details.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Cart retrieved successfully", content = @Content(schema = @Schema(implementation = CartResponse.class))),
            @ApiResponse(responseCode = "401", description = "Unauthorized - Valid JWT required", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ResponseEntity<CartResponse> getCart(@AuthenticationPrincipal Jwt jwt) {
        Long userId = SecurityUtils.extractUserId(jwt);
        return ResponseEntity.ok(cartService.getCart(userId));
    }

    @PostMapping("/items")
    @Operation(summary = "Add an item to the shopping cart", description = "Adds a product to the user's active cart. If the item already exists in the cart, updates its quantity.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Item added to cart successfully", content = @Content(schema = @Schema(implementation = CartResponse.class))),
            @ApiResponse(responseCode = "400", description = "Invalid quantity or inactive product", content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "401", description = "Unauthorized - Valid JWT required", content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "Product not found in catalogue", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ResponseEntity<CartResponse> addItemToCart(
            @Valid @RequestBody AddToCartRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        Long userId = SecurityUtils.extractUserId(jwt);
        CartResponse response = cartService.addItemToCart(userId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PutMapping("/items/{productId}")
    @Operation(summary = "Update item quantity in cart", description = "Updates the quantity of a specific product inside the user's active cart.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Quantity updated successfully", content = @Content(schema = @Schema(implementation = CartResponse.class))),
            @ApiResponse(responseCode = "400", description = "Invalid quantity or inactive product", content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "401", description = "Unauthorized - Valid JWT required", content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "Product or cart item not found", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ResponseEntity<CartResponse> updateItemQuantity(
            @Parameter(description = "Product primary key ID", example = "1")
            @PathVariable Long productId,
            @Valid @RequestBody UpdateCartItemRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        Long userId = SecurityUtils.extractUserId(jwt);
        CartResponse response = cartService.updateItemQuantity(userId, productId, request);
        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/items/{productId}")
    @Operation(summary = "Remove an item from cart", description = "Removes a product entirely from the user's active shopping cart.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Item removed successfully", content = @Content(schema = @Schema(implementation = CartResponse.class))),
            @ApiResponse(responseCode = "401", description = "Unauthorized - Valid JWT required", content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "Cart item not found in cart", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ResponseEntity<CartResponse> removeItemFromCart(
            @Parameter(description = "Product primary key ID", example = "1")
            @PathVariable Long productId,
            @AuthenticationPrincipal Jwt jwt) {
        Long userId = SecurityUtils.extractUserId(jwt);
        CartResponse response = cartService.removeItemFromCart(userId, productId);
        return ResponseEntity.ok(response);
    }

    @DeleteMapping
    @Operation(summary = "Clear the active cart", description = "Removes all items from the user's active shopping cart.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Cart cleared successfully", content = @Content(schema = @Schema(implementation = CartResponse.class))),
            @ApiResponse(responseCode = "401", description = "Unauthorized - Valid JWT required", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ResponseEntity<CartResponse> clearCart(@AuthenticationPrincipal Jwt jwt) {
        Long userId = SecurityUtils.extractUserId(jwt);
        CartResponse response = cartService.clearCart(userId);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/checkout")
    @Operation(summary = "Checkout active cart to create order", description = "Converts the user's active cart into a confirmed order via Order Service. On success, the cart transitions to CHECKED_OUT.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Order created and confirmed successfully", content = @Content(schema = @Schema(implementation = OrderResponseDto.class))),
            @ApiResponse(responseCode = "400", description = "Empty cart or validation error", content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "401", description = "Unauthorized - Valid JWT required", content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "Inventory reservation failure or idempotency conflict", content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "500", description = "Order placement failure or downstream service error", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ResponseEntity<OrderResponseDto> checkout(
            @Parameter(description = "Optional client idempotency key to prevent duplicate checkout attempts", example = "idem-checkout-uuid")
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CheckoutRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        Long userId = SecurityUtils.extractUserId(jwt);
        String jwtToken = jwt.getTokenValue();
        OrderResponseDto response = cartService.checkout(userId, request, idempotencyKey, jwtToken);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }
}

