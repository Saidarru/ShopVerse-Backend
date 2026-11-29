package com.shopverse.paymentservice.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.paymentservice.client.OrderServiceClient;
import com.shopverse.paymentservice.dto.RefundRequest;
import com.shopverse.paymentservice.entity.Payment;
import com.shopverse.paymentservice.entity.PaymentStatus;
import com.shopverse.paymentservice.provider.PaymentProvider;
import com.shopverse.paymentservice.provider.PaymentProviderResult;
import com.shopverse.paymentservice.repository.AdminAuditLogRepository;
import com.shopverse.paymentservice.repository.PaymentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminPaymentSecurityAndApiIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private AdminAuditLogRepository adminAuditLogRepository;

    @MockitoBean
    private OrderServiceClient orderServiceClient;

    @MockitoSpyBean
    private PaymentProvider paymentProvider;

    @BeforeEach
    void cleanState() {
        adminAuditLogRepository.deleteAll();
        paymentRepository.deleteAll();
    }

    @Test
    @DisplayName("Security: Rejects unauthenticated, USER, and SERVICE callers from admin endpoints and cross-user lookup")
    void securityRejectsUnauthorizedAndServiceTokens() throws Exception {
        Payment victimPayment = Payment.create("PAY-SEC-1", "ORD-SEC-1", 42L, new BigDecimal("75.00"), "USD", "MOCK_CARD", "IDEM-SEC-1", PaymentStatus.PENDING);
        victimPayment.markSuccess("TXN-SEC-1");
        paymentRepository.saveAndFlush(victimPayment);

        // Unauthenticated
        mockMvc.perform(get("/api/v1/admin/payments"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/admin/payments/metrics"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/admin/payments/audit-logs"))
                .andExpect(status().isUnauthorized());

        // Customer USER -> 403
        mockMvc.perform(get("/api/v1/admin/payments")
                        .with(jwt().jwt(b -> b.subject("42").claim("roles", List.of("USER")))
                                .authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isForbidden());

        // Internal SERVICE -> 403 on admin endpoints AND cannot impersonate admin on customer endpoint
        mockMvc.perform(get("/api/v1/admin/payments")
                        .with(jwt().jwt(b -> b.subject("0").claim("roles", List.of("SERVICE")))
                                .authorities(new SimpleGrantedAuthority("ROLE_SERVICE"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/payments/PAY-SEC-1/refund")
                        .with(jwt().jwt(b -> b.subject("0").claim("roles", List.of("SERVICE")))
                                .authorities(new SimpleGrantedAuthority("ROLE_SERVICE")))
                        .header("Idempotency-Key", "REFUND-SVC-DENY")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RefundRequest(new BigDecimal("75.00"), "Service try"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/payments/PAY-SEC-1")
                        .with(jwt().jwt(b -> b.subject("0").claim("userId", 0L).claim("roles", List.of("SERVICE")))
                                .authorities(new SimpleGrantedAuthority("ROLE_SERVICE"))))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Refund idempotency: requires Idempotency-Key, replays safely, rejects mismatching key with 409, and logs audit")
    void refundIdempotencyReplayConflictAndAuditLog() throws Exception {
        Payment successPayment = Payment.create("PAY-ADM-REF-1", "ORD-ADM-REF-1", 42L, new BigDecimal("120.00"), "USD", "MOCK_CARD", "IDEM-PAY-1", PaymentStatus.PENDING);
        successPayment.markSuccess("TXN-ADM-REF-1");
        paymentRepository.saveAndFlush(successPayment);

        // Missing Idempotency-Key -> 400 Bad Request
        mockMvc.perform(post("/api/v1/payments/PAY-ADM-REF-1/refund")
                        .with(jwt().jwt(b -> b.subject("1").claim("userId", 1L).claim("email", "admin@shopverse.com").claim("roles", List.of("ADMIN")))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RefundRequest(new BigDecimal("120.00"), "Damaged item"))))
                .andExpect(status().isBadRequest());

        verify(paymentProvider, never()).refund(any());

        // First refund succeeds
        mockMvc.perform(post("/api/v1/payments/PAY-ADM-REF-1/refund")
                        .with(jwt().jwt(b -> b.subject("1").claim("userId", 1L).claim("email", "admin@shopverse.com").claim("roles", List.of("ADMIN")))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .header("Idempotency-Key", "IDEM-ADM-REF-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RefundRequest(new BigDecimal("120.00"), "Damaged item"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REFUNDED"));

        verify(paymentProvider, times(1)).refund(any());

        // Replay with same key returns REFUNDED without duplicate provider invocation
        mockMvc.perform(post("/api/v1/payments/PAY-ADM-REF-1/refund")
                        .with(jwt().jwt(b -> b.subject("1").claim("userId", 1L).claim("email", "admin@shopverse.com").claim("roles", List.of("ADMIN")))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .header("Idempotency-Key", "IDEM-ADM-REF-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RefundRequest(new BigDecimal("120.00"), "Retry replay"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REFUNDED"));

        verify(paymentProvider, times(1)).refund(any());

        // Different Idempotency-Key returns 409 Conflict
        mockMvc.perform(post("/api/v1/payments/PAY-ADM-REF-1/refund")
                        .with(jwt().jwt(b -> b.subject("1").claim("userId", 1L).claim("email", "admin@shopverse.com").claim("roles", List.of("ADMIN")))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .header("Idempotency-Key", "IDEM-ADM-REF-OTHER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RefundRequest(new BigDecimal("120.00"), "Double refund try"))))
                .andExpect(status().isConflict());

        // Audit log persisted
        mockMvc.perform(get("/api/v1/admin/payments/audit-logs")
                        .with(jwt().jwt(b -> b.subject("1").claim("roles", List.of("ADMIN")))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .param("actionType", "PAYMENT_REFUNDED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].resourceId").value("PAY-ADM-REF-1"))
                .andExpect(jsonPath("$.content[0].actorEmail").value("admin@shopverse.com"))
                .andExpect(jsonPath("$.content[0].beforeState").value("SUCCESS"))
                .andExpect(jsonPath("$.content[0].afterState").value("REFUNDED"));
    }

    @Test
    @DisplayName("Provider UNKNOWN outcome keeps REFUND_PENDING (never REFUNDED) and supports idempotent replay")
    void ambiguousProviderRefundPreservesRefundPending() throws Exception {
        Payment p = Payment.create("PAY-ADM-UNK-1", "ORD-ADM-UNK-1", 42L, new BigDecimal("50.00"), "USD", "MOCK_CARD", "IDEM-UNK-1", PaymentStatus.PENDING);
        p.markSuccess("TXN-UNK-1");
        paymentRepository.saveAndFlush(p);

        doReturn(PaymentProviderResult.unknown("Gateway timeout")).when(paymentProvider).refund(any());

        mockMvc.perform(post("/api/v1/payments/PAY-ADM-UNK-1/refund")
                        .with(jwt().jwt(b -> b.subject("1").claim("userId", 1L).claim("email", "admin@shopverse.com").claim("roles", List.of("ADMIN")))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .header("Idempotency-Key", "IDEM-UNK-REF-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RefundRequest(new BigDecimal("50.00"), "Timeout check"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REFUND_PENDING"));

        // Replay with same key does not call provider again and still reports REFUND_PENDING
        mockMvc.perform(post("/api/v1/payments/PAY-ADM-UNK-1/refund")
                        .with(jwt().jwt(b -> b.subject("1").claim("userId", 1L).claim("email", "admin@shopverse.com").claim("roles", List.of("ADMIN")))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .header("Idempotency-Key", "IDEM-UNK-REF-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RefundRequest(new BigDecimal("50.00"), "Timeout check"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REFUND_PENDING"));

        verify(paymentProvider, times(1)).refund(any());
    }

    @Test
    @DisplayName("Admin payment ledger search, pending refunds list, and currency-grouped metrics work accurately")
    void adminSearchPendingRefundsAndCurrencyMetrics() throws Exception {
        Payment usdSuccess = Payment.create("PAY-MET-USD-1", "ORD-MET-1", 10L, new BigDecimal("100.00"), "USD", "MOCK_CARD", "KEY-M1", PaymentStatus.PENDING);
        usdSuccess.markSuccess("TXN-M1");

        Payment inrSuccess = Payment.create("PAY-MET-INR-1", "ORD-MET-2", 11L, new BigDecimal("2500.00"), "INR", "RAZORPAY_TEST", "KEY-M2", PaymentStatus.PENDING);
        inrSuccess.markSuccess("TXN-M2");

        Payment usdRefundPending = Payment.create("PAY-MET-USD-2", "ORD-MET-3", 12L, new BigDecimal("40.00"), "USD", "MOCK_CARD", "KEY-M3", PaymentStatus.PENDING);
        usdRefundPending.markSuccess("TXN-M3");
        usdRefundPending.markRefundPending();

        Payment inrRefunded = Payment.create("PAY-MET-INR-2", "ORD-MET-4", 13L, new BigDecimal("1000.00"), "INR", "RAZORPAY_TEST", "KEY-M4", PaymentStatus.PENDING);
        inrRefunded.markSuccess("TXN-M4");
        inrRefunded.markRefunded("REF-M4");

        paymentRepository.saveAllAndFlush(List.of(usdSuccess, inrSuccess, usdRefundPending, inrRefunded));

        // Search filter by method and status
        mockMvc.perform(get("/api/v1/admin/payments")
                        .with(jwt().jwt(b -> b.subject("1").claim("roles", List.of("ADMIN")))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .param("paymentMethod", "RAZORPAY_TEST")
                        .param("status", "SUCCESS"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].paymentId").value("PAY-MET-INR-1"));

        // Pending/failed refunds endpoint
        mockMvc.perform(get("/api/v1/admin/payments/refunds/pending")
                        .with(jwt().jwt(b -> b.subject("1").claim("roles", List.of("ADMIN")))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].paymentId").value("PAY-MET-USD-2"));

        // Metrics grouped strictly per currency (USD and INR separated)
        mockMvc.perform(get("/api/v1/admin/payments/metrics")
                        .with(jwt().jwt(b -> b.subject("1").claim("roles", List.of("ADMIN")))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalPayments").value(4))
                .andExpect(jsonPath("$.successPayments").value(2))
                .andExpect(jsonPath("$.refundPendingPayments").value(1))
                .andExpect(jsonPath("$.refundedPayments").value(1))
                .andExpect(jsonPath("$.totalsByCurrency[*].currency", hasItem("USD")))
                .andExpect(jsonPath("$.totalsByCurrency[*].currency", hasItem("INR")))
                .andExpect(jsonPath("$.totalsByCurrency[?(@.currency=='USD')].capturedVolume", hasItem(140.0)))
                .andExpect(jsonPath("$.totalsByCurrency[?(@.currency=='INR')].capturedVolume", hasItem(2500.0)))
                .andExpect(jsonPath("$.totalsByCurrency[?(@.currency=='INR')].refundedVolume", hasItem(1000.0)));
    }
}
