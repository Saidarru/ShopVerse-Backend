package com.shopverse.orderservice.service;

import com.shopverse.orderservice.client.ProductInventoryClient;
import com.shopverse.orderservice.client.dto.ReservationResponse;
import com.shopverse.orderservice.entity.OrderInventoryReleaseOutbox;
import com.shopverse.orderservice.repository.OrderInventoryReleaseOutboxRepository;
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
@ConditionalOnProperty(name = "app.order.inventory-release-outbox.enabled", havingValue = "true", matchIfMissing = true)
public class InventoryReleaseOutboxWorker {

    private static final Logger log = LoggerFactory.getLogger(InventoryReleaseOutboxWorker.class);

    private final OrderInventoryReleaseOutboxRepository releaseOutboxRepository;
    private final ProductInventoryClient inventoryClient;

    public InventoryReleaseOutboxWorker(
            OrderInventoryReleaseOutboxRepository releaseOutboxRepository,
            ProductInventoryClient inventoryClient) {
        this.releaseOutboxRepository = releaseOutboxRepository;
        this.inventoryClient = inventoryClient;
    }

    @Scheduled(fixedDelayString = "${app.order.inventory-release-outbox.poll-interval-ms:3000}")
    public void processInventoryReleaseOutbox() {
        processPendingBatch();
    }

    public int processPendingBatch() {
        LocalDateTime now = LocalDateTime.now();
        // Claim lease: items stuck in PROCESSING past 2 minutes are eligible for recovery
        LocalDateTime staleThreshold = now.minusMinutes(2);

        List<OrderInventoryReleaseOutbox> batch = releaseOutboxRepository.findReadyForDispatch(now, staleThreshold, PageRequest.of(0, 50));
        if (batch.isEmpty()) {
            return 0;
        }

        log.debug("Found {} inventory release outbox records ready for processing", batch.size());
        int successCount = 0;

        for (OrderInventoryReleaseOutbox candidate : batch) {
            // Atomic lease claim: only one worker instance can successfully claim this record
            boolean claimed = claimRecordSafely(candidate.getId(), now, now.plusMinutes(2));
            if (!claimed) {
                log.debug("Inventory release outbox id={} was claimed by another worker instance. Skipping.", candidate.getId());
                continue;
            }

            OrderInventoryReleaseOutbox item = releaseOutboxRepository.findById(candidate.getId()).orElse(null);
            if (item == null || !"PROCESSING".equals(item.getStatus())) {
                continue;
            }

            try {
                // Network call strictly outside database transaction
                ReservationResponse response = inventoryClient.release(item.getReservationId(), item.getReason());

                if (response != null) {
                    item.markCompleted();
                    releaseOutboxRepository.save(item);
                    successCount++;
                    log.info("Inventory release confirmed for outbox id={}, order={}, reservationId={}",
                            item.getId(), item.getOrderNumber(), item.getReservationId());
                } else {
                    int backoffSeconds = calculateBackoffSeconds(item.getRetryCount());
                    item.recordFailure("Failed to release reservation in Product Service", backoffSeconds);
                    releaseOutboxRepository.save(item);
                    log.warn("Inventory release failed for outbox id={}, reservationId={}. Retrying in {}s",
                            item.getId(), item.getReservationId(), backoffSeconds);
                }
            } catch (Exception ex) {
                int backoffSeconds = calculateBackoffSeconds(item.getRetryCount());
                item.recordFailure("Error contacting Product Service: " + ex.getMessage(), backoffSeconds);
                releaseOutboxRepository.save(item);
                log.error("Exception during inventory release for outbox id={}, reservationId={}: {}",
                        item.getId(), item.getReservationId(), ex.getMessage());
            }
        }

        return successCount;
    }

    @Transactional
    public boolean claimRecordSafely(Long id, LocalDateTime now, LocalDateTime deadline) {
        try {
            return releaseOutboxRepository.claimRecord(id, now, deadline) > 0;
        } catch (Exception ex) {
            log.warn("Failed to claim inventory release outbox id={}: {}", id, ex.getMessage());
            return false;
        }
    }

    private int calculateBackoffSeconds(int retryCount) {
        return Math.min(300, (int) Math.pow(2, Math.min(retryCount, 8)) * 2);
    }
}

