package com.shopverse.paymentservice.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.paymentservice.config.SecurityConfig;
import com.shopverse.paymentservice.dto.PaymentResponse;
import com.shopverse.paymentservice.dto.ProcessPaymentRequest;
import com.shopverse.paymentservice.dto.VerifyPaymentRequest;
import com.shopverse.paymentservice.entity.PaymentStatus;
import com.shopverse.paymentservice.exception.GlobalExceptionHandler;
import com.shopverse.paymentservice.exception.PaymentAccessDeniedException;
import com.shopverse.paymentservice.exception.PaymentConflictException;
import com.shopverse.paymentservice.exception.PaymentDeclinedException;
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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PaymentController.class)
@ActiveProfiles("test")
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class PaymentVerifyAndWebhookTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private PaymentService paymentService;

    @Test
    @DisplayName("1. POST /api/v1/payments/verify should return 200 OK on valid signature for authenticated owner")
    void shouldVerifyPaymentSuccessfully() throws Exception {
        VerifyPaymentRequest request = new VerifyPaymentRequest(
                "ORD-100", "order_rzp_123", "pay_rzp_456", "valid_signature_hex"
        );
        PaymentResponse response = new PaymentResponse(
                "PAY-001", "ORD-100", 42L, new BigDecimal("100.00"), "INR",
                PaymentStatus.SUCCESS, "RAZORPAY", "pay_rzp_456", null, LocalDateTime.now()
        );

        when(paymentService.verifyPayment(eq(request), eq(42L), eq(false))).thenReturn(response);

        mockMvc.perform(post("/api/v1/payments/verify")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("userId", 42L).claim("role", "USER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentId").value("PAY-001"))
                .andExpect(jsonPath("$.orderNumber").value("ORD-100"))
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.providerTransactionId").value("pay_rzp_456"));
    }

    @Test
    @DisplayName("2. POST /api/v1/payments/verify should return 401 Unauthorized when unauthenticated")
    void shouldReturn401WhenVerifyWithoutJwt() throws Exception {
        VerifyPaymentRequest request = new VerifyPaymentRequest(
                "ORD-100", "order_rzp_123", "pay_rzp_456", "valid_signature_hex"
        );

        mockMvc.perform(post("/api/v1/payments/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("3. POST /api/v1/payments/verify should return 403 Forbidden when User A attempts to verify User B's payment")
    void shouldReturn403WhenUserAttemptsToVerifyAnotherUsersPayment() throws Exception {
        VerifyPaymentRequest request = new VerifyPaymentRequest(
                "ORD-100", "order_rzp_123", "pay_rzp_456", "valid_signature_hex"
        );

        when(paymentService.verifyPayment(eq(request), eq(42L), eq(false)))
                .thenThrow(new PaymentAccessDeniedException("Authenticated user does not have permission to verify this payment"));

        mockMvc.perform(post("/api/v1/payments/verify")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("userId", 42L).claim("role", "USER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.title").value("Access Denied"));
    }

    @Test
    @DisplayName("4. POST /api/v1/payments/verify should return 409 Conflict when user substitutes another gatewayOrderId")
    void shouldReturn409WhenGatewayOrderIdMismatch() throws Exception {
        VerifyPaymentRequest request = new VerifyPaymentRequest(
                "ORD-100", "order_rzp_ATTACKER", "pay_rzp_456", "valid_signature_hex"
        );

        when(paymentService.verifyPayment(eq(request), eq(42L), eq(false)))
                .thenThrow(new PaymentConflictException("Supplied gateway order ID does not match persisted payment record"));

        mockMvc.perform(post("/api/v1/payments/verify")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("userId", 42L).claim("role", "USER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Payment Idempotency Conflict"));
    }

    @Test
    @DisplayName("5. POST /api/v1/payments/verify should return 400 Bad Request when request body is invalid")
    void shouldReturn400WhenVerifyPayloadInvalid() throws Exception {
        VerifyPaymentRequest invalidRequest = new VerifyPaymentRequest(
                "", "order_rzp_123", "", "valid_signature_hex"
        );

        mockMvc.perform(post("/api/v1/payments/verify")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("userId", 42L).claim("role", "USER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidRequest)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("6. POST /api/v1/payments/verify should return 402 Payment Required when signature invalid")
    void shouldReturn402WhenSignatureInvalid() throws Exception {
        VerifyPaymentRequest request = new VerifyPaymentRequest(
                "ORD-100", "order_rzp_123", "pay_rzp_456", "invalid_signature"
        );

        when(paymentService.verifyPayment(eq(request), eq(42L), eq(false)))
                .thenThrow(new PaymentDeclinedException("Payment verification failed: invalid signature"));

        mockMvc.perform(post("/api/v1/payments/verify")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("userId", 42L).claim("role", "USER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.title").value("Payment Declined"));
    }

    @Test
    @DisplayName("7. POST /api/v1/payments/verify allows ADMIN access according to authorization policy")
    void shouldAllowAdminToVerifyPayment() throws Exception {
        VerifyPaymentRequest request = new VerifyPaymentRequest(
                "ORD-100", "order_rzp_123", "pay_rzp_456", "valid_signature_hex"
        );
        PaymentResponse response = new PaymentResponse(
                "PAY-001", "ORD-100", 99L, new BigDecimal("100.00"), "INR",
                PaymentStatus.SUCCESS, "RAZORPAY", "pay_rzp_456", null, LocalDateTime.now()
        );

        when(paymentService.verifyPayment(eq(request), eq(1L), eq(true))).thenReturn(response);

        mockMvc.perform(post("/api/v1/payments/verify")
                        .with(jwt().jwt(builder -> builder.subject("1").claim("userId", 1L).claim("role", "ADMIN"))
                                .authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(99L))
                .andExpect(jsonPath("$.status").value("SUCCESS"));
    }

    @Test
    @DisplayName("8. POST /api/v1/payments/webhook is accessible without JWT with valid HMAC")
    void shouldHandleWebhookPubliclyWithoutJwt() throws Exception {
        String payload = "{\"event\":\"order.paid\",\"payload\":{}}";

        doNothing().when(paymentService).processWebhook(any(byte[].class), eq("test_signature"));

        mockMvc.perform(post("/api/v1/payments/webhook")
                        .header("X-Razorpay-Signature", "test_signature")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk());

        verify(paymentService).processWebhook(any(byte[].class), eq("test_signature"));
    }

    @Test
    @DisplayName("9. POST /api/v1/payments/webhook returns 403 Forbidden on invalid HMAC")
    void shouldReturn403WhenWebhookSignatureInvalid() throws Exception {
        String payload = "{\"event\":\"payment.captured\",\"payload\":{}}";

        doThrow(new PaymentAccessDeniedException("Invalid webhook signature from Razorpay"))
                .when(paymentService).processWebhook(any(byte[].class), eq("invalid_signature"));

        mockMvc.perform(post("/api/v1/payments/webhook")
                        .header("X-Razorpay-Signature", "invalid_signature")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.title").value("Access Denied"));
    }

    @Test
    @DisplayName("10. Other protected endpoints remain authenticated (401 when no JWT)")
    void shouldKeepOtherEndpointsProtected() throws Exception {
        mockMvc.perform(get("/api/v1/payments/PAY-001"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/payments/order/ORD-100"))
                .andExpect(status().isUnauthorized());

        ProcessPaymentRequest request = new ProcessPaymentRequest("ORD-100", 42L, new BigDecimal("100.00"), "USD", "MOCK_CARD");
        mockMvc.perform(post("/api/v1/payments")
                        .header("Idempotency-Key", "KEY-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnauthorized());
    }
}
