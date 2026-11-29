package com.shopverse.paymentservice.provider;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.UUID;

@Component
@ConditionalOnProperty(name = "app.payment.provider", havingValue = "mock", matchIfMissing = true)
public class MockPaymentProvider implements PaymentProvider {

    private static final Logger log = LoggerFactory.getLogger(MockPaymentProvider.class);

    private final String defaultOutcome;

    public MockPaymentProvider(@Value("${app.payment.mock.outcome:SUCCESS}") String defaultOutcome) {
        this.defaultOutcome = defaultOutcome;
    }

    @Override
    public PaymentProviderResult charge(ChargeCommand command) {
        String outcome = (command.outcomeOverride() != null && !command.outcomeOverride().isBlank())
                ? command.outcomeOverride().toUpperCase().trim()
                : this.defaultOutcome.toUpperCase().trim();

        log.info("MockPaymentProvider: processing charge for order={}, amount={} {}, outcome={}",
                command.orderNumber(), command.amount(), command.currency(), outcome);

        return switch (outcome) {
            case "SUCCESS" -> {
                String txnId = "TXN-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
                yield PaymentProviderResult.success(txnId);
            }
            case "DECLINED" -> PaymentProviderResult.declined("Card was declined: Insufficient funds or invalid card status");
            case "TIMEOUT", "UNKNOWN" -> PaymentProviderResult.unknown("Payment gateway timed out or transaction status unknown");
            default -> {
                log.warn("MockPaymentProvider: unrecognized outcome '{}', defaulting to SUCCESS", outcome);
                yield PaymentProviderResult.success("TXN-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
            }
        };
    }

    @Override
    public PaymentProviderResult refund(RefundCommand command) {
        log.info("MockPaymentProvider: processing refund for paymentId={}, providerTxnId={}, amount={}",
                command.paymentId(), command.providerTransactionId(), command.amount());
        String refundTxnId = "REF-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        return PaymentProviderResult.success(refundTxnId);
    }

    @Override
    public PaymentSessionResult createSession(SessionCreateCommand command) {
        log.info("MockPaymentProvider: creating session for order={}, amount={} {}",
                command.orderNumber(), command.amount(), command.currency());
        String mockGatewayOrderId = "order_mock_" + UUID.randomUUID().toString().replace("-", "").substring(0, 14);
        LocalDateTime deadline = LocalDateTime.now().plusMinutes(5);
        return PaymentSessionResult.success(mockGatewayOrderId, command.amount(), command.currency(), deadline);
    }

    @Override
    public boolean verifyPaymentSignature(String gatewayOrderId, String gatewayPaymentId, String signature) {
        if (signature == null || signature.isBlank()) {
            return false;
        }
        if (signature.startsWith("mock_invalid") || "invalid_signature".equals(signature)) {
            log.warn("MockPaymentProvider: signature verification failed for mock signature: {}", signature);
            return false;
        }
        return true;
    }

    @Override
    public boolean verifyWebhookSignature(byte[] rawPayload, String signature) {
        if (signature != null && signature.startsWith("mock_invalid")) {
            log.warn("MockPaymentProvider: webhook signature verification failed for mock signature: {}", signature);
            return false;
        }
        return true;
    }

    @Override
    public PaymentStatusResult fetchPaymentStatus(String gatewayOrderId, String gatewayPaymentId) {
        log.info("MockPaymentProvider: fetching status for gatewayOrderId={}, gatewayPaymentId={}",
                gatewayOrderId, gatewayPaymentId);
        String outcome = this.defaultOutcome.toUpperCase().trim();
        return switch (outcome) {
            case "SUCCESS" -> PaymentStatusResult.success(
                    gatewayOrderId,
                    gatewayPaymentId != null ? gatewayPaymentId : "pay_mock_" + UUID.randomUUID().toString().substring(0, 8)
            );
            case "DECLINED" -> PaymentStatusResult.declined(gatewayOrderId, gatewayPaymentId, "Mock payment was declined");
            default -> PaymentStatusResult.unknown(gatewayOrderId, gatewayPaymentId, "Mock payment status unknown");
        };
    }

    @Override
    public PaymentStatusResult fetchRefundStatus(String refundTransactionId, String gatewayPaymentId) {
        log.info("MockPaymentProvider: fetching refund status for refundTxnId={}, gatewayPaymentId={}",
                refundTransactionId, gatewayPaymentId);
        String outcome = this.defaultOutcome.toUpperCase().trim();
        return switch (outcome) {
            case "DECLINED" -> PaymentStatusResult.declined(null, gatewayPaymentId, "Mock refund was declined");
            case "PENDING" -> PaymentStatusResult.pending(null, gatewayPaymentId);
            case "UNKNOWN" -> PaymentStatusResult.unknown(null, gatewayPaymentId, "Mock refund status unknown");
            default -> PaymentStatusResult.success(null, gatewayPaymentId);
        };
    }
}
