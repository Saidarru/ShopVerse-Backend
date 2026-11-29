package com.shopverse.cartservice.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.cartservice.client.dto.OrderAddressSnapshotDto;
import com.shopverse.cartservice.client.dto.OrderResponseDto;
import com.shopverse.cartservice.config.SecurityConfig;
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
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(CartController.class)
@ActiveProfiles("test")
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class CartSavedAddressControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private CartService cartService;

    @Test
    @DisplayName("POST /api/v1/cart/checkout accepts saved shippingAddressId without inline shippingAddress")
    void acceptsSavedAddressIdWithoutInlineText() throws Exception {
        OrderAddressSnapshotDto snap = new OrderAddressSnapshotDto(
                101L, "HOME", "Jane Doe", "+15550102000",
                "742 Evergreen Terrace", null, "Springfield", "OR", "97477", "US",
                "Jane Doe, 742 Evergreen Terrace, Springfield, OR 97477, US (+15550102000)"
        );
        OrderResponseDto resp = new OrderResponseDto(
                10L, "ORD-ADDR-1", 42L, "jane@shopverse.com", "CONFIRMED",
                new BigDecimal("100.00"), "USD", snap.formattedAddress(), snap.formattedAddress(),
                LocalDateTime.now(), LocalDateTime.now(), List.of(), null, null, 101L, 101L, snap, snap
        );

        when(cartService.checkout(eq(42L), any(), eq("idem-cart-saved"), any())).thenReturn(resp);

        String json = """
                {
                  "expectedTotalAmount": 100.00,
                  "expectedCurrency": "USD",
                  "expectedItems": [{"productId": 1, "quantity": 1, "expectedUnitPrice": 100.00}],
                  "shippingAddressId": 101
                }
                """;

        mockMvc.perform(post("/api/v1/cart/checkout")
                        .with(jwt().jwt(j -> j.subject("42").claim("email", "jane@shopverse.com"))
                                .authorities(new SimpleGrantedAuthority("ROLE_USER")))
                        .header("Idempotency-Key", "idem-cart-saved")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.shippingAddressId").value(101))
                .andExpect(jsonPath("$.shippingAddressSnapshot.line1").value("742 Evergreen Terrace"));
    }

    @Test
    @DisplayName("POST /api/v1/cart/checkout rejects missing both shippingAddressId and shippingAddress with 400")
    void rejectsMissingShippingAddressAndId() throws Exception {
        String invalidJson = """
                {
                  "expectedTotalAmount": 100.00,
                  "expectedCurrency": "USD",
                  "expectedItems": [{"productId": 1, "quantity": 1, "expectedUnitPrice": 100.00}]
                }
                """;

        mockMvc.perform(post("/api/v1/cart/checkout")
                        .with(jwt().jwt(j -> j.subject("42").claim("email", "jane@shopverse.com"))
                                .authorities(new SimpleGrantedAuthority("ROLE_USER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidJson))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    @DisplayName("POST /api/v1/cart/checkout propagates downstream 404 address error ProblemDetail cleanly")
    void propagatesDownstream404ProblemDetail() throws Exception {
        String problemJson = """
                {
                  "type": "https://api.shopverse.com/errors/address-not-found",
                  "title": "Address Not Found",
                  "status": 404,
                  "detail": "Saved address not found with ID: 999",
                  "addressId": 999
                }
                """;
        when(cartService.checkout(eq(42L), any(), any(), any()))
                .thenThrow(new OrderServiceException(HttpStatus.NOT_FOUND, problemJson));

        String json = """
                {
                  "expectedTotalAmount": 100.00,
                  "expectedCurrency": "USD",
                  "expectedItems": [{"productId": 1, "quantity": 1, "expectedUnitPrice": 100.00}],
                  "shippingAddressId": 999
                }
                """;

        mockMvc.perform(post("/api/v1/cart/checkout")
                        .with(jwt().jwt(j -> j.subject("42").claim("email", "jane@shopverse.com"))
                                .authorities(new SimpleGrantedAuthority("ROLE_USER")))
                        .header("Idempotency-Key", "idem-cart-404")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Address Not Found"))
                .andExpect(jsonPath("$.addressId").value(999));
    }
}
