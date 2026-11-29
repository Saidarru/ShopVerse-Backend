package com.shopverse.paymentservice.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.paymentservice.config.SecurityConfig;
import com.shopverse.paymentservice.dto.PaymentResponse;
import com.shopverse.paymentservice.dto.ProcessPaymentRequest;
import com.shopverse.paymentservice.dto.RefundRequest;
import com.shopverse.paymentservice.entity.PaymentStatus;
import com.shopverse.paymentservice.exception.GlobalExceptionHandler;
import com.shopverse.paymentservice.exception.PaymentAccessDeniedException;
import com.shopverse.paymentservice.exception.PaymentAuthenticationException;
import com.shopverse.paymentservice.exception.PaymentConflictException;
import com.shopverse.paymentservice.exception.PaymentNotFoundException;
import com.shopverse.paymentservice.service.PaymentService;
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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PaymentController.class)
@ActiveProfiles("test")
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class PaymentControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private PaymentService paymentService;

    @Test
    @DisplayName("POST /api/v1/payments should return 201 Created on valid payment")
    void shouldProcessPaymentSuccessfully() throws Exception {
        ProcessPaymentRequest request = new ProcessPaymentRequest("ORD-100", 42L, new BigDecimal("100.00"), "USD", "MOCK_CARD");
        PaymentResponse response = new PaymentResponse(
                "PAY-001", "ORD-100", 42L, new BigDecimal("100.00"), "USD",
                PaymentStatus.SUCCESS, "MOCK_CARD", "TXN-12345", null, LocalDateTime.now()
        );

        when(paymentService.processPayment(eq("KEY-123"), any(), anyLong(), anyBoolean(), any(), any()))
                .thenReturn(response);

        mockMvc.perform(post("/api/v1/payments")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("userId", 42L).claim("role", "USER")))
                        .header("Idempotency-Key", "KEY-123")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.paymentId").value("PAY-001"))
                .andExpect(jsonPath("$.orderNumber").value("ORD-100"))
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.providerTransactionId").value("TXN-12345"));
    }

    @Test
    @DisplayName("POST /api/v1/payments should return 400 Bad Request when Idempotency-Key header is missing")
    void shouldReturn400WhenIdempotencyKeyMissing() throws Exception {
        ProcessPaymentRequest request = new ProcessPaymentRequest("ORD-100", 42L, new BigDecimal("100.00"), "USD", "MOCK_CARD");

        mockMvc.perform(post("/api/v1/payments")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("userId", 42L).claim("role", "USER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Missing Required Header"));
    }

    @Test
    @DisplayName("POST /api/v1/payments should return 401 Unauthorized when downstream authentication fails")
    void shouldReturn401WhenPaymentAuthenticationFails() throws Exception {
        ProcessPaymentRequest request = new ProcessPaymentRequest("ORD-100", 42L, new BigDecimal("100.00"), "USD", "MOCK_CARD");

        when(paymentService.processPayment(eq("KEY-AUTH-FAIL"), any(), anyLong(), anyBoolean(), any(), any()))
                .thenThrow(new PaymentAuthenticationException("Invalid or expired customer authentication token"));

        mockMvc.perform(post("/api/v1/payments")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("userId", 42L).claim("role", "USER")))
                        .header("Idempotency-Key", "KEY-AUTH-FAIL")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.title").value("Unauthorized"))
                .andExpect(jsonPath("$.detail").value("Invalid or expired customer authentication token"));
    }

    @Test
    @DisplayName("POST /api/v1/payments should return 403 Forbidden when customer does not own order")
    void shouldReturn403WhenCustomerDoesNotOwnOrder() throws Exception {
        ProcessPaymentRequest request = new ProcessPaymentRequest("ORD-100", 42L, new BigDecimal("100.00"), "USD", "MOCK_CARD");

        when(paymentService.processPayment(eq("KEY-CROSS-OWNER"), any(), anyLong(), anyBoolean(), any(), any()))
                .thenThrow(new PaymentAccessDeniedException("Customer does not own this order"));

        mockMvc.perform(post("/api/v1/payments")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("userId", 42L).claim("role", "USER")))
                        .header("Idempotency-Key", "KEY-CROSS-OWNER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.title").value("Access Denied"))
                .andExpect(jsonPath("$.detail").value("Customer does not own this order"));
    }

    @Test
    @DisplayName("POST /api/v1/payments should return 409 Conflict when payment amount or currency does not match")
    void shouldReturn409WhenAmountOrCurrencyMismatches() throws Exception {
        ProcessPaymentRequest request = new ProcessPaymentRequest("ORD-100", 42L, new BigDecimal("50.00"), "USD", "MOCK_CARD");

        when(paymentService.processPayment(eq("KEY-TAMPER"), any(), anyLong(), anyBoolean(), any(), any()))
                .thenThrow(new PaymentConflictException("Payment amount 50.00 does not match order total 100.00"));

        mockMvc.perform(post("/api/v1/payments")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("userId", 42L).claim("role", "USER")))
                        .header("Idempotency-Key", "KEY-TAMPER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Payment Idempotency Conflict"))
                .andExpect(jsonPath("$.detail").value("Payment amount 50.00 does not match order total 100.00"));
    }

    @Test
    @DisplayName("GET /api/v1/payments/{paymentId} should return 200 OK")
    void shouldGetPaymentById() throws Exception {
        PaymentResponse response = new PaymentResponse(
                "PAY-001", "ORD-100", 42L, new BigDecimal("100.00"), "USD",
                PaymentStatus.SUCCESS, "MOCK_CARD", "TXN-12345", null, LocalDateTime.now()
        );

        when(paymentService.getPaymentById(eq("PAY-001"), anyLong(), anyBoolean())).thenReturn(response);

        mockMvc.perform(get("/api/v1/payments/PAY-001")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("userId", 42L).claim("role", "USER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentId").value("PAY-001"))
                .andExpect(jsonPath("$.orderNumber").value("ORD-100"));
    }

    @Test
    @DisplayName("GET /api/v1/payments/order/{orderNumber} should return 200 OK")
    void shouldGetPaymentByOrderNumber() throws Exception {
        PaymentResponse response = new PaymentResponse(
                "PAY-001", "ORD-100", 42L, new BigDecimal("100.00"), "USD",
                PaymentStatus.SUCCESS, "MOCK_CARD", "TXN-12345", null, LocalDateTime.now()
        );

        when(paymentService.getPaymentByOrderNumber(eq("ORD-100"), anyLong(), anyBoolean())).thenReturn(response);

        mockMvc.perform(get("/api/v1/payments/order/ORD-100")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("userId", 42L).claim("role", "USER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentId").value("PAY-001"))
                .andExpect(jsonPath("$.orderNumber").value("ORD-100"));
    }

    @Test
    @DisplayName("GET /api/v1/payments/order/{orderNumber} should return 404 Not Found when payment does not exist")
    void shouldReturn404WhenPaymentNotFound() throws Exception {
        when(paymentService.getPaymentByOrderNumber(eq("ORD-999"), anyLong(), anyBoolean()))
                .thenThrow(new PaymentNotFoundException("Payment not found for order number: ORD-999"));

        mockMvc.perform(get("/api/v1/payments/order/ORD-999")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("userId", 42L).claim("role", "USER"))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Payment Not Found"));
    }

    @Test
    @DisplayName("POST /api/v1/payments/{paymentId}/refund should return 200 OK for Admin")
    void shouldRefundPaymentForAdmin() throws Exception {
        PaymentResponse response = new PaymentResponse(
                "PAY-001", "ORD-100", 42L, new BigDecimal("100.00"), "USD",
                PaymentStatus.REFUNDED, "MOCK_CARD", "TXN-12345", null, LocalDateTime.now()
        );

        when(paymentService.refundPayment(eq("PAY-001"), eq("IDEM-REFUND-001"), any())).thenReturn(response);

        mockMvc.perform(post("/api/v1/payments/PAY-001/refund")
                        .with(jwt().jwt(builder -> builder.subject("1").claim("userId", 1L).claim("role", "ADMIN"))
                                .authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_ADMIN")))
                        .header("Idempotency-Key", "IDEM-REFUND-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RefundRequest(new BigDecimal("100.00"), "Defective item"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REFUNDED"));
    }

    @Test
    @DisplayName("POST /api/v1/payments/{paymentId}/refund should return 400 Bad Request when Idempotency-Key header is missing")
    void shouldRejectRefundWithoutIdempotencyKey() throws Exception {
        mockMvc.perform(post("/api/v1/payments/PAY-001/refund")
                        .with(jwt().jwt(builder -> builder.subject("1").claim("userId", 1L).claim("role", "ADMIN"))
                                .authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RefundRequest(new BigDecimal("100.00"), "Defective item"))))
                .andExpect(status().isBadRequest());

        verify(paymentService, never()).refundPayment(anyString(), anyString(), any());
    }

    @Test
    @DisplayName("POST /api/v1/payments/{paymentId}/refund should return 403 Forbidden for SERVICE role")
    void shouldRejectRefundForServiceRole() throws Exception {
        mockMvc.perform(post("/api/v1/payments/PAY-001/refund")
                        .with(jwt().jwt(builder -> builder.subject("0").claim("roles", java.util.List.of("SERVICE")))
                                .authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_SERVICE")))
                        .header("Idempotency-Key", "IDEM-REFUND-SVC")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RefundRequest(new BigDecimal("100.00"), "Service caller"))))
                .andExpect(status().isForbidden());

        verify(paymentService, never()).refundPayment(anyString(), anyString(), any());
    }

    @Test
    @DisplayName("POST /api/v1/payments/{paymentId}/refund should return 403 Forbidden for non-admin customer")
    void shouldRejectRefundForNonAdminUser() throws Exception {
        mockMvc.perform(post("/api/v1/payments/PAY-001/refund")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("userId", 42L).claim("role", "USER"))
                                .authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_USER")))
                        .header("Idempotency-Key", "IDEM-REFUND-002")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RefundRequest(new BigDecimal("100.00"), "I want refund"))))
                .andExpect(status().isForbidden());

        verify(paymentService, never()).refundPayment(anyString(), anyString(), any());
    }

    @Test
    @DisplayName("POST /api/v1/payments/{paymentId}/refund should return 401 Unauthorized for unauthenticated caller")
    void shouldRejectRefundForUnauthenticatedCaller() throws Exception {
        mockMvc.perform(post("/api/v1/payments/PAY-001/refund")
                        .header("Idempotency-Key", "IDEM-REFUND-003")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RefundRequest(new BigDecimal("100.00"), "Unauthenticated"))))
                .andExpect(status().isUnauthorized());

        verify(paymentService, never()).refundPayment(anyString(), anyString(), any());
    }

    @Test
    @DisplayName("GET /api/v1/payments/admin/refunds/pending should return 200 OK for ADMIN")
    void shouldAllowAdminToViewPendingRefunds() throws Exception {
        when(paymentService.getPendingRefundsForAdmin()).thenReturn(java.util.List.of());

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/payments/admin/refunds/pending")
                        .with(jwt().jwt(builder -> builder.subject("1").claim("userId", 1L).claim("role", "ADMIN"))
                                .authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk());

        verify(paymentService).getPendingRefundsForAdmin();
    }

    @Test
    @DisplayName("GET /api/v1/payments/admin/refunds/pending should return 403 Forbidden for non-admin user")
    void shouldRejectCustomerFromViewingPendingRefunds() throws Exception {
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/payments/admin/refunds/pending")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("userId", 42L).claim("role", "USER"))
                                .authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isForbidden());

        verify(paymentService, never()).getPendingRefundsForAdmin();
    }
}
