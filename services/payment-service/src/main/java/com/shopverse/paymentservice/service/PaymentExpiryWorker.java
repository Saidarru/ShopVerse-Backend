package com.shopverse.paymentservice.service;

import com.shopverse.paymentservice.entity.Payment;
import com.shopverse.paymentservice.entity.PaymentStatus;
import com.shopverse.paymentservice.provider.PaymentProvider;
import com.shopverse.paymentservice.provider.PaymentStatusResult;
import com.shopverse.paymentservice.repository.PaymentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.List;

@Component
@ConditionalOnProperty(name = "app.payment.expiry.enabled", havingValue = "true", matchIfMissing = true)
public class PaymentExpiryWorker {

    private static final Logger log = LoggerFactory.getLogger(PaymentExpiryWorker.class);

    private final PaymentRepository paymentRepository;
    private final PaymentProvider paymentProvider;
    private final PaymentOutboxService outboxService;
    private final TransactionTemplate transactionTemplate;

    @Autowired
    public PaymentExpiryWorker(
            PaymentRepository paymentRepository,
            PaymentProvider paymentProvider,
            PaymentOutboxService outboxService,
            @Autowired(required = false) PlatformTransactionManager transactionManager) {
        this.paymentRepository = paymentRepository;
        this.paymentProvider = paymentProvider;
        this.outboxService = outboxService;
        this.transactionTemplate = transactionManager != null ? new TransactionTemplate(transactionManager) : null;
    }

    public PaymentExpiryWorker(
            PaymentRepository paymentRepository,
            PaymentProvider paymentProvider,
            PaymentOutboxService outboxService) {
        this(paymentRepository, paymentProvider, outboxService, null);
    }

    @Scheduled(fixedDelayString = "${app.payment.expiry.poll-interval-ms:30000}")
    public void sweepExpiredPayments() {
        processExpiredPaymentsBatch();
    }

    /**
     * Non-transactional batch processor:
     * 1. Fetches bounded batch of eligible overdue payments.
     * 2. Queries payment provider outside database transaction.
     * 3. Starts a short transaction to reload, re-verify state, persist guarded transition,
     *    and write the outbox event atomically.
     * 4. Safely handles OptimisticLockingFailureException without overwriting concurrent webhook results.
     */
    public int processExpiredPaymentsBatch() {
        LocalDateTime now = LocalDateTime.now();
        List<Payment> overduePayments = paymentRepository.findTop50ByStatusInAndPaymentDeadlineBeforeOrderByPaymentDeadlineAsc(
                List.of(PaymentStatus.CREATED, PaymentStatus.PENDING),
                now
        );

        if (overduePayments.isEmpty()) {
            return 0;
        }

        log.info("Found {} overdue payment sessions to reconcile/expire", overduePayments.size());
        int processedCount = 0;

        for (Payment candidate : overduePayments) {
            try {
                // 1. Snapshot gateway IDs
                String gatewayOrderId = candidate.getGatewayOrderId();
                String gatewayPaymentId = candidate.getGatewayPaymentId();
                String paymentId = candidate.getPaymentId();
                Long paymentDbId = candidate.getId();

                // 2. Query provider OUTSIDE database transaction
                PaymentStatusResult statusResult;
                try {
                    statusResult = paymentProvider.fetchPaymentStatus(gatewayOrderId, gatewayPaymentId);
                } catch (Exception ex) {
                    log.warn("Payment provider query error for payment {}: {}. Treating as inconclusive.", paymentId, ex.getMessage());
                    statusResult = PaymentStatusResult.unknown(gatewayOrderId, gatewayPaymentId, "Provider error: " + ex.getMessage());
                }

                // 3. Apply guarded transition inside a short transaction
                boolean transitioned = executeGuardedTransitionWithRetry(paymentDbId, paymentId, statusResult);
                if (transitioned) {
                    processedCount++;
                }
            } catch (Exception ex) {
                log.error("Failed to process overdue payment {}: {}", candidate.getPaymentId(), ex.getMessage(), ex);
            }
        }
        return processedCount;
    }

    private boolean executeGuardedTransitionWithRetry(Long paymentDbId, String paymentId, PaymentStatusResult statusResult) {
        try {
            if (transactionTemplate != null) {
                return Boolean.TRUE.equals(transactionTemplate.execute(status -> applyGuardedTransition(paymentDbId, paymentId, statusResult)));
            } else {
                return applyGuardedTransition(paymentDbId, paymentId, statusResult);
            }
        } catch (OptimisticLockingFailureException ole) {
            log.warn("Optimistic lock conflict on payment {}. Reloading latest state to inspect concurrent updates.", paymentId);
            Payment latest = paymentDbId != null
                    ? paymentRepository.findById(paymentDbId).orElse(null)
                    : paymentRepository.findByPaymentId(paymentId).orElse(null);

            if (latest != null && latest.getStatus() == PaymentStatus.SUCCESS) {
                log.info("Payment {} was confirmed as SUCCESS by concurrent webhook/verification. Conflict resolved safely without overwrite.", paymentId);
                return true;
            } else if (latest != null && (latest.getStatus() == PaymentStatus.EXPIRED || latest.getStatus() == PaymentStatus.DECLINED || latest.getStatus() == PaymentStatus.REFUNDED)) {
                log.info("Payment {} already transitioned to terminal state {}. Conflict resolved safely.", paymentId, latest.getStatus());
                return true;
            } else {
                log.warn("Payment {} still pending after optimistic lock conflict. Will be retried on next sweep.", paymentId);
                return false;
            }
        }
    }

    private boolean applyGuardedTransition(Long paymentDbId, String paymentId, PaymentStatusResult statusResult) {
        Payment payment = paymentDbId != null
                ? paymentRepository.findById(paymentDbId).orElse(null)
                : paymentRepository.findByPaymentId(paymentId).orElse(null);

        if (payment == null) {
            log.warn("Payment record not found for id={}", paymentId);
            return false;
        }

        // Recheck current state: Never overwrite terminal status (especially SUCCESS)
        if (payment.getStatus() == PaymentStatus.SUCCESS) {
            log.info("Payment {} already in SUCCESS state (e.g. from webhook). Skipping expiry.", payment.getPaymentId());
            return true;
        }
        if (payment.getStatus() == PaymentStatus.EXPIRED || payment.getStatus() == PaymentStatus.DECLINED
                || payment.getStatus() == PaymentStatus.REFUNDED || payment.getStatus() == PaymentStatus.REFUND_PENDING) {
            log.info("Payment {} already in terminal/refund state {}. Skipping expiry.", payment.getPaymentId(), payment.getStatus());
            return true;
        }

        // Recheck deadline
        if (payment.getPaymentDeadline() != null && payment.getPaymentDeadline().isAfter(LocalDateTime.now())) {
            log.info("Payment {} deadline is in the future. Skipping expiry.", payment.getPaymentId());
            return false;
        }

        if (statusResult.status() == PaymentStatus.SUCCESS) {
            log.info("Overdue payment {} resolved to SUCCESS on gateway. Updating status.", payment.getPaymentId());
            payment.markSuccess(statusResult.gatewayPaymentId(), statusResult.gatewayPaymentId());
            Payment saved = paymentRepository.saveAndFlush(payment);
            if (outboxService != null) {
                outboxService.scheduleNotification(
                        saved.getOrderNumber(),
                        PaymentStatus.SUCCESS,
                        saved.getPaymentId(),
                        statusResult.gatewayPaymentId(),
                        null
                );
            }
            return true;
        } else if (statusResult.status() == PaymentStatus.DECLINED) {
            log.info("Overdue payment {} was DECLINED on gateway. Updating status.", payment.getPaymentId());
            payment.markDeclined(statusResult.failureReason());
            Payment saved = paymentRepository.saveAndFlush(payment);
            if (outboxService != null) {
                outboxService.scheduleNotification(
                        saved.getOrderNumber(),
                        PaymentStatus.DECLINED,
                        saved.getPaymentId(),
                        saved.getGatewayPaymentId(),
                        statusResult.failureReason()
                );
            }
            return true;
        } else if (statusResult.status() == PaymentStatus.PENDING) {
            log.info("Overdue payment {} remained unpaid past deadline on gateway. Marking EXPIRED.", payment.getPaymentId());
            payment.markExpired("Payment session expired past 5-minute deadline");
            Payment saved = paymentRepository.saveAndFlush(payment);
            if (outboxService != null) {
                outboxService.scheduleNotification(
                        saved.getOrderNumber(),
                        PaymentStatus.EXPIRED,
                        saved.getPaymentId(),
                        saved.getGatewayPaymentId(),
                        "Payment session expired past 5-minute deadline"
                );
            }
            return true;
        } else {
            // UNKNOWN or timeout: inconclusive! Never expire or decline merely because provider is unavailable.
            log.warn("Gateway status for payment {} is UNKNOWN or timed out. Preserving pending status and recording reconciliation.",
                    payment.getPaymentId());
            payment.recordReconciliation();
            paymentRepository.saveAndFlush(payment);
            return false;
        }
    }
}
