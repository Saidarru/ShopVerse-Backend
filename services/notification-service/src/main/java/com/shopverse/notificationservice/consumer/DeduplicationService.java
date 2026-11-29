package com.shopverse.notificationservice.consumer;

import com.shopverse.notificationservice.entity.NotificationProcessedEvent;
import com.shopverse.notificationservice.repository.NotificationProcessedEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * Persistent deduplication service backed by the Notification Service relational database.
 * Replaces the ephemeral in-memory cache to guarantee that restarts, rebalances, and retries
 * never dispatch redundant emails for already processed events.
 */
@Service
public class DeduplicationService {

    private static final Logger log = LoggerFactory.getLogger(DeduplicationService.class);

    private final NotificationProcessedEventRepository repository;
    private final TransactionTemplate transactionTemplate;

    public DeduplicationService(
            NotificationProcessedEventRepository repository,
            PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.transactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * Atomically attempts to acquire a processing lock for the given event in an isolated transaction.
     *
     * @param eventId   unique event identifier
     * @param eventType type of the event (e.g. USER_REGISTERED, ORDER_CREATED)
     * @return true if the event was acquired for processing, false if duplicate or currently in progress
     */
    public boolean tryAcquire(String eventId, String eventType) {
        if (eventId == null || eventId.isBlank()) {
            return false;
        }

        try {
            return Boolean.TRUE.equals(transactionTemplate.execute(status -> {
                Optional<NotificationProcessedEvent> opt = repository.findByEventId(eventId);
                if (opt.isPresent()) {
                    NotificationProcessedEvent existing = opt.get();

                    // Already successfully completed -> strict duplicate rejection
                    if (NotificationProcessedEvent.STATUS_COMPLETED.equals(existing.getStatus())) {
                        log.info("Duplicate event detected: eventId={} is already COMPLETED. Skipping redundant processing.", eventId);
                        return false;
                    }

                    // In-flight processing by another thread/consumer within the last 5 minutes -> reject concurrent execution
                    if (NotificationProcessedEvent.STATUS_PROCESSING.equals(existing.getStatus())) {
                        if (existing.getCreatedAt().isAfter(LocalDateTime.now().minusMinutes(5))) {
                            log.info("Event eventId={} is currently in PROCESSING by another consumer thread. Skipping concurrent execution.", eventId);
                            return false;
                        }
                    }

                    // Stale PROCESSING or previously FAILED -> reclaim for bounded retry
                    int reclaimed = repository.reclaimFailedEvent(eventId);
                    if (reclaimed > 0) {
                        log.info("Reclaimed FAILED event eventId={} for retry processing.", eventId);
                        return true;
                    }

                    existing.markProcessing();
                    repository.saveAndFlush(existing);
                    log.info("Reclaimed stale PROCESSING event eventId={} for retry processing.", eventId);
                    return true;
                }

                // New event: attempt atomic insert
                try {
                    NotificationProcessedEvent record = NotificationProcessedEvent.create(eventId, eventType != null ? eventType : "UNKNOWN");
                    repository.saveAndFlush(record);
                    log.debug("Acquired event processing lease: eventId={}, eventType={}", eventId, eventType);
                    return true;
                } catch (Exception ex) {
                    status.setRollbackOnly();
                    log.info("Concurrent insert conflict on eventId={}. Another consumer claimed the lease.", eventId);
                    return false;
                }
            }));
        } catch (Exception ex) {
            log.info("Concurrent transaction contention on tryAcquire for eventId={}. Returning unacquired.", eventId);
            return false;
        }
    }

    /**
     * Marks an event as successfully completed in persistent storage.
     * Must be invoked strictly AFTER the email transmission succeeds.
     *
     * @param eventId unique event identifier
     */
    public void markCompleted(String eventId) {
        if (eventId == null || eventId.isBlank()) {
            return;
        }
        transactionTemplate.executeWithoutResult(status -> {
            repository.findByEventId(eventId).ifPresent(record -> {
                record.markCompleted();
                repository.saveAndFlush(record);
                log.info("Persistently marked eventId={} as COMPLETED.", eventId);
            });
        });
    }

    /**
     * Marks an event as failed in persistent storage to allow bounded Kafka redelivery.
     *
     * @param eventId unique event identifier
     * @param error   failure reason/message
     */
    public void markFailed(String eventId, String error) {
        if (eventId == null || eventId.isBlank()) {
            return;
        }
        transactionTemplate.executeWithoutResult(status -> {
            repository.findByEventId(eventId).ifPresent(record -> {
                record.markFailed(error);
                repository.saveAndFlush(record);
                log.warn("Persistently marked eventId={} as FAILED: {}", eventId, error);
            });
        });
    }

    /**
     * Checks if an event is already COMPLETED.
     */
    public boolean isDuplicate(String eventId) {
        if (eventId == null || eventId.isBlank()) {
            return false;
        }
        return repository.existsByEventIdAndStatus(eventId, NotificationProcessedEvent.STATUS_COMPLETED);
    }

    /**
     * Backward-compatible helper method.
     * Returns true if already completed or cannot acquire; false if newly acquired for processing.
     */
    public boolean isDuplicateOrMark(String eventId) {
        return !tryAcquire(eventId, "UNKNOWN");
    }

    /**
     * Backward-compatible helper method.
     */
    public void markProcessed(String eventId) {
        markCompleted(eventId);
    }

    /**
     * Backward-compatible helper method.
     */
    public void unmark(String eventId) {
        markFailed(eventId, "Unmarked for retry");
    }

    /**
     * Clears all deduplication records (for test cleanup).
     */
    public void clear() {
        transactionTemplate.executeWithoutResult(status -> repository.deleteAll());
    }
}
