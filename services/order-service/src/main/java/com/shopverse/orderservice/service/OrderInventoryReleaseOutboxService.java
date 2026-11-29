package com.shopverse.orderservice.service;

import com.shopverse.orderservice.entity.OrderInventoryReleaseOutbox;
import com.shopverse.orderservice.repository.OrderInventoryReleaseOutboxRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Service
public class OrderInventoryReleaseOutboxService {

    private static final Logger log = LoggerFactory.getLogger(OrderInventoryReleaseOutboxService.class);

    private final OrderInventoryReleaseOutboxRepository releaseOutboxRepository;

    public OrderInventoryReleaseOutboxService(OrderInventoryReleaseOutboxRepository releaseOutboxRepository) {
        this.releaseOutboxRepository = releaseOutboxRepository;
    }

    /**
     * Atomically records an inventory release task within the caller's active database transaction.
     * Uses deterministic idempotency key RELEASE-<orderNumber>-<reservationId>.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public OrderInventoryReleaseOutbox scheduleRelease(
            String orderNumber,
            String reservationId,
            String reason) {

        String releaseIdempotencyKey = "RELEASE-" + orderNumber + "-" + reservationId;
        log.info("Scheduling durable inventory release outbox: key={}, order={}, reservationId={}",
                releaseIdempotencyKey, orderNumber, reservationId);

        if (releaseOutboxRepository.existsByReleaseIdempotencyKey(releaseIdempotencyKey)) {
            log.info("Inventory release outbox record for key {} already exists. Skipping duplicate insert.", releaseIdempotencyKey);
            return releaseOutboxRepository.findByReleaseIdempotencyKey(releaseIdempotencyKey).orElse(null);
        }

        OrderInventoryReleaseOutbox outbox = OrderInventoryReleaseOutbox.create(
                orderNumber,
                reservationId,
                releaseIdempotencyKey,
                reason
        );

        try {
            return releaseOutboxRepository.save(outbox);
        } catch (DataIntegrityViolationException ex) {
            log.warn("Concurrent duplicate insert for inventory release outbox key {}: {}", releaseIdempotencyKey, ex.getMessage());
            return releaseOutboxRepository.findByReleaseIdempotencyKey(releaseIdempotencyKey).orElse(null);
        }
    }

    @Transactional
    public void markCompleted(Long id) {
        Optional<OrderInventoryReleaseOutbox> opt = releaseOutboxRepository.findById(id);
        if (opt.isPresent()) {
            OrderInventoryReleaseOutbox outbox = opt.get();
            outbox.markCompleted();
            releaseOutboxRepository.save(outbox);
            log.info("Inventory release outbox id={} marked COMPLETED", id);
        }
    }

    @Transactional
    public void markCompletedByReservationId(String reservationId) {
        Optional<OrderInventoryReleaseOutbox> opt = releaseOutboxRepository.findByReservationId(reservationId);
        if (opt.isPresent()) {
            OrderInventoryReleaseOutbox outbox = opt.get();
            if (!"COMPLETED".equals(outbox.getStatus())) {
                outbox.markCompleted();
                releaseOutboxRepository.save(outbox);
                log.info("Inventory release outbox for reservationId={} marked COMPLETED", reservationId);
            }
        }
    }

    @Transactional(readOnly = true)
    public List<OrderInventoryReleaseOutbox> getFailedReleases() {
        return releaseOutboxRepository.findByStatusOrderByCreatedAtDesc("FAILED");
    }
}

