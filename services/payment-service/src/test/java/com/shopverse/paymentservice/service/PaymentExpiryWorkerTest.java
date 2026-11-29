package com.shopverse.paymentservice.service;

import com.shopverse.paymentservice.entity.Payment;
import com.shopverse.paymentservice.entity.PaymentStatus;
import com.shopverse.paymentservice.provider.PaymentProvider;
import com.shopverse.paymentservice.provider.PaymentStatusResult;
import com.shopverse.paymentservice.repository.PaymentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.OptimisticLockingFailureException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PaymentExpiryWorkerTest {

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private PaymentProvider paymentProvider;

    @Mock
    private PaymentOutboxService outboxService;

    private PaymentExpiryWorker expiryWorker;

    @BeforeEach
    void setUp() {
        expiryWorker = new PaymentExpiryWorker(paymentRepository, paymentProvider, outboxService);
    }

    @Test
    @DisplayName("Should return 0 when no overdue payments exist")
    void shouldReturnZeroWhenNoOverduePayments() {
        when(paymentRepository.findTop50ByStatusInAndPaymentDeadlineBeforeOrderByPaymentDeadlineAsc(any(), any()))
                .thenReturn(List.of());

        int count = expiryWorker.processExpiredPaymentsBatch();

        assertThat(count).isEqualTo(0);
        verifyNoInteractions(paymentProvider);
        verifyNoInteractions(outboxService);
    }

    @Test
    @DisplayName("Should reconcile overdue payment to SUCCESS when paid on gateway")
    void shouldReconcileToSuccessWhenPaidOnGateway() {
        Payment payment = Payment.create(
                "PAY-001", "ORD-100", 42L, new BigDecimal("150.00"), "INR", "RAZORPAY", "IDEM-1",
                PaymentStatus.PENDING, "order_rzp_123", LocalDateTime.now().minusMinutes(6)
        );

        when(paymentRepository.findTop50ByStatusInAndPaymentDeadlineBeforeOrderByPaymentDeadlineAsc(any(), any()))
                .thenReturn(List.of(payment));
        when(paymentRepository.findByPaymentId("PAY-001")).thenReturn(Optional.of(payment));
        when(paymentRepository.saveAndFlush(any(Payment.class))).thenAnswer(i -> i.getArgument(0));
        when(paymentProvider.fetchPaymentStatus(eq("order_rzp_123"), any()))
                .thenReturn(PaymentStatusResult.success("order_rzp_123", "pay_rzp_captured"));

        int count = expiryWorker.processExpiredPaymentsBatch();

        assertThat(count).isEqualTo(1);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(payment.getGatewayPaymentId()).isEqualTo("pay_rzp_captured");
        verify(paymentRepository).saveAndFlush(payment);
        verify(outboxService).scheduleNotification(
                eq("ORD-100"),
                eq(PaymentStatus.SUCCESS),
                eq("PAY-001"),
                eq("pay_rzp_captured"),
                isNull()
        );
    }

    @Test
    @DisplayName("Should mark overdue payment as EXPIRED when still PENDING on gateway")
    void shouldMarkAsExpiredWhenStillPendingOnGateway() {
        Payment payment = Payment.create(
                "PAY-002", "ORD-200", 42L, new BigDecimal("200.00"), "INR", "RAZORPAY", "IDEM-2",
                PaymentStatus.PENDING, "order_rzp_456", LocalDateTime.now().minusMinutes(6)
        );

        when(paymentRepository.findTop50ByStatusInAndPaymentDeadlineBeforeOrderByPaymentDeadlineAsc(any(), any()))
                .thenReturn(List.of(payment));
        when(paymentRepository.findByPaymentId("PAY-002")).thenReturn(Optional.of(payment));
        when(paymentRepository.saveAndFlush(any(Payment.class))).thenAnswer(i -> i.getArgument(0));
        when(paymentProvider.fetchPaymentStatus(eq("order_rzp_456"), any()))
                .thenReturn(PaymentStatusResult.pending("order_rzp_456", null));

        int count = expiryWorker.processExpiredPaymentsBatch();

        assertThat(count).isEqualTo(1);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.EXPIRED);
        assertThat(payment.getFailureReason()).contains("5-minute deadline");
        verify(paymentRepository).saveAndFlush(payment);
        verify(outboxService).scheduleNotification(
                eq("ORD-200"),
                eq(PaymentStatus.EXPIRED),
                eq("PAY-002"),
                isNull(),
                contains("5-minute deadline")
        );
    }

    @Test
    @DisplayName("Should mark overdue payment as DECLINED when failed on gateway")
    void shouldMarkAsDeclinedWhenFailedOnGateway() {
        Payment payment = Payment.create(
                "PAY-003", "ORD-300", 42L, new BigDecimal("300.00"), "INR", "RAZORPAY", "IDEM-3",
                PaymentStatus.PENDING, "order_rzp_789", LocalDateTime.now().minusMinutes(6)
        );

        when(paymentRepository.findTop50ByStatusInAndPaymentDeadlineBeforeOrderByPaymentDeadlineAsc(any(), any()))
                .thenReturn(List.of(payment));
        when(paymentRepository.findByPaymentId("PAY-003")).thenReturn(Optional.of(payment));
        when(paymentRepository.saveAndFlush(any(Payment.class))).thenAnswer(i -> i.getArgument(0));
        when(paymentProvider.fetchPaymentStatus(eq("order_rzp_789"), any()))
                .thenReturn(PaymentStatusResult.declined("order_rzp_789", "pay_failed_1", "Card declined by issuing bank"));

        int count = expiryWorker.processExpiredPaymentsBatch();

        assertThat(count).isEqualTo(1);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.DECLINED);
        assertThat(payment.getFailureReason()).isEqualTo("Card declined by issuing bank");
        verify(paymentRepository).saveAndFlush(payment);
        verify(outboxService).scheduleNotification(
                eq("ORD-300"),
                eq(PaymentStatus.DECLINED),
                eq("PAY-003"),
                any(),
                eq("Card declined by issuing bank")
        );
    }

    @Test
    @DisplayName("Should preserve pending status and record reconciliation when gateway status is UNKNOWN")
    void shouldPreservePendingWhenGatewayStatusIsUnknown() {
        Payment payment = Payment.create(
                "PAY-004", "ORD-400", 42L, new BigDecimal("400.00"), "INR", "RAZORPAY", "IDEM-4",
                PaymentStatus.PENDING, "order_rzp_unknown", LocalDateTime.now().minusMinutes(6)
        );

        when(paymentRepository.findTop50ByStatusInAndPaymentDeadlineBeforeOrderByPaymentDeadlineAsc(any(), any()))
                .thenReturn(List.of(payment));
        when(paymentRepository.findByPaymentId("PAY-004")).thenReturn(Optional.of(payment));
        when(paymentRepository.saveAndFlush(any(Payment.class))).thenAnswer(i -> i.getArgument(0));
        when(paymentProvider.fetchPaymentStatus(eq("order_rzp_unknown"), any()))
                .thenReturn(PaymentStatusResult.unknown("order_rzp_unknown", null, "Gateway timed out"));

        int count = expiryWorker.processExpiredPaymentsBatch();

        assertThat(count).isEqualTo(0);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(payment.getLastReconciledAt()).isNotNull();
        verify(paymentRepository).saveAndFlush(payment);
        verifyNoInteractions(outboxService);
    }

    @Test
    @DisplayName("Concurrency: Webhook SUCCESS racing with expiry worker does NOT get overwritten by expiry")
    void shouldNotOverwritePaymentWhenWebhookConfirmedSuccessConcurrently() {
        Payment initialSnapshot = Payment.create(
                "PAY-005", "ORD-500", 42L, new BigDecimal("500.00"), "INR", "RAZORPAY", "IDEM-5",
                PaymentStatus.PENDING, "order_rzp_race", LocalDateTime.now().minusMinutes(6)
        );

        // When candidate list is queried, it is PENDING
        when(paymentRepository.findTop50ByStatusInAndPaymentDeadlineBeforeOrderByPaymentDeadlineAsc(any(), any()))
                .thenReturn(List.of(initialSnapshot));

        // Provider says pending
        when(paymentProvider.fetchPaymentStatus(eq("order_rzp_race"), any()))
                .thenReturn(PaymentStatusResult.pending("order_rzp_race", null));

        // Meanwhile, webhook updated the database to SUCCESS!
        Payment updatedByWebhook = Payment.create(
                "PAY-005", "ORD-500", 42L, new BigDecimal("500.00"), "INR", "RAZORPAY", "IDEM-5",
                PaymentStatus.SUCCESS, "order_rzp_race", LocalDateTime.now().minusMinutes(6)
        );
        updatedByWebhook.markSuccess("pay_rzp_webhook");

        // When expiry worker reloads inside the transaction, it sees SUCCESS
        when(paymentRepository.findByPaymentId("PAY-005")).thenReturn(Optional.of(updatedByWebhook));

        int count = expiryWorker.processExpiredPaymentsBatch();

        // Must NOT overwrite SUCCESS
        assertThat(updatedByWebhook.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
        verify(paymentRepository, never()).saveAndFlush(any());
        verifyNoInteractions(outboxService);
    }

    @Test
    @DisplayName("Concurrency: Optimistic locking conflict during save reloads latest state and preserves SUCCESS without throwing")
    void shouldHandleOptimisticLockConflictGracefullyWhenSavedConcurrently() {
        Payment candidate = Payment.create(
                "PAY-006", "ORD-600", 42L, new BigDecimal("600.00"), "INR", "RAZORPAY", "IDEM-6",
                PaymentStatus.PENDING, "order_rzp_ole", LocalDateTime.now().minusMinutes(6)
        );
        candidate.setIdForTest(600L);

        when(paymentRepository.findTop50ByStatusInAndPaymentDeadlineBeforeOrderByPaymentDeadlineAsc(any(), any()))
                .thenReturn(List.of(candidate));
        when(paymentProvider.fetchPaymentStatus(eq("order_rzp_ole"), any()))
                .thenReturn(PaymentStatusResult.pending("order_rzp_ole", null));

        Payment reloadedAfterConflict = Payment.create(
                "PAY-006", "ORD-600", 42L, new BigDecimal("600.00"), "INR", "RAZORPAY", "IDEM-6",
                PaymentStatus.SUCCESS, "order_rzp_ole", LocalDateTime.now().minusMinutes(6)
        );
        reloadedAfterConflict.markSuccess("pay_captured_by_webhook");
        reloadedAfterConflict.setIdForTest(600L);

        // First findById returns candidate (PENDING), second findById after conflict returns reloadedAfterConflict (SUCCESS)
        when(paymentRepository.findById(600L))
                .thenReturn(Optional.of(candidate), Optional.of(reloadedAfterConflict));

        // When saving, an OptimisticLockingFailureException is thrown (e.g. concurrent webhook committed first)
        when(paymentRepository.saveAndFlush(any(Payment.class)))
                .thenThrow(new OptimisticLockingFailureException("Version conflict"));

        int count = expiryWorker.processExpiredPaymentsBatch();

        assertThat(count).isEqualTo(1);
        assertThat(reloadedAfterConflict.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
    }

    @Test
    @DisplayName("Resilience: Provider timeout treated as inconclusive without expiring or throwing")
    void shouldHandleProviderTimeoutAsInconclusiveWithoutExpiring() {
        Payment candidate = Payment.create(
                "PAY-007", "ORD-700", 42L, new BigDecimal("700.00"), "INR", "RAZORPAY", "IDEM-7",
                PaymentStatus.PENDING, "order_rzp_timeout", LocalDateTime.now().minusMinutes(6)
        );

        when(paymentRepository.findTop50ByStatusInAndPaymentDeadlineBeforeOrderByPaymentDeadlineAsc(any(), any()))
                .thenReturn(List.of(candidate));
        when(paymentRepository.findByPaymentId("PAY-007")).thenReturn(Optional.of(candidate));
        when(paymentRepository.saveAndFlush(any(Payment.class))).thenAnswer(i -> i.getArgument(0));

        // Provider throws network timeout
        when(paymentProvider.fetchPaymentStatus(eq("order_rzp_timeout"), any()))
                .thenThrow(new RuntimeException("Gateway connection timed out after 3000ms"));

        int count = expiryWorker.processExpiredPaymentsBatch();

        assertThat(count).isEqualTo(0);
        assertThat(candidate.getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(candidate.getLastReconciledAt()).isNotNull();
        verify(paymentRepository).saveAndFlush(candidate);
        verifyNoInteractions(outboxService);
    }
}
