package com.shopverse.cartservice.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.cartservice.client.dto.OrderItemResponseDto;
import com.shopverse.cartservice.client.dto.OrderResponseDto;
import com.shopverse.cartservice.config.SecurityConfig;
import com.shopverse.cartservice.dto.CheckoutRequest;
import com.shopverse.cartservice.dto.ExpectedCartItemDto;
import com.shopverse.cartservice.exception.GlobalExceptionHandler;
import com.shopverse.cartservice.exception.OrderServiceException;
import com.shopverse.cartservice.service.CartService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(CartController.class)
@ActiveProfiles("test")
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class CartCheckoutPricingTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private CartService cartService;

    @Test
    @DisplayName("POST /api/v1/cart/checkout: Propagates RFC 7807 409 Conflict ProblemDetail when pricing conflict occurs in Order Service")
    void testCheckout_PropagatesPricingConflict409() throws Exception {
        String problemJson = """
                {
                  "type": "https://api.shopverse.com/errors/pricing-conflict",
                  "title": "Checkout Pricing Conflict",
                  "status": 409,
                  "detail": "Checkout pricing conflict detected [CHECKOUT_PRICE_CHANGED]: expected total 100.00 USD, actual total 120.00 USD with 1 changed item(s)",
                  "errorCode": "CHECKOUT_PRICE_CHANGED",
                  "expectedTotalAmount": 100.00,
                  "actualTotalAmount": 120.00,
                  "currency": "USD",
                  "changedItems": [
                    {
                      "productId": 101,
                      "productName": "Headphones",
                      "requestedQuantity": 1,
                      "expectedQuantity": 1,
                      "expectedUnitPrice": 100.00,
                      "actualUnitPrice": 120.00,
                      "expectedLineTotal": 100.00,
                      "actualLineTotal": 120.00,
                      "changeType": "PRICE_INCREASED"
                    }
                  ]
                }
                """;

        when(cartService.checkout(eq(42L), any(CheckoutRequest.class), anyString(), anyString()))
                .thenThrow(new OrderServiceException(HttpStatus.CONFLICT, problemJson));

        CheckoutRequest request = new CheckoutRequest(
                "123 Main St", "123 Main St",
                new BigDecimal("100.00"), "USD",
                List.of(new ExpectedCartItemDto(101L, 1, new BigDecimal("100.00")))
        );

        mockMvc.perform(post("/api/v1/cart/checkout")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("role", "USER")))
                        .header("Idempotency-Key", "cart-pricing-conflict-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errorCode").value("CHECKOUT_PRICE_CHANGED"))
                .andExpect(jsonPath("$.expectedTotalAmount").value(100.00))
                .andExpect(jsonPath("$.actualTotalAmount").value(120.00))
                .andExpect(jsonPath("$.changedItems[0].changeType").value("PRICE_INCREASED"));
    }

    @Test
    @DisplayName("POST /api/v1/cart/checkout: Duplicate product ID in expectedItems triggers 400 Bad Request")
    void testCheckout_DuplicateExpectedProductId_Returns400() throws Exception {
        String duplicateJson = """
                {
                  "shippingAddress": "123 Main St",
                  "billingAddress": "123 Main St",
                  "expectedTotalAmount": 100.00,
                  "expectedCurrency": "USD",
                  "expectedItems": [
                    { "productId": 101, "quantity": 1, "expectedUnitPrice": 50.00 },
                    { "productId": 101, "quantity": 1, "expectedUnitPrice": 50.00 }
                  ]
                }
                """;

        mockMvc.perform(post("/api/v1/cart/checkout")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("role", "USER")))
                        .header("Idempotency-Key", "cart-dup-item-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(duplicateJson))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("POST /api/v1/cart/checkout: Invalid expectedUnitPrice <= 0 triggers 400 Bad Request")
    void testCheckout_InvalidExpectedUnitPrice_Returns400() throws Exception {
        String invalidPriceJson = """
                {
                  "shippingAddress": "123 Main St",
                  "billingAddress": "123 Main St",
                  "expectedTotalAmount": 0.00,
                  "expectedCurrency": "USD",
                  "expectedItems": [
                    { "productId": 101, "quantity": 1, "expectedUnitPrice": -5.00 }
                  ]
                }
                """;

        mockMvc.perform(post("/api/v1/cart/checkout")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("role", "USER")))
                        .header("Idempotency-Key", "cart-invalid-price-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidPriceJson))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("POST /api/v1/cart/checkout: Successful checkout with matching expected pricing returns 201 Created")
    void testCheckout_MatchingExpectedPrice_Returns201() throws Exception {
        CheckoutRequest request = new CheckoutRequest(
                "123 Main St", "123 Main St",
                new BigDecimal("100.00"), "USD",
                List.of(new ExpectedCartItemDto(101L, 2, new BigDecimal("50.00")))
        );

        OrderResponseDto orderResponse = new OrderResponseDto(
                501L, "ORD-MATCH-2026", 42L, "user42@shopverse.com", "CONFIRMED",
                new BigDecimal("100.00"), "USD", "123 Main St", "123 Main St",
                LocalDateTime.now(), LocalDateTime.now(),
                List.of(new OrderItemResponseDto(1L, "res-101", 101L, "Widget", "SKU-WIDGET", new BigDecimal("50.00"), 2, new BigDecimal("100.00")))
        );

        when(cartService.checkout(eq(42L), any(CheckoutRequest.class), anyString(), anyString()))
                .thenReturn(orderResponse);

        mockMvc.perform(post("/api/v1/cart/checkout")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("role", "USER")))
                        .header("Idempotency-Key", "cart-match-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.orderNumber").value("ORD-MATCH-2026"))
                .andExpect(jsonPath("$.totalAmount").value(100.00));
    }

    @Test
    @DisplayName("POST /api/v1/cart/checkout: Missing expectedTotalAmount triggers 400 Bad Request")
    void testCheckout_MissingExpectedTotalAmount_Returns400() throws Exception {
        String missingTotalJson = """
                {
                  "shippingAddress": "123 Main St",
                  "billingAddress": "123 Main St",
                  "expectedCurrency": "USD",
                  "expectedItems": [
                    { "productId": 101, "quantity": 1, "expectedUnitPrice": 50.00 }
                  ]
                }
                """;

        mockMvc.perform(post("/api/v1/cart/checkout")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("role", "USER")))
                        .header("Idempotency-Key", "cart-missing-total-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(missingTotalJson))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("POST /api/v1/cart/checkout: Missing expectedCurrency triggers 400 Bad Request")
    void testCheckout_MissingExpectedCurrency_Returns400() throws Exception {
        String missingCurrencyJson = """
                {
                  "shippingAddress": "123 Main St",
                  "billingAddress": "123 Main St",
                  "expectedTotalAmount": 50.00,
                  "expectedItems": [
                    { "productId": 101, "quantity": 1, "expectedUnitPrice": 50.00 }
                  ]
                }
                """;

        mockMvc.perform(post("/api/v1/cart/checkout")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("role", "USER")))
                        .header("Idempotency-Key", "cart-missing-curr-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(missingCurrencyJson))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("POST /api/v1/cart/checkout: Empty expectedItems list triggers 400 Bad Request")
    void testCheckout_EmptyExpectedItems_Returns400() throws Exception {
        String emptyItemsJson = """
                {
                  "shippingAddress": "123 Main St",
                  "billingAddress": "123 Main St",
                  "expectedTotalAmount": 50.00,
                  "expectedCurrency": "USD",
                  "expectedItems": []
                }
                """;

        mockMvc.perform(post("/api/v1/cart/checkout")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("role", "USER")))
                        .header("Idempotency-Key", "cart-empty-items-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(emptyItemsJson))
                .andExpect(status().isBadRequest());
    }
}
