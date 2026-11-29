package com.shopverse.aiservice.tool.admin;

import com.shopverse.aiservice.client.PaymentServiceClient;
import com.shopverse.aiservice.client.dto.AdminPaymentMetricsDto;
import com.shopverse.aiservice.client.dto.AdminPaymentSummaryDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * Administrative read-only tool providing financial payment metrics, failed payment
 * triage, and pending refund monitoring to the ShopVerse Admin AI Agent.
 *
 * Strictly read-only; never triggers charges or modifies payment records.
 */
@Component
public class AdminBusinessPaymentTool {

    private static final Logger log = LoggerFactory.getLogger(AdminBusinessPaymentTool.class);

    private final PaymentServiceClient paymentServiceClient;

    public AdminBusinessPaymentTool(PaymentServiceClient paymentServiceClient) {
        this.paymentServiceClient = paymentServiceClient;
    }

    @Tool(description = "Retrieve aggregate financial payment metrics: total payments, success count, pending count, declined count, refund pending count, refund failed count, refunded count, and captured/refunded volume by currency.")
    public String getPaymentMetrics() {
        String adminJwt = resolveAdminJwt();
        try {
            Optional<AdminPaymentMetricsDto> metricsOpt = paymentServiceClient.getPaymentMetrics(adminJwt);
            if (metricsOpt.isEmpty()) {
                return "Payment metrics are currently unavailable.";
            }

            AdminPaymentMetricsDto m = metricsOpt.get();
            StringBuilder sb = new StringBuilder();
            sb.append("Payment Financial & Operational Metrics:\n");
            sb.append(String.format("- Total Payments: %d (Success: %d, Pending: %d, Declined: %d)\n",
                    m.totalPayments(), m.successPayments(), m.pendingPayments(), m.declinedPayments()));
            sb.append(String.format("- Refund Lifecycle: Fully Refunded: %d | Refund Pending: %d | Refund Failed: %d\n",
                    m.refundedPayments(), m.refundPendingPayments(), m.refundFailedPayments()));

            if (m.totalsByCurrency() != null && !m.totalsByCurrency().isEmpty()) {
                sb.append("Currency Payment Volumes:\n");
                for (AdminPaymentMetricsDto.AdminCurrencyPaymentMetricsDto c : m.totalsByCurrency()) {
                    sb.append(String.format("  * %s: Captured $%s | Refunded $%s (%d payments)\n",
                            c.currency(), c.capturedVolume(), c.refundedVolume(), c.paymentCount()));
                }
            }

            return sb.toString().trim();
        } catch (Exception ex) {
            log.error("Failed to retrieve payment metrics: {}", ex.getMessage());
            return "Unable to retrieve payment metrics from Payment Service: " + ex.getMessage();
        }
    }

    @Tool(description = "Retrieve recent failed payment transactions requiring operational investigation or review. Returns up to 20 payments.")
    public String getRecentFailedPayments(
            @ToolParam(description = "Maximum failed payments to return (1-20, default 10)", required = false)
            Integer limit) {

        String adminJwt = resolveAdminJwt();
        int effectiveLimit = (limit == null || limit <= 0) ? 10 : Math.min(limit, 20);

        try {
            List<AdminPaymentSummaryDto> payments = paymentServiceClient.searchPayments("FAILED", effectiveLimit, adminJwt);
            if (payments == null || payments.isEmpty()) {
                return "No failed payment transactions found.";
            }

            StringBuilder sb = new StringBuilder();
            sb.append(String.format("Recent Failed Payments (%d):\n", payments.size()));
            for (int i = 0; i < payments.size(); i++) {
                AdminPaymentSummaryDto p = payments.get(i);
                sb.append(String.format("%d. Payment %s | Order: %s | Amount: $%s %s | Method: %s | Reason: %s\n",
                        i + 1,
                        p.paymentId(),
                        p.orderNumber() != null ? p.orderNumber() : "N/A",
                        p.amount(),
                        p.currency() != null ? p.currency() : "USD",
                        p.paymentMethod() != null ? p.paymentMethod() : "CARD",
                        p.failureReason() != null ? p.failureReason() : "Payment gateway failure"));
            }

            return sb.toString().trim();
        } catch (Exception ex) {
            log.error("Failed to retrieve failed payments: {}", ex.getMessage());
            return "Unable to retrieve failed payments from Payment Service: " + ex.getMessage();
        }
    }

    @Tool(description = "Retrieve payments currently awaiting refund processing or in refund failure state (REFUND_PENDING or REFUND_FAILED). Returns up to 20 payments.")
    public String getPendingRefunds(
            @ToolParam(description = "Maximum records to return (1-20, default 10)", required = false)
            Integer limit) {

        String adminJwt = resolveAdminJwt();
        int effectiveLimit = (limit == null || limit <= 0) ? 10 : Math.min(limit, 20);

        try {
            List<AdminPaymentSummaryDto> refunds = paymentServiceClient.getPendingRefunds(effectiveLimit, adminJwt);
            if (refunds == null || refunds.isEmpty()) {
                return "No pending or failed refunds currently require attention.";
            }

            StringBuilder sb = new StringBuilder();
            sb.append(String.format("Pending / Failed Refunds Requiring Action (%d):\n", refunds.size()));
            for (int i = 0; i < refunds.size(); i++) {
                AdminPaymentSummaryDto r = refunds.get(i);
                sb.append(String.format("%d. Payment %s | Order: %s | Status: %s | Amount: $%s %s | Error: %s\n",
                        i + 1,
                        r.paymentId(),
                        r.orderNumber() != null ? r.orderNumber() : "N/A",
                        r.status(),
                        r.amount(),
                        r.currency() != null ? r.currency() : "USD",
                        r.failureReason() != null ? r.failureReason() : "None"));
            }

            return sb.toString().trim();
        } catch (Exception ex) {
            log.error("Failed to retrieve pending refunds: {}", ex.getMessage());
            return "Unable to retrieve pending refunds from Payment Service: " + ex.getMessage();
        }
    }

    private String resolveAdminJwt() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) {
            return null;
        }
        if (auth.getPrincipal() instanceof Jwt jwt) {
            return jwt.getTokenValue();
        }
        if (auth instanceof JwtAuthenticationToken jat) {
            return jat.getToken().getTokenValue();
        }
        if (auth.getCredentials() instanceof String cred && !cred.isBlank() && !"n/a".equals(cred)) {
            return cred;
        }
        return null;
    }
}
