package com.shopverse.cartservice.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.cartservice.client.dto.OrderItemResponseDto;
import com.shopverse.cartservice.client.dto.OrderResponseDto;
import com.shopverse.cartservice.config.SecurityConfig;
import com.shopverse.cartservice.dto.AddToCartRequest;
import com.shopverse.cartservice.dto.CartItemResponse;
import com.shopverse.cartservice.dto.CartResponse;
import com.shopverse.cartservice.dto.CheckoutRequest;
import com.shopverse.cartservice.dto.ExpectedCartItemDto;
import com.shopverse.cartservice.dto.UpdateCartItemRequest;
import com.shopverse.cartservice.entity.CartStatus;
import com.shopverse.cartservice.exception.CartUnavailableItemsException;
import com.shopverse.cartservice.exception.GlobalExceptionHandler;
import com.shopverse.cartservice.exception.InsufficientStockException;
import com.shopverse.cartservice.service.CartService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(CartController.class)
@ActiveProfiles("test")
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class CartControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private CartService cartService;

    private CartResponse sampleCartResponse(Long userId) {
        CartItemResponse item = new CartItemResponse(
                1L, 100L, "Gaming Monitor", "TECH-MON-01",
                new BigDecimal("299.99"), 1, new BigDecimal("299.99"), 10, "ACTIVE"
        );
        return new CartResponse(
                1L, userId, CartStatus.ACTIVE, List.of(item),
                new BigDecimal("299.99"), 1, LocalDateTime.now(), LocalDateTime.now()
        );
    }

    @Test
    @DisplayName("GET /api/v1/cart: Rejects unauthenticated request with 401 Unauthorized")
    void testGetCart_Unauthenticated() throws Exception {
        mockMvc.perform(get("/api/v1/cart"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("GET /api/v1/cart: Authenticated user retrieves cart with 200 OK")
    void testGetCart_Success() throws Exception {
        when(cartService.getCart(42L)).thenReturn(sampleCartResponse(42L));

        mockMvc.perform(get("/api/v1/cart")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("role", "USER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(42))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.items[0].productName").value("Gaming Monitor"))
                .andExpect(jsonPath("$.items[0].unitPrice").value(299.99))
                .andExpect(jsonPath("$.items[0].lineTotal").value(299.99))
                .andExpect(jsonPath("$.items[0].subtotal").doesNotExist())
                .andExpect(jsonPath("$.subtotal").value(299.99));
    }

    @Test
    @DisplayName("GET /api/v1/cart: Unavailable item returns available=false with null unitPrice and lineTotal")
    void testGetCart_UnavailableItem_HasNullPrices() throws Exception {
        CartItemResponse unavailableItem = new CartItemResponse(
                2L, 200L, "Outdated Item", "SKU-OUT",
                null, 1, null, 0, "INACTIVE", false, "Product is currently inactive"
        );
        CartResponse cartResponse = new CartResponse(
                1L, 42L, CartStatus.ACTIVE, List.of(unavailableItem),
                BigDecimal.ZERO, 0, LocalDateTime.now(), LocalDateTime.now()
        );
        when(cartService.getCart(42L)).thenReturn(cartResponse);

        mockMvc.perform(get("/api/v1/cart")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("role", "USER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].productId").value(200))
                .andExpect(jsonPath("$.items[0].available").value(false))
                .andExpect(jsonPath("$.items[0].unavailableReason").value("Product is currently inactive"))
                .andExpect(jsonPath("$.items[0].unitPrice").doesNotExist())
                .andExpect(jsonPath("$.items[0].lineTotal").doesNotExist())
                .andExpect(jsonPath("$.items[0].subtotal").doesNotExist())
                .andExpect(jsonPath("$.subtotal").value(0));
    }

    @Test
    @DisplayName("POST /api/v1/cart/items: Add item returns 201 Created")
    void testAddItem_Success() throws Exception {
        AddToCartRequest request = new AddToCartRequest(100L, 1);
        when(cartService.addItemToCart(eq(42L), any(AddToCartRequest.class))).thenReturn(sampleCartResponse(42L));

        mockMvc.perform(post("/api/v1/cart/items")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("role", "USER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.items[0].productId").value(100));
    }

    @Test
    @DisplayName("POST /api/v1/cart/items: Invalid quantity (zero) rejected with 400 Bad Request")
    void testAddItem_InvalidQuantityRejected() throws Exception {
        AddToCartRequest invalid = new AddToCartRequest(100L, 0);

        mockMvc.perform(post("/api/v1/cart/items")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("role", "USER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalid)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.quantity").exists());
    }

    @Test
    @DisplayName("POST /api/v1/cart/items: Insufficient stock rejected with 409 Conflict ProblemDetail")
    void testAddItem_InsufficientStock_Returns409Conflict() throws Exception {
        AddToCartRequest request = new AddToCartRequest(100L, 10);
        when(cartService.addItemToCart(eq(42L), any(AddToCartRequest.class)))
                .thenThrow(new InsufficientStockException(100L, 10, 2));

        mockMvc.perform(post("/api/v1/cart/items")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("role", "USER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Insufficient Stock"))
                .andExpect(jsonPath("$.productId").value(100))
                .andExpect(jsonPath("$.requestedQuantity").value(10))
                .andExpect(jsonPath("$.availableStock").value(2));
    }

    @Test
    @DisplayName("PUT /api/v1/cart/items/{productId}: Insufficient stock rejected with 409 Conflict ProblemDetail")
    void testUpdateItemQuantity_InsufficientStock_Returns409Conflict() throws Exception {
        UpdateCartItemRequest request = new UpdateCartItemRequest(15);
        when(cartService.updateItemQuantity(eq(42L), eq(100L), any(UpdateCartItemRequest.class)))
                .thenThrow(new InsufficientStockException(100L, 15, 5));

        mockMvc.perform(put("/api/v1/cart/items/100")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("role", "USER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Insufficient Stock"))
                .andExpect(jsonPath("$.productId").value(100))
                .andExpect(jsonPath("$.requestedQuantity").value(15))
                .andExpect(jsonPath("$.availableStock").value(5));
    }

    @Test
    @DisplayName("PUT /api/v1/cart/items/{productId}: Update quantity returns 200 OK")
    void testUpdateItemQuantity_Success() throws Exception {
        UpdateCartItemRequest request = new UpdateCartItemRequest(3);
        when(cartService.updateItemQuantity(eq(42L), eq(100L), any(UpdateCartItemRequest.class)))
                .thenReturn(sampleCartResponse(42L));

        mockMvc.perform(put("/api/v1/cart/items/100")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("role", "USER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("DELETE /api/v1/cart/items/{productId}: Remove item returns 200 OK")
    void testRemoveItem_Success() throws Exception {
        when(cartService.removeItemFromCart(42L, 100L)).thenReturn(sampleCartResponse(42L));

        mockMvc.perform(delete("/api/v1/cart/items/100")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("role", "USER"))))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("DELETE /api/v1/cart: Clear cart returns 200 OK")
    void testClearCart_Success() throws Exception {
        CartResponse emptyCart = new CartResponse(1L, 42L, CartStatus.ACTIVE, List.of(), BigDecimal.ZERO, 0, LocalDateTime.now(), LocalDateTime.now());
        when(cartService.clearCart(42L)).thenReturn(emptyCart);

        mockMvc.perform(delete("/api/v1/cart")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("role", "USER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());
    }

    @Test
    @DisplayName("POST /api/v1/cart/checkout: Checkout returns 201 Created with order response")
    void testCheckout_Success() throws Exception {
        CheckoutRequest request = new CheckoutRequest(
                "742 Evergreen Terrace", "742 Evergreen Terrace",
                new BigDecimal("299.99"), "USD",
                List.of(new ExpectedCartItemDto(100L, 1, new BigDecimal("299.99")))
        );
        OrderResponseDto orderResponse = new OrderResponseDto(
                500L, "ORD-20261031-XYZ", 42L, "user42@shopverse.com", "CONFIRMED",
                new BigDecimal("299.99"), "USD", "742 Evergreen Terrace", "742 Evergreen Terrace",
                LocalDateTime.now(), LocalDateTime.now(),
                List.of(new OrderItemResponseDto(1L, "res-1", 100L, "Gaming Monitor", "TECH-MON-01", new BigDecimal("299.99"), 1, new BigDecimal("299.99")))
        );

        when(cartService.checkout(eq(42L), any(CheckoutRequest.class), eq("idem-checkout-1"), anyString()))
                .thenReturn(orderResponse);

        mockMvc.perform(post("/api/v1/cart/checkout")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("role", "USER")))
                        .header("Idempotency-Key", "idem-checkout-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.orderNumber").value("ORD-20261031-XYZ"))
                .andExpect(jsonPath("$.totalAmount").value(299.99));
    }

    @Test
    @DisplayName("POST /api/v1/cart/checkout: Blocked with 409 Conflict when cart contains unavailable items")
    void testCheckout_UnavailableItems_Returns409Conflict() throws Exception {
        CheckoutRequest request = new CheckoutRequest(
                "742 Evergreen Terrace", "742 Evergreen Terrace",
                new BigDecimal("299.99"), "USD",
                List.of(new ExpectedCartItemDto(200L, 1, new BigDecimal("299.99")))
        );
        when(cartService.checkout(eq(42L), any(CheckoutRequest.class), anyString(), anyString()))
                .thenThrow(new CartUnavailableItemsException(List.of(200L)));

        mockMvc.perform(post("/api/v1/cart/checkout")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("role", "USER")))
                        .header("Idempotency-Key", "idem-fail-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Cart Contains Unavailable Items"))
                .andExpect(jsonPath("$.unavailableProductIds[0]").value(200));
    }
}

