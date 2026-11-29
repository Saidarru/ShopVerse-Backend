package com.shopverse.orderservice.service;

import com.shopverse.orderservice.client.ProductInventoryClient;
import com.shopverse.orderservice.client.dto.ReservationResponse;
import com.shopverse.orderservice.entity.OrderInventoryReleaseOutbox;
import com.shopverse.orderservice.repository.OrderInventoryReleaseOutboxRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class InventoryReleaseOutboxWorkerTest {

    @Mock
    private OrderInventoryReleaseOutboxRepository outboxRepository;

    @Mock
    private ProductInventoryClient inventoryClient;

    private InventoryReleaseOutboxWorker worker;

    @BeforeEach
    void setUp() {
        worker = new InventoryReleaseOutboxWorker(outboxRepository, inventoryClient);
    }

    @Test
    @DisplayName("Worker: Empty pending batch does nothing and returns 0")
    void testProcessPendingBatch_Empty() {
        when(outboxRepository.findReadyForDispatch(any(LocalDateTime.class), any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(Collections.emptyList());

        int processed = worker.processPendingBatch();

        assertThat(processed).isZero();
        verifyNoInteractions(inventoryClient);
    }

    @Test
    @DisplayName("Worker: Successfully dispatches pending release, marks COMPLETED, and updates processedAt")
    void testProcessPendingBatch_Success() {
        String orderNumber = "ORD-TEST-001";
        String reservationId = "RES-001";
        String releaseKey = "RELEASE-" + orderNumber + "-" + reservationId;

        OrderInventoryReleaseOutbox item = OrderInventoryReleaseOutbox.create(orderNumber, reservationId, releaseKey, "Customer cancel");
        item.setIdForTest(1L);

        when(outboxRepository.findReadyForDispatch(any(LocalDateTime.class), any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(List.of(item));
        when(outboxRepository.claimRecord(eq(1L), any(), any())).thenReturn(1);

        item.markProcessing();
        when(outboxRepository.findById(1L)).thenReturn(Optional.of(item));

        ReservationResponse successResponse = new ReservationResponse(
                reservationId, orderNumber, 101L, "Widget", "SKU-1", new BigDecimal("50.00"), 1, "RELEASED",
                LocalDateTime.now(), LocalDateTime.now(), null, "Customer cancel"
        );
        when(inventoryClient.release(eq(reservationId), eq("Customer cancel"))).thenReturn(successResponse);

        int processed = worker.processPendingBatch();

        assertThat(processed).isEqualTo(1);
        assertThat(item.getStatus()).isEqualTo("COMPLETED");
        assertThat(item.getProcessedAt()).isNotNull();
        verify(outboxRepository, times(1)).save(item);
    }

    @Test
    @DisplayName("Worker: Client returns null -> records failure backoff and preserves PENDING status")
    void testProcessPendingBatch_ClientReturnsNull() {
        String orderNumber = "ORD-TEST-002";
        String reservationId = "RES-002";
        String releaseKey = "RELEASE-" + orderNumber + "-" + reservationId;

        OrderInventoryReleaseOutbox item = OrderInventoryReleaseOutbox.create(orderNumber, reservationId, releaseKey, "Customer cancel");
        item.setIdForTest(2L);

        when(outboxRepository.findReadyForDispatch(any(LocalDateTime.class), any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(List.of(item));
        when(outboxRepository.claimRecord(eq(2L), any(), any())).thenReturn(1);

        item.markProcessing();
        when(outboxRepository.findById(2L)).thenReturn(Optional.of(item));

        when(inventoryClient.release(eq(reservationId), any())).thenReturn(null);

        int processed = worker.processPendingBatch();

        assertThat(processed).isZero();
        assertThat(item.getStatus()).isEqualTo("PENDING");
        assertThat(item.getRetryCount()).isEqualTo(1);
        assertThat(item.getLastError()).contains("Failed to release reservation in Product Service");
        verify(outboxRepository, times(1)).save(item);
    }

    @Test
    @DisplayName("Worker: Network error/exception -> records failure backoff and preserves PENDING status")
    void testProcessPendingBatch_NetworkException() {
        String orderNumber = "ORD-TEST-003";
        String reservationId = "RES-003";
        String releaseKey = "RELEASE-" + orderNumber + "-" + reservationId;

        OrderInventoryReleaseOutbox item = OrderInventoryReleaseOutbox.create(orderNumber, reservationId, releaseKey, "Customer cancel");
        item.setIdForTest(3L);

        when(outboxRepository.findReadyForDispatch(any(LocalDateTime.class), any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(List.of(item));
        when(outboxRepository.claimRecord(eq(3L), any(), any())).thenReturn(1);

        item.markProcessing();
        when(outboxRepository.findById(3L)).thenReturn(Optional.of(item));

        when(inventoryClient.release(eq(reservationId), any()))
                .thenThrow(new RuntimeException("Product Service connection timeout"));

        int processed = worker.processPendingBatch();

        assertThat(processed).isZero();
        assertThat(item.getStatus()).isEqualTo("PENDING");
        assertThat(item.getRetryCount()).isEqualTo(1);
        assertThat(item.getLastError()).contains("Product Service connection timeout");
        verify(outboxRepository, times(1)).save(item);
    }

    @Test
    @DisplayName("Worker: Claim conflict skips record claimed by another worker instance")
    void testProcessPendingBatch_ClaimConflictSkipsRecord() {
        OrderInventoryReleaseOutbox item = OrderInventoryReleaseOutbox.create("ORD-004", "RES-004", "RELEASE-004", "Reason");
        item.setIdForTest(4L);

        when(outboxRepository.findReadyForDispatch(any(LocalDateTime.class), any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(List.of(item));
        // Simulate another instance claiming it first
        when(outboxRepository.claimRecord(eq(4L), any(), any())).thenReturn(0);

        int processed = worker.processPendingBatch();

        assertThat(processed).isZero();
        verify(inventoryClient, never()).release(any(), any());
        verify(outboxRepository, never()).save(any());
    }

    @Test
    @DisplayName("Worker: Recovers abandoned PROCESSING lease after restart and executes release successfully")
    void testProcessPendingBatch_RecoversAbandonedProcessingLease() {
        String orderNumber = "ORD-TEST-005";
        String reservationId = "RES-005";
        String releaseKey = "RELEASE-" + orderNumber + "-" + reservationId;

        OrderInventoryReleaseOutbox item = OrderInventoryReleaseOutbox.create(orderNumber, reservationId, releaseKey, "Stale lease");
        item.setIdForTest(5L);
        item.markProcessing();
        item.setNextRetryAt(LocalDateTime.now().minusMinutes(5)); // abandoned 5 minutes ago

        when(outboxRepository.findReadyForDispatch(any(LocalDateTime.class), any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(List.of(item));
        when(outboxRepository.claimRecord(eq(5L), any(), any())).thenReturn(1);
        when(outboxRepository.findById(5L)).thenReturn(Optional.of(item));

        ReservationResponse successResponse = new ReservationResponse(
                reservationId, orderNumber, 105L, "Item", "SKU-5", new BigDecimal("20.00"), 1, "RELEASED",
                LocalDateTime.now(), LocalDateTime.now(), null, "Stale lease"
        );
        when(inventoryClient.release(eq(reservationId), eq("Stale lease"))).thenReturn(successResponse);

        int processed = worker.processPendingBatch();

        assertThat(processed).isEqualTo(1);
        assertThat(item.getStatus()).isEqualTo("COMPLETED");
        verify(inventoryClient, times(1)).release(eq(reservationId), eq("Stale lease"));
    }

    @Test
    @DisplayName("Worker: Repeated execution does not release inventory twice once COMPLETED")
    void testProcessPendingBatch_RepeatedExecution_DoesNotReleaseTwice() {
        // First batch returns 1 item, which gets COMPLETED
        String orderNumber = "ORD-TEST-006";
        String reservationId = "RES-006";
        String releaseKey = "RELEASE-" + orderNumber + "-" + reservationId;

        OrderInventoryReleaseOutbox item = OrderInventoryReleaseOutbox.create(orderNumber, reservationId, releaseKey, "Reason");
        item.setIdForTest(6L);

        when(outboxRepository.findReadyForDispatch(any(LocalDateTime.class), any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(List.of(item))
                .thenReturn(Collections.emptyList()); // Second run: completed item is not returned by query
        when(outboxRepository.claimRecord(eq(6L), any(), any())).thenReturn(1);

        item.markProcessing();
        when(outboxRepository.findById(6L)).thenReturn(Optional.of(item));

        ReservationResponse successResponse = new ReservationResponse(
                reservationId, orderNumber, 106L, "Item", "SKU-6", new BigDecimal("10.00"), 1, "RELEASED",
                LocalDateTime.now(), LocalDateTime.now(), null, "Reason"
        );
        when(inventoryClient.release(eq(reservationId), eq("Reason"))).thenReturn(successResponse);

        // Run 1
        int processedRun1 = worker.processPendingBatch();
        assertThat(processedRun1).isEqualTo(1);
        assertThat(item.getStatus()).isEqualTo("COMPLETED");

        // Run 2: empty batch
        int processedRun2 = worker.processPendingBatch();
        assertThat(processedRun2).isZero();

        // Release was called only ONCE!
        verify(inventoryClient, times(1)).release(any(), any());
    }
}

