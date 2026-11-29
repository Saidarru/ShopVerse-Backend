package com.shopverse.paymentservice.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.paymentservice.entity.Payment;
import com.shopverse.paymentservice.entity.PaymentStatus;
import com.shopverse.paymentservice.entity.PaymentWebhookEvent;
import com.shopverse.paymentservice.repository.PaymentRepository;
import com.shopverse.paymentservice.repository.PaymentWebhookEventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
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
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentWebhookRecoveryWorkerTest {

    @Mock
    private PaymentWebhookEventRepository webhookEventRepository;

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private PaymentService paymentService;

    private ObjectMapper objectMapper;
    private PaymentWebhookRecoveryWorker recoveryWorker;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        recoveryWorker = new PaymentWebhookRecoveryWorker(
                webhookEventRepository,
                paymentRepository,
                paymentService,
                objectMapper,
                null, // null TransactionTemplate falls back to direct execution
                10,
                2
        );
    }

    @Test
    @DisplayName("Lifecycle: Webhook arrives before payment -> recovery worker retries and succeeds once payment is available")
    void shouldRecoverAndProcessPendingWebhookWhenPaymentBecomesAvailable() {
        String payload = """
                {
                    "id": "evt_test_001",
                    "event": "payment.captured",
                    "payload": {
                        "payment": {
                            "entity": {
                                "id": "pay_test_001",
                                "order_id": "order_rzp_001",
                                "notes": {
                                    "orderNumber": "ORD-REC-1"
                                }
                            }
                        }
                    }
                }
                """;

        PaymentWebhookEvent pendingEvent = PaymentWebhookEvent.pending(
                "evt_test_001", "payment.captured", "ORD-REC-1", "order_rzp_001", "pay_test_001",
                payload, LocalDateTime.now().minusSeconds(10), "Payment record not found yet"
        );
        pendingEvent.setIdForTest(101L);

        when(webhookEventRepository.findReadyForRetry(any(), any(), any(Pageable.class)))
                .thenReturn(List.of(pendingEvent));
        when(webhookEventRepository.claimRecord(eq(101L), any(), any()))
                .thenReturn(1);

        Payment payment = Payment.create(
                "PAY-001", "ORD-REC-1", 42L, new BigDecimal("100.00"), "INR", "RAZORPAY", "IDEM-1",
                PaymentStatus.PENDING, "order_rzp_001", LocalDateTime.now().plusMinutes(5)
        );
        when(paymentRepository.findByOrderNumber("ORD-REC-1")).thenReturn(Optional.of(payment));

        int processed = recoveryWorker.processPendingWebhooksBatch();

        assertThat(processed).isEqualTo(1);
        verify(paymentService).applyPaymentResult(eq("ORD-REC-1"), eq("order_rzp_001"), eq("pay_test_001"), eq(PaymentStatus.SUCCESS), eq(null));
        assertThat(pendingEvent.getStatus()).isEqualTo(PaymentWebhookEvent.STATUS_PROCESSED);
        verify(webhookEventRepository).save(pendingEvent);
    }

    @Test
    @DisplayName("Resilience: Payment still not available -> increments retry with exponential backoff")
    void shouldIncrementRetryWhenPaymentStillUnavailable() {
        String payload = """
                {
                    "id": "evt_test_002",
                    "event": "payment.captured",
                    "payload": {
                        "payment": {
                            "entity": {
                                "id": "pay_test_002",
                                "order_id": "order_rzp_002",
                                "notes": {
                                    "orderNumber": "ORD-NOT-FOUND"
                                }
                            }
                        }
                    }
                }
                """;

        PaymentWebhookEvent pendingEvent = PaymentWebhookEvent.pending(
                "evt_test_002", "payment.captured", "ORD-NOT-FOUND", "order_rzp_002", "pay_test_002",
                payload, LocalDateTime.now().minusSeconds(10), "Payment record not found yet"
        );
        pendingEvent.setIdForTest(102L);

        when(webhookEventRepository.findReadyForRetry(any(), any(), any(Pageable.class)))
                .thenReturn(List.of(pendingEvent));
        when(webhookEventRepository.claimRecord(eq(102L), any(), any()))
                .thenReturn(1);
        when(paymentRepository.findByOrderNumber("ORD-NOT-FOUND")).thenReturn(Optional.empty());

        int processed = recoveryWorker.processPendingWebhooksBatch();

        assertThat(processed).isEqualTo(0);
        verify(paymentService, never()).applyPaymentResult(any(), any(), any(), any(), any());
        assertThat(pendingEvent.getRetryCount()).isEqualTo(1);
        assertThat(pendingEvent.getStatus()).isEqualTo(PaymentWebhookEvent.STATUS_PENDING);
        verify(webhookEventRepository).save(pendingEvent);
    }

    @Test
    @DisplayName("Safety: Max retries exceeded -> marks event FAILED without crashing worker")
    void shouldMarkFailedWhenMaxRetriesExhausted() {
        String payload = """
                {
                    "id": "evt_test_003",
                    "event": "payment.captured",
                    "payload": {
                        "payment": {
                            "entity": {
                                "id": "pay_test_003",
                                "order_id": "order_rzp_003",
                                "notes": {
                                    "orderNumber": "ORD-NEVER-ARRIVES"
                                }
                            }
                        }
                    }
                }
                """;

        PaymentWebhookEvent pendingEvent = PaymentWebhookEvent.pending(
                "evt_test_003", "payment.captured", "ORD-NEVER-ARRIVES", "order_rzp_003", "pay_test_003",
                payload, LocalDateTime.now().minusSeconds(10), "Payment record not found yet"
        );
        pendingEvent.setIdForTest(103L);
        // Simulate already having 9 retries (limit is 10)
        for (int i = 0; i < 9; i++) {
            pendingEvent.incrementRetry(5, 10, "Attempt " + i);
        }

        when(webhookEventRepository.findReadyForRetry(any(), any(), any(Pageable.class)))
                .thenReturn(List.of(pendingEvent));
        when(webhookEventRepository.claimRecord(eq(103L), any(), any()))
                .thenReturn(1);
        when(paymentRepository.findByOrderNumber("ORD-NEVER-ARRIVES")).thenReturn(Optional.empty());

        int processed = recoveryWorker.processPendingWebhooksBatch();

        assertThat(processed).isEqualTo(0);
        assertThat(pendingEvent.getRetryCount()).isEqualTo(10);
        assertThat(pendingEvent.getStatus()).isEqualTo(PaymentWebhookEvent.STATUS_FAILED);
        verify(webhookEventRepository).save(pendingEvent);
    }

    @Test
    @DisplayName("Concurrency: If another worker instance claims the record (0 rows updated), it is skipped safely")
    void shouldSkipWhenRecordClaimReturnsZero() {
        PaymentWebhookEvent pendingEvent = PaymentWebhookEvent.pending(
                "evt_test_004", "payment.captured", "ORD-004", "order_rzp_004", "pay_004",
                "{}", LocalDateTime.now().minusSeconds(10), null
        );
        pendingEvent.setIdForTest(104L);

        when(webhookEventRepository.findReadyForRetry(any(), any(), any(Pageable.class)))
                .thenReturn(List.of(pendingEvent));
        when(webhookEventRepository.claimRecord(eq(104L), any(), any()))
                .thenReturn(0); // Another node claimed it

        int processed = recoveryWorker.processPendingWebhooksBatch();

        assertThat(processed).isEqualTo(0);
        verify(paymentRepository, never()).findByOrderNumber(any());
        verify(paymentService, never()).applyPaymentResult(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("Application Restart: Unprocessed PENDING events in database are picked up cleanly")
    void shouldPickUpPendingEventsAfterApplicationRestart() {
        PaymentWebhookEvent pendingEvent = PaymentWebhookEvent.pending(
                "evt_restart_005", "payment.failed", "ORD-REST-5", "order_rzp_005", "pay_005",
                """
                {
                    "id": "evt_restart_005",
                    "event": "payment.failed",
                    "payload": {
                        "payment": {
                            "entity": {
                                "id": "pay_005",
                                "order_id": "order_rzp_005",
                                "error_description": "Card expired",
                                "notes": {
                                    "orderNumber": "ORD-REST-5"
                                }
                            }
                        }
                    }
                }
                """, LocalDateTime.now().minusMinutes(5), "Initial timeout"
        );
        pendingEvent.setIdForTest(105L);

        when(webhookEventRepository.findReadyForRetry(any(), any(), any(Pageable.class)))
                .thenReturn(List.of(pendingEvent));
        when(webhookEventRepository.claimRecord(eq(105L), any(), any()))
                .thenReturn(1);

        Payment payment = Payment.create(
                "PAY-005", "ORD-REST-5", 42L, new BigDecimal("50.00"), "INR", "RAZORPAY", "IDEM-5",
                PaymentStatus.PENDING, "order_rzp_005", LocalDateTime.now().plusMinutes(5)
        );
        when(paymentRepository.findByOrderNumber("ORD-REST-5")).thenReturn(Optional.of(payment));

        int processed = recoveryWorker.processPendingWebhooksBatch();

        assertThat(processed).isEqualTo(1);
        verify(paymentService).applyPaymentResult(eq("ORD-REST-5"), eq("order_rzp_005"), eq("pay_005"), eq(PaymentStatus.DECLINED), eq("Card expired"));
        assertThat(pendingEvent.getStatus()).isEqualTo(PaymentWebhookEvent.STATUS_PROCESSED);
    }
}

