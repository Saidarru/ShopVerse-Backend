package com.shopverse.aiservice.tool.admin;

import com.shopverse.aiservice.client.PaymentServiceClient;
import com.shopverse.aiservice.client.dto.AdminPaymentMetricsDto;
import com.shopverse.aiservice.client.dto.AdminPaymentSummaryDto;
import com.shopverse.aiservice.exception.PaymentServiceClientException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminBusinessPaymentToolTest {

    @Mock
    private PaymentServiceClient paymentServiceClient;

    private AdminBusinessPaymentTool tool;

    @BeforeEach
    void setUp() {
        tool = new AdminBusinessPaymentTool(paymentServiceClient);

        SecurityContext securityContext = mock(SecurityContext.class);
        Authentication auth = mock(Authentication.class);
        Jwt jwt = mock(Jwt.class);
        when(jwt.getTokenValue()).thenReturn("test-admin-jwt-token");
        when(auth.getPrincipal()).thenReturn(jwt);
        when(securityContext.getAuthentication()).thenReturn(auth);
        SecurityContextHolder.setContext(securityContext);
    }

    @Test
    @DisplayName("Should format payment metrics correctly")
    void getPaymentMetrics_success() {
        AdminPaymentMetricsDto metrics = new AdminPaymentMetricsDto(
                200L, 185L, 3L, 12L, 2L, 1L, 10L,
                List.of(new AdminPaymentMetricsDto.AdminCurrencyPaymentMetricsDto("USD", 195L, BigDecimal.valueOf(52000.00), BigDecimal.valueOf(1800.00)))
        );

        when(paymentServiceClient.getPaymentMetrics(any())).thenReturn(Optional.of(metrics));

        String result = tool.getPaymentMetrics();

        assertThat(result).contains("Payment Financial & Operational Metrics:");
        assertThat(result).contains("Total Payments: 200 (Success: 185, Pending: 3, Declined: 12)");
        assertThat(result).contains("Refund Lifecycle: Fully Refunded: 10 | Refund Pending: 2 | Refund Failed: 1");
        assertThat(result).contains("USD: Captured $52000.0 | Refunded $1800.0 (195 payments)");
    }

    @Test
    @DisplayName("Should format recent failed payments correctly")
    void getRecentFailedPayments_success() {
        List<AdminPaymentSummaryDto> failedPayments = List.of(
                new AdminPaymentSummaryDto("PAY-001", "ORD-20261118-001", 42L,
                        BigDecimal.valueOf(129.99), "USD", "FAILED", "CARD", "Insufficient funds", "2026-11-18T10:00:00"),
                new AdminPaymentSummaryDto("PAY-002", "ORD-20261118-002", 43L,
                        BigDecimal.valueOf(499.00), "USD", "FAILED", "CARD", "Gateway timeout", "2026-11-18T11:00:00")
        );

        when(paymentServiceClient.searchPayments(anyString(), anyInt(), any())).thenReturn(failedPayments);

        String result = tool.getRecentFailedPayments(5);

        assertThat(result).contains("Recent Failed Payments (2):");
        assertThat(result).contains("Payment PAY-001 | Order: ORD-20261118-001 | Amount: $129.99 USD | Method: CARD | Reason: Insufficient funds");
        assertThat(result).contains("Payment PAY-002 | Order: ORD-20261118-002 | Amount: $499.0 USD | Method: CARD | Reason: Gateway timeout");
    }

    @Test
    @DisplayName("Should return clean message when no failed payments")
    void getRecentFailedPayments_empty() {
        when(paymentServiceClient.searchPayments(anyString(), anyInt(), any())).thenReturn(Collections.emptyList());

        String result = tool.getRecentFailedPayments(5);

        assertThat(result).isEqualTo("No failed payment transactions found.");
    }

    @Test
    @DisplayName("Should format pending and failed refunds correctly")
    void getPendingRefunds_success() {
        List<AdminPaymentSummaryDto> pending = List.of(
                new AdminPaymentSummaryDto("PAY-003", "ORD-20261117-005", 44L,
                        BigDecimal.valueOf(89.50), "USD", "REFUND_FAILED", "CARD", "Gateway error 500", "2026-11-17T15:00:00")
        );

        when(paymentServiceClient.getPendingRefunds(anyInt(), any())).thenReturn(pending);

        String result = tool.getPendingRefunds(5);

        assertThat(result).contains("Pending / Failed Refunds Requiring Action (1):");
        assertThat(result).contains("Payment PAY-003 | Order: ORD-20261117-005 | Status: REFUND_FAILED | Amount: $89.5 USD | Error: Gateway error 500");
    }

    @Test
    @DisplayName("Should handle payment service exception gracefully")
    void getPaymentMetrics_handlesException() {
        when(paymentServiceClient.getPaymentMetrics(any()))
                .thenThrow(new PaymentServiceClientException("Payment service down"));

        String result = tool.getPaymentMetrics();

        assertThat(result).contains("Unable to retrieve payment metrics from Payment Service: Payment service down");
    }
}
