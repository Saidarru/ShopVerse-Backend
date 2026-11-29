package com.shopverse.orderservice.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.orderservice.config.SecurityConfig;
import com.shopverse.orderservice.dto.CreateOrderRequest;
import com.shopverse.orderservice.dto.ExpectedOrderItemRequest;
import com.shopverse.orderservice.dto.OrderItemRequest;
import com.shopverse.orderservice.dto.PricingItemDiff;
import com.shopverse.orderservice.exception.GlobalExceptionHandler;
import com.shopverse.orderservice.exception.PricingConflictException;
import com.shopverse.orderservice.service.OrderService;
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
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(OrderController.class)
@ActiveProfiles("test")
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class OrderPriceValidationWebMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private OrderService orderService;

    @Test
    @DisplayName("POST /api/v1/orders: Returns RFC 7807 409 Conflict when PricingConflictException is thrown")
    void testCreateOrder_PricingConflict_Returns409WithProblemDetail() throws Exception {
        List<PricingItemDiff> diffs = List.of(
                new PricingItemDiff(
                        101L,
                        "Noise Cancelling Headphones",
                        1,
                        1,
                        new BigDecimal("100.00"),
                        new BigDecimal("120.00"),
                        new BigDecimal("100.00"),
                        new BigDecimal("120.00"),
                        "PRICE_INCREASED"
                )
        );

        when(orderService.createOrder(anyLong(), anyString(), anyString(), any(CreateOrderRequest.class)))
                .thenThrow(new PricingConflictException(
                        "CHECKOUT_PRICE_CHANGED",
                        new BigDecimal("100.00"),
                        new BigDecimal("120.00"),
                        "USD",
                        diffs
                ));

        CreateOrderRequest request = new CreateOrderRequest(
                List.of(new OrderItemRequest(101L, 1)),
                "123 Main St", "123 Main St",
                new BigDecimal("100.00"), "USD",
                List.of(new ExpectedOrderItemRequest(101L, 1, new BigDecimal("100.00")))
        );

        mockMvc.perform(post("/api/v1/orders")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("email", "buyer@example.com").claim("role", "USER")))
                        .header("Idempotency-Key", "idem-conflict-test-01")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Checkout Pricing Conflict"))
                .andExpect(jsonPath("$.type").value("https://api.shopverse.com/errors/pricing-conflict"))
                .andExpect(jsonPath("$.errorCode").value("CHECKOUT_PRICE_CHANGED"))
                .andExpect(jsonPath("$.expectedTotalAmount").value(100.00))
                .andExpect(jsonPath("$.actualTotalAmount").value(120.00))
                .andExpect(jsonPath("$.currency").value("USD"))
                .andExpect(jsonPath("$.changedItems[0].productId").value(101))
                .andExpect(jsonPath("$.changedItems[0].productName").value("Noise Cancelling Headphones"))
                .andExpect(jsonPath("$.changedItems[0].changeType").value("PRICE_INCREASED"))
                .andExpect(jsonPath("$.changedItems[0].expectedUnitPrice").value(100.00))
                .andExpect(jsonPath("$.changedItems[0].actualUnitPrice").value(120.00));
    }

    @Test
    @DisplayName("POST /api/v1/orders: Zero or negative expected unit price fails Bean validation with 400 Bad Request")
    void testCreateOrder_InvalidExpectedUnitPrice_Returns400() throws Exception {
        String invalidJson = """
                {
                  "items": [
                    { "productId": 1, "quantity": 1 }
                  ],
                  "shippingAddress": "123 Main St",
                  "expectedTotalAmount": 100.00,
                  "expectedCurrency": "USD",
                  "expectedItems": [
                    { "productId": 1, "quantity": 1, "expectedUnitPrice": 0.00 }
                  ]
                }
                """;

        mockMvc.perform(post("/api/v1/orders")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("email", "buyer@example.com").claim("role", "USER")))
                        .header("Idempotency-Key", "idem-invalid-price-01")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidJson))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Bad Request"))
                .andExpect(jsonPath("$.errors['expectedItems[0].expectedUnitPrice']").exists());
    }

    @Test
    @DisplayName("POST /api/v1/orders: Duplicate product ID in expectedItems triggers 400 Bad Request")
    void testCreateOrder_DuplicateExpectedProductId_Returns400() throws Exception {
        String duplicateJson = """
                {
                  "items": [
                    { "productId": 1, "quantity": 2 }
                  ],
                  "shippingAddress": "123 Main St",
                  "expectedTotalAmount": 100.00,
                  "expectedCurrency": "USD",
                  "expectedItems": [
                    { "productId": 1, "quantity": 1, "expectedUnitPrice": 50.00 },
                    { "productId": 1, "quantity": 1, "expectedUnitPrice": 50.00 }
                  ]
                }
                """;

        mockMvc.perform(post("/api/v1/orders")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("email", "buyer@example.com").claim("role", "USER")))
                        .header("Idempotency-Key", "idem-dup-price-01")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(duplicateJson))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("POST /api/v1/orders: Missing expectedTotalAmount triggers 400 Bad Request")
    void testCreateOrder_MissingExpectedTotalAmount_Returns400() throws Exception {
        String missingTotalJson = """
                {
                  "items": [
                    { "productId": 1, "quantity": 1 }
                  ],
                  "shippingAddress": "123 Main St",
                  "expectedCurrency": "USD",
                  "expectedItems": [
                    { "productId": 1, "quantity": 1, "expectedUnitPrice": 50.00 }
                  ]
                }
                """;

        mockMvc.perform(post("/api/v1/orders")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("email", "buyer@example.com").claim("role", "USER")))
                        .header("Idempotency-Key", "idem-missing-total-01")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(missingTotalJson))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("POST /api/v1/orders: Missing expectedCurrency triggers 400 Bad Request")
    void testCreateOrder_MissingExpectedCurrency_Returns400() throws Exception {
        String missingCurrJson = """
                {
                  "items": [
                    { "productId": 1, "quantity": 1 }
                  ],
                  "shippingAddress": "123 Main St",
                  "expectedTotalAmount": 50.00,
                  "expectedItems": [
                    { "productId": 1, "quantity": 1, "expectedUnitPrice": 50.00 }
                  ]
                }
                """;

        mockMvc.perform(post("/api/v1/orders")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("email", "buyer@example.com").claim("role", "USER")))
                        .header("Idempotency-Key", "idem-missing-curr-01")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(missingCurrJson))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("POST /api/v1/orders: Empty expectedItems list triggers 400 Bad Request")
    void testCreateOrder_EmptyExpectedItems_Returns400() throws Exception {
        String emptyItemsJson = """
                {
                  "items": [
                    { "productId": 1, "quantity": 1 }
                  ],
                  "shippingAddress": "123 Main St",
                  "expectedTotalAmount": 50.00,
                  "expectedCurrency": "USD",
                  "expectedItems": []
                }
                """;

        mockMvc.perform(post("/api/v1/orders")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("email", "buyer@example.com").claim("role", "USER")))
                        .header("Idempotency-Key", "idem-empty-expected-01")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(emptyItemsJson))
                .andExpect(status().isBadRequest());
    }
}
