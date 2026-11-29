package com.shopverse.notificationservice.consumer;

import com.shopverse.notificationservice.entity.NotificationProcessedEvent;
import com.shopverse.notificationservice.repository.NotificationProcessedEventRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class DeduplicationServiceTest {

    @Autowired
    private DeduplicationService deduplicationService;

    @Autowired
    private NotificationProcessedEventRepository repository;

    @BeforeEach
    void setUp() {
        repository.deleteAll();
    }

    @AfterEach
    void tearDown() {
        repository.deleteAll();
    }

    @Test
    @DisplayName("tryAcquire: returns true on first attempt, false on concurrent/duplicate attempt")
    void tryAcquire_DetectsDuplicates() {
        String eventId = "evt-unique-001";

        boolean firstAcquire = deduplicationService.tryAcquire(eventId, "USER_REGISTERED");
        assertThat(firstAcquire).isTrue();

        // Second attempt while in PROCESSING should be rejected
        boolean secondAcquire = deduplicationService.tryAcquire(eventId, "USER_REGISTERED");
        assertThat(secondAcquire).isFalse();

        // Mark completed
        deduplicationService.markCompleted(eventId);

        // Third attempt after COMPLETED must also be strictly rejected
        boolean thirdAcquire = deduplicationService.tryAcquire(eventId, "USER_REGISTERED");
        assertThat(thirdAcquire).isFalse();
    }

    @Test
    @DisplayName("tryAcquire: handles distinct event IDs independently in persistent storage")
    void tryAcquire_DistinctEventIds() {
        assertThat(deduplicationService.tryAcquire("evt-001", "USER_REGISTERED")).isTrue();
        assertThat(deduplicationService.tryAcquire("evt-002", "USER_REGISTERED")).isTrue();
        assertThat(deduplicationService.tryAcquire("evt-003", "ORDER_CREATED")).isTrue();

        deduplicationService.markCompleted("evt-001");
        deduplicationService.markCompleted("evt-002");

        assertThat(deduplicationService.tryAcquire("evt-001", "USER_REGISTERED")).isFalse();
        assertThat(deduplicationService.tryAcquire("evt-002", "USER_REGISTERED")).isFalse();
        assertThat(deduplicationService.tryAcquire("evt-004", "ORDER_CREATED")).isTrue();
    }

    @Test
    @DisplayName("Persistent state across service restart: completed event remains completed in database")
    void persistentState_SimulatedServiceRestart() {
        String eventId = "evt-persisted-restart";

        boolean acquired = deduplicationService.tryAcquire(eventId, "USER_REGISTERED");
        assertThat(acquired).isTrue();
        deduplicationService.markCompleted(eventId);

        // Simulate service restart by verifying that repository still has COMPLETED event
        NotificationProcessedEvent stored = repository.findByEventId(eventId).orElseThrow();
        assertThat(stored.getStatus()).isEqualTo(NotificationProcessedEvent.STATUS_COMPLETED);
        assertThat(stored.getProcessedAt()).isNotNull();

        // Fresh deduplication check as would happen after application restart
        boolean reAcquired = deduplicationService.tryAcquire(eventId, "USER_REGISTERED");
        assertThat(reAcquired).isFalse();
        assertThat(deduplicationService.isDuplicate(eventId)).isTrue();
    }

    @Test
    @DisplayName("Email failure records FAILED and allows Kafka redelivery to re-acquire the lease")
    void emailFailure_AllowsRedeliveryRetry() {
        String eventId = "evt-retry-flow";

        boolean first = deduplicationService.tryAcquire(eventId, "USER_REGISTERED");
        assertThat(first).isTrue();

        // Simulate transient email error
        deduplicationService.markFailed(eventId, "MailException: Connection timeout to SMTP");

        NotificationProcessedEvent stored = repository.findByEventId(eventId).orElseThrow();
        assertThat(stored.getStatus()).isEqualTo(NotificationProcessedEvent.STATUS_FAILED);
        assertThat(stored.getLastError()).contains("Connection timeout");

        // When Kafka redelivers the event, tryAcquire reclaims the FAILED record
        boolean redelivered = deduplicationService.tryAcquire(eventId, "USER_REGISTERED");
        assertThat(redelivered).isTrue();

        // Successful email retry marks COMPLETED
        deduplicationService.markCompleted(eventId);
        assertThat(repository.findByEventId(eventId).orElseThrow().getStatus())
                .isEqualTo(NotificationProcessedEvent.STATUS_COMPLETED);
    }

    @Test
    @DisplayName("Concurrent duplicate delivery: thread-safe database unique constraint ensures exactly one consumer acquires")
    void concurrentDuplicateDelivery_ExactlyOneWinner() throws InterruptedException {
        String eventId = "evt-concurrent-notif-test";
        int threadCount = 10;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch endLatch = new CountDownLatch(threadCount);

        AtomicInteger acquiredCount = new AtomicInteger(0);
        AtomicInteger rejectedCount = new AtomicInteger(0);

        for (int i = 0; i < threadCount; i++) {
            executor.submit(() -> {
                try {
                    startLatch.await();
                    boolean acquired = deduplicationService.tryAcquire(eventId, "USER_REGISTERED");
                    if (acquired) {
                        acquiredCount.incrementAndGet();
                    } else {
                        rejectedCount.incrementAndGet();
                    }
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                } finally {
                    endLatch.countDown();
                }
            });
        }

        startLatch.countDown();
        endLatch.await();
        executor.shutdown();

        assertThat(acquiredCount.get()).isEqualTo(1);
        assertThat(rejectedCount.get()).isEqualTo(threadCount - 1);
    }
}
