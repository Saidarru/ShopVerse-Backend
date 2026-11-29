package com.shopverse.paymentservice.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.paymentservice.client.OrderServiceClient;
import com.shopverse.paymentservice.client.dto.InternalOrderDto;
import com.shopverse.paymentservice.dto.PaymentResponse;
import com.shopverse.paymentservice.dto.ProcessPaymentRequest;
import com.shopverse.paymentservice.entity.PaymentStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PaymentIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private OrderServiceClient orderServiceClient;

    @BeforeEach
    void setUpOrderServiceMock() {
        org.mockito.stubbing.Answer<InternalOrderDto> answer = inv -> {
            String ord = inv.getArgument(0);
            if ("ORD-E2E-DECLINED".equals(ord)) {
                return new InternalOrderDto(ord, 56L, "u56@test.com", new BigDecimal("89.00"), "USD", "PENDING_PAYMENT", LocalDateTime.now().plusMinutes(15));
            }
            if ("ORD-TAMPER".equals(ord)) {
                return new InternalOrderDto(ord, 55L, "u55@test.com", new BigDecimal("129.99"), "USD", "PENDING_PAYMENT", LocalDateTime.now().plusMinutes(15));
            }
            if ("ORD-CROSS-USER".equals(ord)) {
                return new InternalOrderDto(ord, 999L, "victim@test.com", new BigDecimal("500.00"), "USD", "PENDING_PAYMENT", LocalDateTime.now().plusMinutes(15));
            }
            if ("ORD-CANCELLED".equals(ord)) {
                return new InternalOrderDto(ord, 55L, "u55@test.com", new BigDecimal("129.99"), "USD", "CANCELLED", LocalDateTime.now().minusMinutes(10));
            }
            return new InternalOrderDto(ord, 55L, "u55@test.com", new BigDecimal("129.99"), "USD", "PENDING_PAYMENT", LocalDateTime.now().plusMinutes(15));
        };
        when(orderServiceClient.getOrderDetails(anyString())).thenAnswer(answer);
        when(orderServiceClient.getOrderDetails(anyString(), any())).thenAnswer(answer);
    }

    @Test
    @DisplayName("End-to-end: Process payment, idempotency replay, and lookup by orderNumber")
    void testEndToEndPaymentFlow() throws Exception {
        String orderNumber = "ORD-E2E-1001";
        String idempotencyKey = orderNumber + "-PAY";
        ProcessPaymentRequest request = new ProcessPaymentRequest(
                orderNumber,
                55L,
                new BigDecimal("129.99"),
                "USD",
                "MOCK_CARD"
        );

        // 1. Initial Payment Execution
        MvcResult result = mockMvc.perform(post("/api/v1/payments")
                        .with(jwt().jwt(builder -> builder.subject("55").claim("userId", 55L).claim("role", "USER")))
                        .header("Idempotency-Key", idempotencyKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.orderNumber").value(orderNumber))
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.providerTransactionId").isNotEmpty())
                .andReturn();

        PaymentResponse firstResponse = objectMapper.readValue(result.getResponse().getContentAsString(), PaymentResponse.class);
        assertThat(firstResponse.paymentId()).isNotNull();
        org.mockito.Mockito.verify(orderServiceClient).getOrderDetails(org.mockito.ArgumentMatchers.eq(orderNumber), org.mockito.ArgumentMatchers.anyString());

        // 2. Idempotent Replay with same key returns exact same payment
        MvcResult replayResult = mockMvc.perform(post("/api/v1/payments")
                        .with(jwt().jwt(builder -> builder.subject("55").claim("userId", 55L).claim("role", "USER")))
                        .header("Idempotency-Key", idempotencyKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andReturn();

        PaymentResponse replayResponse = objectMapper.readValue(replayResult.getResponse().getContentAsString(), PaymentResponse.class);
        assertThat(replayResponse.paymentId()).isEqualTo(firstResponse.paymentId());
        assertThat(replayResponse.providerTransactionId()).isEqualTo(firstResponse.providerTransactionId());

        // 3. Lookup by Order Number
        mockMvc.perform(get("/api/v1/payments/order/" + orderNumber)
                        .with(jwt().jwt(builder -> builder.subject("55").claim("userId", 55L).claim("role", "USER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentId").value(firstResponse.paymentId()))
                .andExpect(jsonPath("$.status").value("SUCCESS"));

        // 4. Duplicate payment under different key for same order returns 409 CONFLICT
        mockMvc.perform(post("/api/v1/payments")
                        .with(jwt().jwt(builder -> builder.subject("55").claim("userId", 55L).claim("role", "USER")))
                        .header("Idempotency-Key", "DIFFERENT-KEY")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Payment Idempotency Conflict"));
    }

    @Test
    @DisplayName("End-to-end: Declined payment records DECLINED and can be retrieved")
    void testDeclinedPaymentFlow() throws Exception {
        String orderNumber = "ORD-E2E-DECLINED";
        String idempotencyKey = orderNumber + "-PAY";
        ProcessPaymentRequest request = new ProcessPaymentRequest(
                orderNumber,
                56L,
                new BigDecimal("89.00"),
                "USD",
                "MOCK_CARD"
        );

        mockMvc.perform(post("/api/v1/payments")
                        .with(jwt().jwt(builder -> builder.subject("56").claim("userId", 56L).claim("role", "USER")))
                        .header("Idempotency-Key", idempotencyKey)
                        .header("X-Mock-Payment-Outcome", "DECLINED")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.orderNumber").value(orderNumber))
                .andExpect(jsonPath("$.status").value("DECLINED"))
                .andExpect(jsonPath("$.failureReason").isNotEmpty());

        mockMvc.perform(get("/api/v1/payments/order/" + orderNumber)
                        .with(jwt().jwt(builder -> builder.subject("56").claim("userId", 56L).claim("role", "USER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DECLINED"));
    }

    @Test
    @DisplayName("B6.1: Amount tampering - Payment with mismatched amount is rejected with 409 Conflict")
    void testAmountTampering_Rejected() throws Exception {
        String orderNumber = "ORD-TAMPER";
        String idempotencyKey = "IDEM-TAMPER-001";
        // User attempts to pay 0.01 instead of authoritative 129.99
        ProcessPaymentRequest request = new ProcessPaymentRequest(
                orderNumber,
                55L,
                new BigDecimal("0.01"),
                "USD",
                "MOCK_CARD"
        );

        mockMvc.perform(post("/api/v1/payments")
                        .with(jwt().jwt(builder -> builder.subject("55").claim("userId", 55L).claim("role", "USER")))
                        .header("Idempotency-Key", idempotencyKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("does not match order total")));
    }

    @Test
    @DisplayName("B6.1: Cross-user access - User attempting to pay for another user's order is rejected with 403 Forbidden")
    void testCrossUserPayment_Rejected() throws Exception {
        String orderNumber = "ORD-CROSS-USER"; // Belongs to user 999L
        String idempotencyKey = "IDEM-CROSS-001";
        // Attacker user 55 attempts to pay for user 999's order
        ProcessPaymentRequest request = new ProcessPaymentRequest(
                orderNumber,
                55L,
                new BigDecimal("500.00"),
                "USD",
                "MOCK_CARD"
        );

        mockMvc.perform(post("/api/v1/payments")
                        .with(jwt().jwt(builder -> builder.subject("55").claim("userId", 55L).claim("role", "USER")))
                        .header("Idempotency-Key", idempotencyKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("does not own order")));
    }

    @Test
    @DisplayName("B6.2: Ineligible order - Payment for CANCELLED order is rejected with 409 Conflict")
    void testCancelledOrderPayment_Rejected() throws Exception {
        String orderNumber = "ORD-CANCELLED";
        String idempotencyKey = "IDEM-CANCELLED-001";
        ProcessPaymentRequest request = new ProcessPaymentRequest(
                orderNumber,
                55L,
                new BigDecimal("129.99"),
                "USD",
                "MOCK_CARD"
        );

        mockMvc.perform(post("/api/v1/payments")
                        .with(jwt().jwt(builder -> builder.subject("55").claim("userId", 55L).claim("role", "USER")))
                        .header("Idempotency-Key", idempotencyKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("not eligible for payment")));
    }
}

