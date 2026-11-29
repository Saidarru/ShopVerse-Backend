package com.shopverse.paymentservice.service;

import com.shopverse.paymentservice.entity.Payment;
import com.shopverse.paymentservice.entity.PaymentStatus;
import com.shopverse.paymentservice.provider.PaymentProvider;
import com.shopverse.paymentservice.provider.PaymentStatusResult;
import com.shopverse.paymentservice.repository.PaymentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.List;

@Component
@ConditionalOnProperty(name = "app.payment.refund.reconciliation.enabled", havingValue = "true", matchIfMissing = true)
public class PaymentRefundReconciliationWorker {

    private static final Logger log = LoggerFactory.getLogger(PaymentRefundReconciliationWorker.class);

    private final PaymentRepository paymentRepository;
    private final PaymentProvider paymentProvider;
    private final TransactionTemplate transactionTemplate;
    private final int reconciliationThresholdSeconds;

    public PaymentRefundReconciliationWorker(
            PaymentRepository paymentRepository,
            PaymentProvider paymentProvider,
            TransactionTemplate transactionTemplate,
            @Value("${app.payment.refund.reconciliation.threshold-seconds:30}") int reconciliationThresholdSeconds) {
        this.paymentRepository = paymentRepository;
        this.paymentProvider = paymentProvider;
        this.transactionTemplate = transactionTemplate;
        this.reconciliationThresholdSeconds = reconciliationThresholdSeconds;
    }

    @Scheduled(
            fixedDelayString = "${app.payment.refund.reconciliation.poll-interval-ms:10000}",
            initialDelayString = "${app.payment.refund.reconciliation.initial-delay-ms:10000}"
    )
    public int reconcilePendingRefundsBatch() {
        LocalDateTime cutoff = LocalDateTime.now().minusSeconds(reconciliationThresholdSeconds);
        List<Payment> candidates = paymentRepository.findPendingRefundsForReconciliation(cutoff, PageRequest.of(0, 50));

        if (candidates.isEmpty()) {
            return 0;
        }

        log.debug("Found {} pending refund(s) eligible for reconciliation", candidates.size());
        int processedCount = 0;

        for (Payment candidate : candidates) {
            String paymentId = candidate.getPaymentId();
            String refundTxnId = candidate.getRefundTransactionId();
            String gatewayPaymentId = candidate.getGatewayPaymentId() != null
                    ? candidate.getGatewayPaymentId()
                    : candidate.getProviderTransactionId();

            PaymentStatusResult statusResult;
            try {
                // 1. External query to provider outside database transaction (Never issue duplicate refund)
                statusResult = paymentProvider.fetchRefundStatus(refundTxnId, gatewayPaymentId);
            } catch (Exception ex) {
                log.warn("Error querying refund status for payment {}: {}. Retaining REFUND_PENDING.", paymentId, ex.getMessage());
                statusResult = PaymentStatusResult.unknown(null, gatewayPaymentId, "Provider query error: " + ex.getMessage());
            }

            // 2. Apply transition inside short transaction
            boolean transitioned = applyReconciliationResult(candidate.getId(), paymentId, statusResult);
            if (transitioned) {
                processedCount++;
            }
        }

        return processedCount;
    }

    private boolean applyReconciliationResult(Long dbId, String paymentId, PaymentStatusResult statusResult) {
        try {
            if (transactionTemplate != null) {
                return Boolean.TRUE.equals(transactionTemplate.execute(status -> doApplyTransition(dbId, paymentId, statusResult)));
            } else {
                return doApplyTransition(dbId, paymentId, statusResult);
            }
        } catch (Exception ex) {
            log.error("Failed to persist refund reconciliation for payment {}: {}", paymentId, ex.getMessage(), ex);
            return false;
        }
    }

    private boolean doApplyTransition(Long dbId, String paymentId, PaymentStatusResult statusResult) {
        Payment payment = dbId != null
                ? paymentRepository.findById(dbId).orElse(null)
                : paymentRepository.findByPaymentId(paymentId).orElse(null);

        if (payment == null) {
            log.warn("Payment {} not found for refund reconciliation", paymentId);
            return false;
        }

        if (payment.getStatus() != PaymentStatus.REFUND_PENDING) {
            log.info("Payment {} no longer in REFUND_PENDING (status={}). Skipping reconciliation.", paymentId, payment.getStatus());
            return true;
        }

        payment.setLastReconciledAt(LocalDateTime.now());

        if (statusResult != null && statusResult.status() == PaymentStatus.SUCCESS) {
            log.info("Refund confirmed by provider for payment {}. Updating to REFUNDED.", paymentId);
            payment.markRefunded(statusResult.gatewayPaymentId() != null ? statusResult.gatewayPaymentId() : payment.getRefundTransactionId());
            paymentRepository.saveAndFlush(payment);
            return true;
        } else if (statusResult != null && statusResult.status() == PaymentStatus.DECLINED) {
            log.warn("Refund definitively DECLINED by provider for payment {}: {}. Updating to REFUND_FAILED.",
                    paymentId, statusResult.failureReason());
            payment.markRefundFailed(statusResult.failureReason());
            paymentRepository.saveAndFlush(payment);
            return true;
        } else {
            // UNKNOWN / TIMEOUT / PENDING -> retain REFUND_PENDING
            log.info("Refund status for payment {} is still UNKNOWN/PENDING on provider. Retaining REFUND_PENDING.", paymentId);
            paymentRepository.saveAndFlush(payment);
            return false;
        }
    }
}

