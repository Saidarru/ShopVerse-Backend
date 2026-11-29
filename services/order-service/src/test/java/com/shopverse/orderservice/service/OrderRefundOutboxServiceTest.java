package com.shopverse.orderservice.service;

import com.shopverse.orderservice.entity.OrderRefundOutbox;
import com.shopverse.orderservice.repository.OrderRefundOutboxRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderRefundOutboxServiceTest {

    @Mock
    private OrderRefundOutboxRepository refundOutboxRepository;

    private OrderRefundOutboxService service;

    @BeforeEach
    void setUp() {
        service = new OrderRefundOutboxService(refundOutboxRepository);
    }

    @Test
    @DisplayName("Service: Successfully schedules refund outbox item with deterministic idempotency key")
    void testScheduleRefund_Success() {
        String orderNumber = "ORD-SCHEDULE-01";
        String paymentId = "PAY-01";
        BigDecimal amount = new BigDecimal("120.00");

        when(refundOutboxRepository.existsByRefundIdempotencyKey("REFUND-ORD-SCHEDULE-01-PAY-01")).thenReturn(false);
        when(refundOutboxRepository.save(any(OrderRefundOutbox.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        OrderRefundOutbox result = service.scheduleRefund(orderNumber, paymentId, amount, "USD", "Test cancellation");

        assertThat(result).isNotNull();
        assertThat(result.getOrderNumber()).isEqualTo(orderNumber);
        assertThat(result.getPaymentId()).isEqualTo(paymentId);
        assertThat(result.getRefundIdempotencyKey()).isEqualTo("REFUND-ORD-SCHEDULE-01-PAY-01");
        assertThat(result.getAmount()).isEqualTo(amount);
        assertThat(result.getStatus()).isEqualTo("PENDING");

        ArgumentCaptor<OrderRefundOutbox> captor = ArgumentCaptor.forClass(OrderRefundOutbox.class);
        verify(refundOutboxRepository).save(captor.capture());
        assertThat(captor.getValue().getRefundIdempotencyKey()).isEqualTo("REFUND-ORD-SCHEDULE-01-PAY-01");
    }

    @Test
    @DisplayName("Service: Duplicate idempotency key check skips insert and returns existing record")
    void testScheduleRefund_DuplicateKey_SkipsInsert() {
        String orderNumber = "ORD-SCHEDULE-02";
        String paymentId = "PAY-02";
        BigDecimal amount = new BigDecimal("80.00");
        String key = "REFUND-ORD-SCHEDULE-02-PAY-02";

        OrderRefundOutbox existing = OrderRefundOutbox.create(orderNumber, paymentId, key, amount, "USD", "existing");

        when(refundOutboxRepository.existsByRefundIdempotencyKey(key)).thenReturn(true);
        when(refundOutboxRepository.findByRefundIdempotencyKey(key)).thenReturn(Optional.of(existing));

        OrderRefundOutbox result = service.scheduleRefund(orderNumber, paymentId, amount, "USD", "duplicate request");

        assertThat(result).isSameAs(existing);
        verify(refundOutboxRepository, never()).save(any());
    }

    @Test
    @DisplayName("Service: Concurrent duplicate insert caught via DataIntegrityViolationException returns existing record")
    void testScheduleRefund_ConcurrentDuplicateException_HandledGracefully() {
        String orderNumber = "ORD-SCHEDULE-03";
        String paymentId = "PAY-03";
        BigDecimal amount = new BigDecimal("200.00");
        String key = "REFUND-ORD-SCHEDULE-03-PAY-03";

        OrderRefundOutbox existing = OrderRefundOutbox.create(orderNumber, paymentId, key, amount, "USD", "concurrent existing");

        when(refundOutboxRepository.existsByRefundIdempotencyKey(key)).thenReturn(false);
        when(refundOutboxRepository.save(any(OrderRefundOutbox.class)))
                .thenThrow(new DataIntegrityViolationException("Duplicate key violation"));
        when(refundOutboxRepository.findByRefundIdempotencyKey(key)).thenReturn(Optional.of(existing));

        OrderRefundOutbox result = service.scheduleRefund(orderNumber, paymentId, amount, "USD", "concurrent insert");

        assertThat(result).isSameAs(existing);
    }
}

