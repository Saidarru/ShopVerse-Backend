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
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentRefundReconciliationWorkerTest {

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private PaymentProvider paymentProvider;

    private PaymentRefundReconciliationWorker worker;

    @BeforeEach
    void setUp() {
        worker = new PaymentRefundReconciliationWorker(
                paymentRepository,
                paymentProvider,
                null, // null TransactionTemplate falls back to direct execution
                30
        );
    }

    @Test
    @DisplayName("Success: Pending refund reconciles to REFUNDED when provider confirms success")
    void shouldReconcilePendingRefundToRefundedWhenProviderConfirmsSuccess() {
        Payment payment = Payment.create(
                "PAY-REF-1", "ORD-REF-1", 42L, new BigDecimal("100.00"), "INR", "RAZORPAY", "IDEM-REF-1",
                PaymentStatus.SUCCESS, "order_rzp_ref_1", LocalDateTime.now().minusMinutes(10)
        );
        payment.markSuccess("pay_rzp_ref_1", "pay_rzp_ref_1");
        payment.markRefundPending();
        payment.setRefundTransactionId("rfnd_001");
        payment.setIdForTest(201L);

        when(paymentRepository.findPendingRefundsForReconciliation(any(), any(Pageable.class)))
                .thenReturn(List.of(payment));
        when(paymentProvider.fetchRefundStatus(eq("rfnd_001"), eq("pay_rzp_ref_1")))
                .thenReturn(PaymentStatusResult.success(null, "pay_rzp_ref_1"));
        when(paymentRepository.findById(201L)).thenReturn(Optional.of(payment));

        int processed = worker.reconcilePendingRefundsBatch();

        assertThat(processed).isEqualTo(1);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        verify(paymentRepository).saveAndFlush(payment);
        verify(paymentProvider, never()).refund(any()); // Never issues a second refund!
    }

    @Test
    @DisplayName("Decline: Pending refund transitions to REFUND_FAILED when provider confirms decline")
    void shouldTransitionToRefundFailedWhenProviderConfirmsDefinitiveDecline() {
        Payment payment = Payment.create(
                "PAY-REF-2", "ORD-REF-2", 42L, new BigDecimal("150.00"), "INR", "RAZORPAY", "IDEM-REF-2",
                PaymentStatus.SUCCESS, "order_rzp_ref_2", LocalDateTime.now().minusMinutes(10)
        );
        payment.markSuccess("pay_rzp_ref_2", "pay_rzp_ref_2");
        payment.markRefundPending();
        payment.setRefundTransactionId("rfnd_002");
        payment.setIdForTest(202L);

        when(paymentRepository.findPendingRefundsForReconciliation(any(), any(Pageable.class)))
                .thenReturn(List.of(payment));
        when(paymentProvider.fetchRefundStatus(eq("rfnd_002"), eq("pay_rzp_ref_2")))
                .thenReturn(PaymentStatusResult.declined(null, "pay_rzp_ref_2", "Original charge was disputed or reversed"));
        when(paymentRepository.findById(202L)).thenReturn(Optional.of(payment));

        int processed = worker.reconcilePendingRefundsBatch();

        assertThat(processed).isEqualTo(1);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUND_FAILED);
        assertThat(payment.getFailureReason()).isEqualTo("Original charge was disputed or reversed");
        verify(paymentRepository).saveAndFlush(payment);
        verify(paymentProvider, never()).refund(any());
    }

    @Test
    @DisplayName("Resilience: Provider timeout/UNKNOWN retains REFUND_PENDING and updates lastReconciledAt without duplicate refund")
    void shouldRetainRefundPendingOnProviderTimeoutOrUnknownWithoutDuplicateRefund() {
        Payment payment = Payment.create(
                "PAY-REF-3", "ORD-REF-3", 42L, new BigDecimal("200.00"), "INR", "RAZORPAY", "IDEM-REF-3",
                PaymentStatus.SUCCESS, "order_rzp_ref_3", LocalDateTime.now().minusMinutes(10)
        );
        payment.markSuccess("pay_rzp_ref_3", "pay_rzp_ref_3");
        payment.markRefundPending();
        payment.setRefundTransactionId("rfnd_003");
        payment.setIdForTest(203L);

        when(paymentRepository.findPendingRefundsForReconciliation(any(), any(Pageable.class)))
                .thenReturn(List.of(payment));
        when(paymentProvider.fetchRefundStatus(eq("rfnd_003"), eq("pay_rzp_ref_3")))
                .thenThrow(new RuntimeException("Connection timed out querying Razorpay /refunds"));
        when(paymentRepository.findById(203L)).thenReturn(Optional.of(payment));

        int processed = worker.reconcilePendingRefundsBatch();

        assertThat(processed).isEqualTo(0);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUND_PENDING);
        assertThat(payment.getLastReconciledAt()).isNotNull();
        verify(paymentRepository).saveAndFlush(payment);
        verify(paymentProvider, never()).refund(any()); // Never issues a second refund!
    }

    @Test
    @DisplayName("Safety: Skips payment if it was already updated out of REFUND_PENDING concurrently")
    void shouldSkipPaymentIfNoLongerInRefundPending() {
        Payment payment = Payment.create(
                "PAY-REF-4", "ORD-REF-4", 42L, new BigDecimal("200.00"), "INR", "RAZORPAY", "IDEM-REF-4",
                PaymentStatus.SUCCESS, "order_rzp_ref_4", LocalDateTime.now().minusMinutes(10)
        );
        payment.markSuccess("pay_rzp_ref_4", "pay_rzp_ref_4");
        payment.markRefunded("rfnd_004"); // Already completed
        payment.setIdForTest(204L);

        when(paymentRepository.findPendingRefundsForReconciliation(any(), any(Pageable.class)))
                .thenReturn(List.of(payment));
        when(paymentProvider.fetchRefundStatus(any(), any()))
                .thenReturn(PaymentStatusResult.success(null, "pay_rzp_ref_4"));
        when(paymentRepository.findById(204L)).thenReturn(Optional.of(payment));

        int processed = worker.reconcilePendingRefundsBatch();

        assertThat(processed).isEqualTo(1); // Treated as resolved
        verify(paymentRepository, never()).saveAndFlush(payment);
    }
}

