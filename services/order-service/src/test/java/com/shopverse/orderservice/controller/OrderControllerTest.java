package com.shopverse.orderservice.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.orderservice.config.SecurityConfig;
import com.shopverse.orderservice.dto.CancelOrderRequest;
import com.shopverse.orderservice.dto.CreateOrderRequest;
import com.shopverse.orderservice.dto.ExpectedOrderItemRequest;
import com.shopverse.orderservice.dto.OrderItemRequest;
import com.shopverse.orderservice.dto.OrderItemResponse;
import com.shopverse.orderservice.dto.OrderResponse;
import com.shopverse.orderservice.dto.PagedResponse;
import com.shopverse.orderservice.entity.OrderStatus;
import com.shopverse.orderservice.exception.GlobalExceptionHandler;
import com.shopverse.orderservice.exception.InventoryAllocationException;
import com.shopverse.orderservice.exception.OrderAccessDeniedException;
import com.shopverse.orderservice.exception.OrderNotFoundException;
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
import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(OrderController.class)
@ActiveProfiles("test")
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class OrderControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private OrderService orderService;

    private OrderResponse sampleOrderResponse(String orderNumber, Long userId, OrderStatus status) {
        return new OrderResponse(
                1L,
                orderNumber,
                userId,
                "buyer@example.com",
                status,
                new BigDecimal("100.00"),
                "USD",
                "123 Street",
                "123 Street",
                LocalDateTime.now(),
                LocalDateTime.now(),
                List.of(new OrderItemResponse(1L, 10L, "Gadget", "SKU-GADGET", new BigDecimal("50.00"), 2, new BigDecimal("100.00"), "RES-1"))
        );
    }

    @Test
    @DisplayName("POST /api/v1/orders: Missing Idempotency-Key header returns 400 Bad Request")
    void testCreateOrder_MissingIdempotencyHeader() throws Exception {
        CreateOrderRequest request = new CreateOrderRequest(
                List.of(new OrderItemRequest(1L, 1)),
                "123 Main St", null,
                new BigDecimal("50.00"), "USD",
                List.of(new ExpectedOrderItemRequest(1L, 1, new BigDecimal("50.00")))
        );

        mockMvc.perform(post("/api/v1/orders")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("email", "buyer@example.com").claim("role", "USER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Idempotency-Key header is required"));
    }

    @Test
    @DisplayName("POST /api/v1/orders: Empty items list fails validation with 400 Bad Request")
    void testCreateOrder_ValidationFailure_EmptyItems() throws Exception {
        CreateOrderRequest request = new CreateOrderRequest(
                List.of(),
                "123 Main St", null,
                new BigDecimal("50.00"), "USD",
                List.of(new ExpectedOrderItemRequest(1L, 1, new BigDecimal("50.00")))
        );

        mockMvc.perform(post("/api/v1/orders")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("email", "buyer@example.com").claim("role", "USER")))
                        .header("Idempotency-Key", "idem-uuid-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Bad Request"))
                .andExpect(jsonPath("$.errors.items").exists());
    }

    @Test
    @DisplayName("POST /api/v1/orders: Valid request returns 201 Created and order payload")
    void testCreateOrder_Success() throws Exception {
        CreateOrderRequest request = new CreateOrderRequest(
                List.of(new OrderItemRequest(1L, 2)),
                "123 Main St", null,
                new BigDecimal("100.00"), "USD",
                List.of(new ExpectedOrderItemRequest(1L, 2, new BigDecimal("50.00")))
        );

        OrderResponse expected = sampleOrderResponse("ORD-20261026-001", 42L, OrderStatus.PENDING_PAYMENT);

        when(orderService.createOrder(eq(42L), eq("buyer@example.com"), eq("idem-uuid-001"), any(CreateOrderRequest.class)))
                .thenReturn(expected);

        mockMvc.perform(post("/api/v1/orders")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("email", "buyer@example.com").claim("role", "USER")))
                        .header("Idempotency-Key", "idem-uuid-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.orderNumber").value("ORD-20261026-001"))
                .andExpect(jsonPath("$.totalAmount").value(100.00))
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.items[0].productName").value("Gadget"));
    }

    @Test
    @DisplayName("POST /api/v1/orders: Insufficient stock returns 409 Conflict with ProblemDetail")
    void testCreateOrder_InsufficientStock_Returns409() throws Exception {
        CreateOrderRequest request = new CreateOrderRequest(
                List.of(new OrderItemRequest(10L, 5)),
                "123 Main St", null,
                new BigDecimal("250.00"), "USD",
                List.of(new ExpectedOrderItemRequest(10L, 5, new BigDecimal("50.00")))
        );

        when(orderService.createOrder(anyLong(), anyString(), anyString(), any(CreateOrderRequest.class)))
                .thenThrow(new InventoryAllocationException(10L, "Insufficient available stock"));

        mockMvc.perform(post("/api/v1/orders")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("email", "buyer@example.com").claim("role", "USER")))
                        .header("Idempotency-Key", "idem-uuid-002")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Inventory Reservation Failed"))
                .andExpect(jsonPath("$.productId").value(10));
    }

    @Test
    @DisplayName("GET /api/v1/orders/{id}: Order owner can view their order")
    void testGetOrderById_Success() throws Exception {
        OrderResponse expected = sampleOrderResponse("ORD-101", 42L, OrderStatus.CONFIRMED);

        when(orderService.getOrderById(1L, 42L, false)).thenReturn(expected);

        mockMvc.perform(get("/api/v1/orders/1")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("email", "buyer@example.com").claim("role", "USER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderNumber").value("ORD-101"))
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
    }

    @Test
    @DisplayName("GET /api/v1/orders/{id}: Non-owner access returns 403 Forbidden")
    void testGetOrderById_AccessDenied_Returns403() throws Exception {
        when(orderService.getOrderById(1L, 42L, false))
                .thenThrow(new OrderAccessDeniedException("You do not have permission to access or modify this order"));

        mockMvc.perform(get("/api/v1/orders/1")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("email", "buyer@example.com").claim("role", "USER"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.title").value("Forbidden"));
    }

    @Test
    @DisplayName("GET /api/v1/orders: Returns paginated orders list")
    void testGetOrders_PagedList() throws Exception {
        OrderResponse order1 = sampleOrderResponse("ORD-101", 42L, OrderStatus.CONFIRMED);
        PagedResponse<OrderResponse> pagedResponse = new PagedResponse<>(
                List.of(order1), 0, 20, 1, 1, true, true, false
        );

        when(orderService.getOrders(eq(42L), eq(false), any())).thenReturn(pagedResponse);

        mockMvc.perform(get("/api/v1/orders")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("email", "buyer@example.com").claim("role", "USER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].orderNumber").value("ORD-101"));
    }

    @Test
    @DisplayName("POST /api/v1/orders/{id}/cancel: Successfully cancels order")
    void testCancelOrder_Success() throws Exception {
        OrderResponse cancelled = sampleOrderResponse("ORD-101", 42L, OrderStatus.CANCELLED);
        CancelOrderRequest cancelRequest = new CancelOrderRequest("Customer requested refund");

        when(orderService.cancelOrder(eq(1L), eq(42L), eq(false), eq("Customer requested refund")))
                .thenReturn(cancelled);

        mockMvc.perform(post("/api/v1/orders/1/cancel")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("email", "buyer@example.com").claim("role", "USER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(cancelRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    @DisplayName("POST /api/v1/orders/{orderNumber}/payment-callback: Internal callback executes successfully with valid key")
    void testPaymentCallback_Success() throws Exception {
        com.shopverse.orderservice.dto.PaymentCallbackRequest request = new com.shopverse.orderservice.dto.PaymentCallbackRequest(
                "ORD-101", "PAY-1", "SUCCESS", "pay_rzp_123", null, new BigDecimal("100.00"), "USD"
        );

        doNothing().when(orderService).handlePaymentCallback(eq("ORD-101"), any());

        mockMvc.perform(post("/api/v1/orders/ORD-101/payment-callback")
                        .header("X-Internal-Service-Key", "ShopVerseInternalServiceSecretKey12345!")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk());

        verify(orderService).handlePaymentCallback(eq("ORD-101"), any());
    }

    @Test
    @DisplayName("POST /api/v1/orders/{orderNumber}/payment-callback: Missing internal service key is rejected with 403")
    void testPaymentCallback_MissingKey_Forbidden() throws Exception {
        com.shopverse.orderservice.dto.PaymentCallbackRequest request = new com.shopverse.orderservice.dto.PaymentCallbackRequest(
                "ORD-101", "PAY-1", "SUCCESS", "pay_rzp_123", null, new BigDecimal("100.00"), "USD"
        );

        mockMvc.perform(post("/api/v1/orders/ORD-101/payment-callback")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());

        verify(orderService, never()).handlePaymentCallback(any(), any());
    }

    @Test
    @DisplayName("GET /api/v1/orders/admin/refunds/failed: Admin can retrieve failed refund tasks")
    void testGetFailedRefunds_AdminAllowed() throws Exception {
        when(orderService.getFailedRefundsForAdmin()).thenReturn(java.util.List.of());

        mockMvc.perform(get("/api/v1/orders/admin/refunds/failed")
                        .with(jwt().jwt(builder -> builder.subject("1").claim("role", "ADMIN"))
                                .authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk());

        verify(orderService).getFailedRefundsForAdmin();
    }

    @Test
    @DisplayName("GET /api/v1/orders/admin/refunds/failed: Non-admin is forbidden")
    void testGetFailedRefunds_CustomerForbidden() throws Exception {
        mockMvc.perform(get("/api/v1/orders/admin/refunds/failed")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("role", "USER"))
                                .authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isForbidden());

        verify(orderService, never()).getFailedRefundsForAdmin();
    }
}

