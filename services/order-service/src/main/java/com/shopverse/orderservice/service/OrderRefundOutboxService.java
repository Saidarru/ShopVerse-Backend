package com.shopverse.orderservice.service;

import com.shopverse.orderservice.entity.OrderRefundOutbox;
import com.shopverse.orderservice.repository.OrderRefundOutboxRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

@Service
public class OrderRefundOutboxService {

    private static final Logger log = LoggerFactory.getLogger(OrderRefundOutboxService.class);

    private final OrderRefundOutboxRepository refundOutboxRepository;

    public OrderRefundOutboxService(OrderRefundOutboxRepository refundOutboxRepository) {
        this.refundOutboxRepository = refundOutboxRepository;
    }

    /**
     * Atomically records a refund outbox task within the caller's active database transaction.
     * Uses deterministic idempotency key REFUND-<orderNumber>-<paymentId>.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public OrderRefundOutbox scheduleRefund(
            String orderNumber,
            String paymentId,
            BigDecimal amount,
            String currency,
            String reason) {

        String refundIdempotencyKey = "REFUND-" + orderNumber + "-" + paymentId;
        log.info("Scheduling durable refund outbox: key={}, order={}, paymentId={}, amount={}",
                refundIdempotencyKey, orderNumber, paymentId, amount);

        if (refundOutboxRepository.existsByRefundIdempotencyKey(refundIdempotencyKey)) {
            log.info("Refund outbox record for key {} already exists. Skipping duplicate insert.", refundIdempotencyKey);
            return refundOutboxRepository.findByRefundIdempotencyKey(refundIdempotencyKey).orElse(null);
        }

        OrderRefundOutbox outbox = OrderRefundOutbox.create(
                orderNumber,
                paymentId,
                refundIdempotencyKey,
                amount,
                currency != null ? currency : "USD",
                reason
        );

        try {
            return refundOutboxRepository.save(outbox);
        } catch (DataIntegrityViolationException ex) {
            log.warn("Concurrent duplicate insert for refund outbox key {}: {}", refundIdempotencyKey, ex.getMessage());
            return refundOutboxRepository.findByRefundIdempotencyKey(refundIdempotencyKey).orElse(null);
        }
    }

    @Transactional(readOnly = true)
    public java.util.List<OrderRefundOutbox> getFailedRefunds() {
        return refundOutboxRepository.findByStatusOrderByCreatedAtDesc("FAILED");
    }
}

