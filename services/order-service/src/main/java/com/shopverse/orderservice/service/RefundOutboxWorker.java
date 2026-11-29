package com.shopverse.orderservice.service;

import com.shopverse.orderservice.client.PaymentServiceClient;
import com.shopverse.orderservice.client.dto.PaymentResponseDto;
import com.shopverse.orderservice.entity.OrderRefundOutbox;
import com.shopverse.orderservice.repository.OrderRefundOutboxRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Component
@ConditionalOnProperty(name = "app.order.refund-outbox.enabled", havingValue = "true", matchIfMissing = true)
public class RefundOutboxWorker {

    private static final Logger log = LoggerFactory.getLogger(RefundOutboxWorker.class);

    private final OrderRefundOutboxRepository outboxRepository;
    private final PaymentServiceClient paymentServiceClient;

    public RefundOutboxWorker(
            OrderRefundOutboxRepository outboxRepository,
            PaymentServiceClient paymentServiceClient) {
        this.outboxRepository = outboxRepository;
        this.paymentServiceClient = paymentServiceClient;
    }

    @Scheduled(fixedDelayString = "${app.order.refund-outbox.poll-interval-ms:3000}")
    public void processRefundOutbox() {
        processPendingBatch();
    }

    public int processPendingBatch() {
        LocalDateTime now = LocalDateTime.now();
        // Claim lease: items stuck in PROCESSING past 2 minutes are eligible for recovery
        LocalDateTime staleThreshold = now.minusMinutes(2);

        List<OrderRefundOutbox> batch = outboxRepository.findReadyForDispatch(now, staleThreshold, PageRequest.of(0, 50));
        if (batch.isEmpty()) {
            return 0;
        }

        log.debug("Found {} refund outbox records ready for processing", batch.size());
        int successCount = 0;

        for (OrderRefundOutbox candidate : batch) {
            // Atomic lease claim: only one worker instance can successfully claim this record
            boolean claimed = claimRecordSafely(candidate.getId(), now, now.plusMinutes(2));
            if (!claimed) {
                log.debug("Refund outbox id={} was claimed by another worker instance. Skipping.", candidate.getId());
                continue;
            }

            OrderRefundOutbox item = outboxRepository.findById(candidate.getId()).orElse(null);
            if (item == null || !"PROCESSING".equals(item.getStatus())) {
                continue;
            }

            try {
                // Network call strictly outside database transaction
                PaymentResponseDto response = paymentServiceClient.executeInternalRefund(
                        item.getPaymentId(),
                        item.getRefundIdempotencyKey(),
                        item.getOrderNumber(),
                        item.getAmount(),
                        item.getCurrency(),
                        item.getReason()
                );

                if (response != null && response.isRefunded()) {
                    item.markSent();
                    outboxRepository.save(item);
                    successCount++;
                    log.info("Refund successfully confirmed for outbox id={}, orderNumber={}, paymentId={}",
                            item.getId(), item.getOrderNumber(), item.getPaymentId());
                } else if (response != null && response.isRefundPending()) {
                    int backoffSeconds = calculateBackoffSeconds(item.getRetryCount());
                    log.info("Refund still PENDING at provider for outbox id={}. Retrying in {}s",
                            item.getId(), backoffSeconds);
                    item.recordFailure("Refund is pending with payment provider", backoffSeconds);
                    outboxRepository.save(item);
                } else if (response != null && response.isRefundFailed()) {
                    int backoffSeconds = calculateBackoffSeconds(item.getRetryCount());
                    log.warn("Refund rejected at provider for outbox id={}: {}. Retrying in {}s",
                            item.getId(), response.failureReason(), backoffSeconds);
                    item.recordFailure(response.failureReason(), backoffSeconds);
                    outboxRepository.save(item);
                } else {
                    int backoffSeconds = calculateBackoffSeconds(item.getRetryCount());
                    String err = response != null ? response.failureReason() : "Null response from payment client";
                    log.warn("Ambiguous refund response for outbox id={}: {}. Retrying in {}s",
                            item.getId(), err, backoffSeconds);
                    item.recordFailure(err, backoffSeconds);
                    outboxRepository.save(item);
                }
            } catch (Exception ex) {
                int backoffSeconds = calculateBackoffSeconds(item.getRetryCount());
                log.error("Exception executing refund for outbox id={}: {}. Retrying in {}s",
                        item.getId(), ex.getMessage(), backoffSeconds, ex);
                item.recordFailure(ex.getMessage(), backoffSeconds);
                outboxRepository.save(item);
            }
        }
        return successCount;
    }

    @Transactional
    public boolean claimRecordSafely(Long id, LocalDateTime now, LocalDateTime processingDeadline) {
        try {
            int rowsUpdated = outboxRepository.claimRecord(id, now, processingDeadline);
            return rowsUpdated > 0;
        } catch (Exception ex) {
            log.warn("Error claiming refund outbox id={}: {}", id, ex.getMessage());
            return false;
        }
    }

    @Transactional
    public void claimBatchSafely(List<Long> ids, LocalDateTime leaseDeadline) {
        try {
            outboxRepository.claimBatch(ids, LocalDateTime.now(), leaseDeadline);
        } catch (Exception e) {
            log.warn("Error claiming refund outbox batch: {}", e.getMessage());
        }
    }

    public static int calculateBackoffSeconds(int retryCount) {
        int base = 5;
        long backoff = (long) base * (1L << Math.min(retryCount, 6)); // 5, 10, 20, 40, 80, 160, 320
        return (int) Math.min(backoff, 300L); // Capped at 5 minutes
    }
}
