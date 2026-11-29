package com.shopverse.orderservice.service;

import com.shopverse.orderservice.client.PaymentServiceClient;
import com.shopverse.orderservice.client.dto.PaymentResponseDto;
import com.shopverse.orderservice.entity.OrderRefundOutbox;
import com.shopverse.orderservice.repository.OrderRefundOutboxRepository;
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
class RefundOutboxWorkerTest {

    @Mock
    private OrderRefundOutboxRepository outboxRepository;

    @Mock
    private PaymentServiceClient paymentServiceClient;

    private RefundOutboxWorker worker;

    @BeforeEach
    void setUp() {
        worker = new RefundOutboxWorker(outboxRepository, paymentServiceClient);
    }

    @Test
    @DisplayName("Worker: Empty pending batch does nothing and returns 0")
    void testProcessPendingBatch_Empty() {
        when(outboxRepository.findReadyForDispatch(any(LocalDateTime.class), any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(Collections.emptyList());

        int processed = worker.processPendingBatch();

        assertThat(processed).isZero();
        verifyNoInteractions(paymentServiceClient);
    }

    @Test
    @DisplayName("Worker: Successfully dispatches pending refund and marks status SENT when payment service returns REFUNDED")
    void testProcessPendingBatch_Success() {
        String orderNumber = "ORD-TEST-001";
        String paymentId = "PAY-001";
        String idempotencyKey = "REFUND-" + orderNumber + "-" + paymentId;
        BigDecimal amount = new BigDecimal("99.99");

        OrderRefundOutbox item = OrderRefundOutbox.create(orderNumber, paymentId, idempotencyKey, amount, "USD", "Customer cancel");
        item.setIdForTest(1L);

        when(outboxRepository.findReadyForDispatch(any(LocalDateTime.class), any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(List.of(item));
        when(outboxRepository.claimRecord(eq(1L), any(), any())).thenReturn(1);

        item.markProcessing();
        when(outboxRepository.findById(1L)).thenReturn(Optional.of(item));

        PaymentResponseDto successResponse = new PaymentResponseDto(
                paymentId, orderNumber, 101L, amount, "USD", "REFUNDED", "CARD", "REF-TXN-1", null
        );

        when(paymentServiceClient.executeInternalRefund(eq(paymentId), eq(idempotencyKey), eq(orderNumber), eq(amount), eq("USD"), eq("Customer cancel")))
                .thenReturn(successResponse);

        int processed = worker.processPendingBatch();

        assertThat(processed).isEqualTo(1);
        assertThat(item.getStatus()).isEqualTo("SENT");
        assertThat(item.getProcessedAt()).isNotNull();
        verify(outboxRepository, times(1)).save(item);
    }

    @Test
    @DisplayName("Worker: Provider reports REFUND_PENDING -> records failure backoff and preserves PENDING status")
    void testProcessPendingBatch_RefundPending() {
        String orderNumber = "ORD-TEST-002";
        String paymentId = "PAY-002";
        String idempotencyKey = "REFUND-" + orderNumber + "-" + paymentId;
        BigDecimal amount = new BigDecimal("49.50");

        OrderRefundOutbox item = OrderRefundOutbox.create(orderNumber, paymentId, idempotencyKey, amount, "USD", "Late callback");
        item.setIdForTest(2L);

        when(outboxRepository.findReadyForDispatch(any(LocalDateTime.class), any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(List.of(item));
        when(outboxRepository.claimRecord(eq(2L), any(), any())).thenReturn(1);

        item.markProcessing();
        when(outboxRepository.findById(2L)).thenReturn(Optional.of(item));

        PaymentResponseDto pendingResponse = new PaymentResponseDto(
                paymentId, orderNumber, 102L, amount, "USD", "REFUND_PENDING", "CARD", null, null
        );

        when(paymentServiceClient.executeInternalRefund(any(), any(), any(), any(), any(), any()))
                .thenReturn(pendingResponse);

        int processed = worker.processPendingBatch();

        assertThat(processed).isZero();
        assertThat(item.getStatus()).isEqualTo("PENDING");
        assertThat(item.getRetryCount()).isEqualTo(1);
        assertThat(item.getLastError()).contains("pending");
        verify(outboxRepository, times(1)).save(item);
    }

    @Test
    @DisplayName("Worker: Transient network error records backoff and retries safely")
    void testProcessPendingBatch_NetworkException() {
        String orderNumber = "ORD-TEST-003";
        String paymentId = "PAY-003";
        String idempotencyKey = "REFUND-" + orderNumber + "-" + paymentId;
        BigDecimal amount = new BigDecimal("25.00");

        OrderRefundOutbox item = OrderRefundOutbox.create(orderNumber, paymentId, idempotencyKey, amount, "USD", "Stock fail");
        item.setIdForTest(3L);

        when(outboxRepository.findReadyForDispatch(any(LocalDateTime.class), any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(List.of(item));
        when(outboxRepository.claimRecord(eq(3L), any(), any())).thenReturn(1);

        item.markProcessing();
        when(outboxRepository.findById(3L)).thenReturn(Optional.of(item));

        when(paymentServiceClient.executeInternalRefund(any(), any(), any(), any(), any(), any()))
                .thenThrow(new RuntimeException("Connection timed out to payment service"));

        int processed = worker.processPendingBatch();

        assertThat(processed).isZero();
        assertThat(item.getStatus()).isEqualTo("PENDING");
        assertThat(item.getRetryCount()).isEqualTo(1);
        assertThat(item.getLastError()).contains("Connection timed out");
        verify(outboxRepository, times(1)).save(item);
    }

    @Test
    @DisplayName("Concurrency: Two workers attempting to claim the same outbox record; second worker skips it")
    void shouldSkipRecordWhenAlreadyClaimedByAnotherWorkerInstance() {
        OrderRefundOutbox item = OrderRefundOutbox.create("ORD-X", "PAY-X", "KEY-X", BigDecimal.TEN, "USD", "reason");
        item.setIdForTest(4L);

        when(outboxRepository.findReadyForDispatch(any(LocalDateTime.class), any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(List.of(item));

        // Atomic claim returns 0 (already claimed by concurrent worker)
        when(outboxRepository.claimRecord(eq(4L), any(), any())).thenReturn(0);

        int processed = worker.processPendingBatch();

        assertThat(processed).isZero();
        verify(outboxRepository, never()).findById(4L);
        verifyNoInteractions(paymentServiceClient);
    }

    @Test
    @DisplayName("Worker: Exponential backoff is bounded at 300 seconds and caps at FAILED after 10 retries")
    void testCalculateBackoffAndMaxRetries() {
        assertThat(RefundOutboxWorker.calculateBackoffSeconds(0)).isEqualTo(5);
        assertThat(RefundOutboxWorker.calculateBackoffSeconds(1)).isEqualTo(10);
        assertThat(RefundOutboxWorker.calculateBackoffSeconds(2)).isEqualTo(20);
        assertThat(RefundOutboxWorker.calculateBackoffSeconds(5)).isEqualTo(160);
        assertThat(RefundOutboxWorker.calculateBackoffSeconds(6)).isEqualTo(300);
        assertThat(RefundOutboxWorker.calculateBackoffSeconds(10)).isEqualTo(300);

        OrderRefundOutbox item = OrderRefundOutbox.create("ORD-X", "PAY-X", "KEY-X", BigDecimal.TEN, "USD", "reason");
        for (int i = 0; i < 9; i++) {
            item.recordFailure("error", 5);
            assertThat(item.getStatus()).isEqualTo("PENDING");
        }
        item.recordFailure("tenth error", 5);
        assertThat(item.getStatus()).isEqualTo("FAILED");
        assertThat(item.getRetryCount()).isEqualTo(10);
    }
}
