package com.shopverse.paymentservice.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.paymentservice.config.SecurityConfig;
import com.shopverse.paymentservice.dto.InternalRefundRequest;
import com.shopverse.paymentservice.dto.PaymentResponse;
import com.shopverse.paymentservice.entity.PaymentStatus;
import com.shopverse.paymentservice.exception.GlobalExceptionHandler;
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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(InternalPaymentController.class)
@ActiveProfiles("test")
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class InternalPaymentControllerTest {

    private static final String VALID_KEY = "ShopVerseInternalServiceSecretKey12345!";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private PaymentService paymentService;

    @Test
    @DisplayName("Internal Refund: Valid key and payload returns 200 OK and dispatches refund")
    void testProcessInternalRefund_Success() throws Exception {
        InternalRefundRequest request = new InternalRefundRequest(
                "ORD-INT-01",
                new BigDecimal("99.99"),
                "USD",
                "Order cancelled by system"
        );

        PaymentResponse response = new PaymentResponse(
                "PAY-INT-01", "ORD-INT-01", 101L, new BigDecimal("99.99"), "USD",
                PaymentStatus.REFUNDED, "MOCK_CARD", "REF-INT-01", null, LocalDateTime.now()
        );

        when(paymentService.processInternalRefund(eq("PAY-INT-01"), eq("REFUND-KEY-01"), any(InternalRefundRequest.class)))
                .thenReturn(response);

        mockMvc.perform(post("/api/v1/internal/payments/PAY-INT-01/refund")
                        .header("X-Internal-Service-Key", VALID_KEY)
                        .header("Idempotency-Key", "REFUND-KEY-01")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentId").value("PAY-INT-01"))
                .andExpect(jsonPath("$.status").value("REFUNDED"));
    }

    @Test
    @DisplayName("Internal Refund: Missing X-Internal-Service-Key returns 403 Forbidden")
    void testProcessInternalRefund_MissingKey() throws Exception {
        InternalRefundRequest request = new InternalRefundRequest(
                "ORD-INT-02",
                new BigDecimal("50.00"),
                "USD",
                "Cancellation"
        );

        mockMvc.perform(post("/api/v1/internal/payments/PAY-INT-02/refund")
                        .header("Idempotency-Key", "REFUND-KEY-02")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Internal Refund: Invalid X-Internal-Service-Key returns 403 Forbidden")
    void testProcessInternalRefund_InvalidKey() throws Exception {
        InternalRefundRequest request = new InternalRefundRequest(
                "ORD-INT-03",
                new BigDecimal("50.00"),
                "USD",
                "Cancellation"
        );

        mockMvc.perform(post("/api/v1/internal/payments/PAY-INT-03/refund")
                        .header("X-Internal-Service-Key", "WrongKeyTotallyInvalid")
                        .header("Idempotency-Key", "REFUND-KEY-03")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Internal Refund: Missing Idempotency-Key returns 400 Bad Request")
    void testProcessInternalRefund_MissingIdempotencyKey() throws Exception {
        InternalRefundRequest request = new InternalRefundRequest(
                "ORD-INT-04",
                new BigDecimal("50.00"),
                "USD",
                "Cancellation"
        );

        mockMvc.perform(post("/api/v1/internal/payments/PAY-INT-04/refund")
                        .header("X-Internal-Service-Key", VALID_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }
}

