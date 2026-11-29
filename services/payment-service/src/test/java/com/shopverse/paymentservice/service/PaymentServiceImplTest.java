package com.shopverse.paymentservice.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.paymentservice.client.OrderServiceClient;
import com.shopverse.paymentservice.client.dto.InternalOrderDto;
import com.shopverse.paymentservice.dto.InternalRefundRequest;
import com.shopverse.paymentservice.dto.PaymentResponse;
import com.shopverse.paymentservice.dto.ProcessPaymentRequest;
import com.shopverse.paymentservice.dto.RefundRequest;
import com.shopverse.paymentservice.dto.VerifyPaymentRequest;
import com.shopverse.paymentservice.entity.Payment;
import com.shopverse.paymentservice.entity.PaymentStatus;
import com.shopverse.paymentservice.entity.PaymentWebhookEvent;
import com.shopverse.paymentservice.exception.PaymentAccessDeniedException;
import com.shopverse.paymentservice.exception.PaymentConflictException;
import com.shopverse.paymentservice.exception.PaymentDeclinedException;
import com.shopverse.paymentservice.exception.PaymentNotFoundException;
import com.shopverse.paymentservice.provider.PaymentProvider;
import com.shopverse.paymentservice.provider.PaymentProviderResult;
import com.shopverse.paymentservice.repository.PaymentRepository;
import com.shopverse.paymentservice.repository.PaymentWebhookEventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PaymentServiceImplTest {

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private PaymentProvider paymentProvider;

    @Mock
    private PaymentWebhookEventRepository webhookEventRepository;

    @Mock
    private PaymentOutboxService outboxService;

    private PaymentServiceImpl paymentService;

    @BeforeEach
    void setUp() {
        paymentService = new PaymentServiceImpl(
                paymentRepository,
                paymentProvider,
                outboxService,
                webhookEventRepository,
                new ObjectMapper(),
                "mock"
        );
    }

    @Test
    @DisplayName("Should successfully process payment on happy path")
    void shouldProcessPaymentSuccess() {
        ProcessPaymentRequest request = new ProcessPaymentRequest("ORD-100", 42L, new BigDecimal("100.00"), "USD", "MOCK_CARD");
        when(paymentRepository.findByIdempotencyKey("ORD-100-PAY")).thenReturn(Optional.empty());
        when(paymentRepository.findByOrderNumber("ORD-100")).thenReturn(Optional.empty());
        when(paymentProvider.charge(any())).thenReturn(PaymentProviderResult.success("TXN-999"));
        when(paymentRepository.saveAndFlush(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        PaymentResponse response = paymentService.processPayment("ORD-100-PAY", request, 42L, false, null);

        assertThat(response).isNotNull();
        assertThat(response.orderNumber()).isEqualTo("ORD-100");
        assertThat(response.status()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(response.providerTransactionId()).isEqualTo("TXN-999");
        verify(paymentProvider, times(1)).charge(any());
        verify(paymentRepository, times(1)).saveAndFlush(any());
    }

    @Test
    @DisplayName("Should return existing payment on idempotent replay without recharging")
    void shouldReturnExistingPaymentOnIdempotentReplay() {
        ProcessPaymentRequest request = new ProcessPaymentRequest("ORD-100", 42L, new BigDecimal("100.00"), "USD", "MOCK_CARD");
        Payment existing = Payment.create("PAY-EXISTING", "ORD-100", 42L, new BigDecimal("100.00"), "USD", "MOCK_CARD", "ORD-100-PAY", PaymentStatus.PENDING);
        existing.markSuccess("TXN-ALREADY-CHARGED");

        when(paymentRepository.findByIdempotencyKey("ORD-100-PAY")).thenReturn(Optional.of(existing));

        PaymentResponse response = paymentService.processPayment("ORD-100-PAY", request, 42L, false, null);

        assertThat(response.paymentId()).isEqualTo("PAY-EXISTING");
        assertThat(response.status()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(response.providerTransactionId()).isEqualTo("TXN-ALREADY-CHARGED");
        verifyNoInteractions(paymentProvider);
    }

    @Test
    @DisplayName("Should throw PaymentConflictException when idempotency key is reused with different parameters")
    void shouldThrowConflictWhenIdempotencyKeyReusedWithDifferentAmount() {
        ProcessPaymentRequest request = new ProcessPaymentRequest("ORD-100", 42L, new BigDecimal("200.00"), "USD", "MOCK_CARD");
        Payment existing = Payment.create("PAY-EXISTING", "ORD-100", 42L, new BigDecimal("100.00"), "USD", "MOCK_CARD", "ORD-100-PAY", PaymentStatus.PENDING);

        when(paymentRepository.findByIdempotencyKey("ORD-100-PAY")).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> paymentService.processPayment("ORD-100-PAY", request, 42L, false, null))
                .isInstanceOf(PaymentConflictException.class)
                .hasMessageContaining("different parameters");

        verifyNoInteractions(paymentProvider);
    }

    @Test
    @DisplayName("Should record DECLINED status when provider declines payment")
    void shouldRecordDeclinedStatus() {
        ProcessPaymentRequest request = new ProcessPaymentRequest("ORD-100", 42L, new BigDecimal("100.00"), "USD", "MOCK_CARD");
        when(paymentRepository.findByIdempotencyKey("ORD-100-PAY")).thenReturn(Optional.empty());
        when(paymentRepository.findByOrderNumber("ORD-100")).thenReturn(Optional.empty());
        when(paymentProvider.charge(any())).thenReturn(PaymentProviderResult.declined("Card insufficient funds"));
        when(paymentRepository.saveAndFlush(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        PaymentResponse response = paymentService.processPayment("ORD-100-PAY", request, 42L, false, null);

        assertThat(response.status()).isEqualTo(PaymentStatus.DECLINED);
        assertThat(response.failureReason()).isEqualTo("Card insufficient funds");
    }

    @Test
    @DisplayName("Should record UNKNOWN status on timeout/unknown without throwing")
    void shouldRecordUnknownStatus() {
        ProcessPaymentRequest request = new ProcessPaymentRequest("ORD-100", 42L, new BigDecimal("100.00"), "USD", "MOCK_CARD");
        when(paymentRepository.findByIdempotencyKey("ORD-100-PAY")).thenReturn(Optional.empty());
        when(paymentRepository.findByOrderNumber("ORD-100")).thenReturn(Optional.empty());
        when(paymentProvider.charge(any())).thenReturn(PaymentProviderResult.unknown("Gateway timed out"));
        when(paymentRepository.saveAndFlush(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        PaymentResponse response = paymentService.processPayment("ORD-100-PAY", request, 42L, false, null);

        assertThat(response.status()).isEqualTo(PaymentStatus.UNKNOWN);
        assertThat(response.failureReason()).isEqualTo("Gateway timed out");
    }

    @Test
    @DisplayName("Should deny access when non-admin tries to process payment for another user")
    void shouldDenyAccessForDifferentUser() {
        ProcessPaymentRequest request = new ProcessPaymentRequest("ORD-100", 99L, new BigDecimal("100.00"), "USD", "MOCK_CARD");

        assertThatThrownBy(() -> paymentService.processPayment("KEY", request, 42L, false, null))
                .isInstanceOf(PaymentAccessDeniedException.class)
                .hasMessageContaining("does not own order");

        verifyNoInteractions(paymentProvider);
        verifyNoInteractions(paymentRepository);
    }

    @Test
    @DisplayName("Should fail closed when authenticated user ID is null")
    void shouldFailClosedWhenAuthenticatedUserIdIsNull() {
        ProcessPaymentRequest request = new ProcessPaymentRequest("ORD-100", 42L, new BigDecimal("100.00"), "USD", "MOCK_CARD");

        assertThatThrownBy(() -> paymentService.processPayment("KEY", request, null, false, null))
                .isInstanceOf(PaymentAccessDeniedException.class)
                .hasMessageContaining("could not be determined");

        verifyNoInteractions(paymentProvider);
        verifyNoInteractions(paymentRepository);
    }

    @Test
    @DisplayName("Should deny administrator when admin attempts to initiate payment for an order they do not own")
    void shouldDenyAdminInitiatingPaymentForAnotherUsersOrder() {
        ProcessPaymentRequest request = new ProcessPaymentRequest("ORD-100", 99L, new BigDecimal("100.00"), "USD", "MOCK_CARD");

        assertThatThrownBy(() -> paymentService.processPayment("KEY", request, 42L, true, null))
                .isInstanceOf(PaymentAccessDeniedException.class)
                .hasMessageContaining("does not own order");

        verifyNoInteractions(paymentProvider);
        verifyNoInteractions(paymentRepository);
    }

    @Test
    @DisplayName("Timeout recovery: Replay of UNKNOWN payment inquires provider and updates to SUCCESS")
    void shouldRecoverUnknownPaymentOnIdempotentReplay() {
        ProcessPaymentRequest request = new ProcessPaymentRequest("ORD-100", 42L, new BigDecimal("100.00"), "USD", "MOCK_CARD");
        Payment existing = Payment.create("PAY-EXISTING", "ORD-100", 42L, new BigDecimal("100.00"), "USD", "MOCK_CARD", "KEY-TIMEOUT", PaymentStatus.PENDING);
        existing.markUnknown("Gateway timed out");

        when(paymentRepository.findByIdempotencyKey("KEY-TIMEOUT")).thenReturn(Optional.of(existing));
        when(paymentProvider.fetchPaymentStatus(any(), any()))
                .thenReturn(com.shopverse.paymentservice.provider.PaymentStatusResult.success("order_gw", "txn_recovered_99"));
        when(paymentRepository.saveAndFlush(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        PaymentResponse response = paymentService.processPayment("KEY-TIMEOUT", request, 42L, false, null);

        assertThat(response.status()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(response.providerTransactionId()).isEqualTo("txn_recovered_99");
        verify(paymentProvider, times(1)).fetchPaymentStatus(any(), any());
        verify(paymentRepository, times(1)).saveAndFlush(any());
        verify(outboxService, times(1)).scheduleNotification(eq("ORD-100"), eq(PaymentStatus.SUCCESS), any(), eq("txn_recovered_99"), isNull(), eq(new BigDecimal("100.00")), eq("USD"));
    }

    @Test
    @DisplayName("Timeout reconciliation concurrency: If payment was already transitioned from UNKNOWN, replay does not trigger duplicate outbox event or provider charge")
    void shouldNotDuplicateOutboxIfPaymentAlreadyTransitionedFromUnknown() {
        ProcessPaymentRequest request = new ProcessPaymentRequest("ORD-100", 42L, new BigDecimal("100.00"), "USD", "MOCK_CARD");
        Payment existing = Payment.create("PAY-EXISTING", "ORD-100", 42L, new BigDecimal("100.00"), "USD", "MOCK_CARD", "KEY-ALREADY-RESOLVED", PaymentStatus.PENDING);
        existing.markSuccess("TXN-ALREADY-CONFIRMED"); // Already transitioned out of UNKNOWN

        when(paymentRepository.findByIdempotencyKey("KEY-ALREADY-RESOLVED")).thenReturn(Optional.of(existing));

        PaymentResponse response = paymentService.processPayment("KEY-ALREADY-RESOLVED", request, 42L, false, null);

        assertThat(response.status()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(response.providerTransactionId()).isEqualTo("TXN-ALREADY-CONFIRMED");
        verifyNoInteractions(paymentProvider); // Provider is NOT called
        verify(outboxService, never()).scheduleNotification(any(), any(), any(), any(), any(), any(), any()); // Outbox NOT called again
    }

    @Test
    @DisplayName("Timeout reconciliation concurrency: If latest state in DB is already SUCCESS during replay, outbox event is not duplicated")
    void shouldNotDuplicateOutboxIfLatestStateAlreadySuccess() {
        ProcessPaymentRequest request = new ProcessPaymentRequest("ORD-100", 42L, new BigDecimal("100.00"), "USD", "MOCK_CARD");
        Payment existing = Payment.create("PAY-EXISTING", "ORD-100", 42L, new BigDecimal("100.00"), "USD", "MOCK_CARD", "KEY-CONCURRENT", PaymentStatus.PENDING);
        existing.markUnknown("Timeout");
        org.springframework.test.util.ReflectionTestUtils.setField(existing, "id", 1L);

        Payment alreadyConfirmedInDb = Payment.create("PAY-EXISTING", "ORD-100", 42L, new BigDecimal("100.00"), "USD", "MOCK_CARD", "KEY-CONCURRENT", PaymentStatus.PENDING);
        alreadyConfirmedInDb.markSuccess("TXN-CONFIRMED-BY-ANOTHER-THREAD");
        org.springframework.test.util.ReflectionTestUtils.setField(alreadyConfirmedInDb, "id", 1L);

        when(paymentRepository.findByIdempotencyKey("KEY-CONCURRENT")).thenReturn(Optional.of(existing));
        when(paymentProvider.fetchPaymentStatus(any(), any()))
                .thenReturn(com.shopverse.paymentservice.provider.PaymentStatusResult.success("order_gw", "TXN-CONFIRMED-BY-ANOTHER-THREAD"));
        // DB returns that another thread has already committed SUCCESS
        when(paymentRepository.findById(1L)).thenReturn(Optional.of(alreadyConfirmedInDb));

        PaymentResponse response = paymentService.processPayment("KEY-CONCURRENT", request, 42L, false, null);

        assertThat(response.status()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(response.providerTransactionId()).isEqualTo("TXN-CONFIRMED-BY-ANOTHER-THREAD");
        verify(paymentRepository, never()).saveAndFlush(any()); // Did not re-save
        verify(outboxService, never()).scheduleNotification(any(), any(), any(), any(), any(), any(), any()); // Outbox not duplicated
    }

    @Test
    @DisplayName("Should successfully refund a SUCCESS payment")
    void shouldRefundSuccessPayment() {
        Payment existing = Payment.create("PAY-100", "ORD-100", 42L, new BigDecimal("100.00"), "USD", "MOCK_CARD", "KEY-1", PaymentStatus.PENDING);
        existing.markSuccess("TXN-100");
        when(paymentRepository.findByPaymentId("PAY-100")).thenReturn(Optional.of(existing));
        when(paymentRepository.saveAndFlush(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentProvider.refund(any())).thenReturn(PaymentProviderResult.success("REF-100"));

        PaymentResponse response = paymentService.refundPayment(
                "PAY-100",
                "REFUND-KEY-100",
                new RefundRequest(new BigDecimal("100.00"), "Customer cancelled")
        );

        assertThat(response.status()).isEqualTo(PaymentStatus.REFUNDED);
        verify(paymentProvider, times(1)).refund(any());
    }

    @Test
    @DisplayName("Should return idempotent replay when retrying refund with same Idempotency-Key")
    void shouldReplayRefundWithSameIdempotencyKey() {
        Payment existing = Payment.create("PAY-101", "ORD-101", 42L, new BigDecimal("100.00"), "USD", "MOCK_CARD", "KEY-2", PaymentStatus.PENDING);
        existing.markSuccess("TXN-101");
        existing.setRefundIdempotencyKey("REFUND-KEY-101");
        existing.markRefunded("REF-101");
        when(paymentRepository.findByPaymentId("PAY-101")).thenReturn(Optional.of(existing));

        PaymentResponse response = paymentService.refundPayment(
                "PAY-101",
                "REFUND-KEY-101",
                new RefundRequest(new BigDecimal("100.00"), "Duplicate click")
        );

        assertThat(response.status()).isEqualTo(PaymentStatus.REFUNDED);
        verify(paymentProvider, never()).refund(any());
    }

    @Test
    @DisplayName("Should throw PaymentConflictException when refunding already refunded payment with different Idempotency-Key")
    void shouldThrowConflictWhenRefundingAlreadyRefunded() {
        Payment existing = Payment.create("PAY-100", "ORD-100", 42L, new BigDecimal("100.00"), "USD", "MOCK_CARD", "KEY-1", PaymentStatus.PENDING);
        existing.markSuccess("TXN-100");
        existing.setRefundIdempotencyKey("REFUND-KEY-ORIG");
        existing.markRefunded();
        when(paymentRepository.findByPaymentId("PAY-100")).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> paymentService.refundPayment("PAY-100", "REFUND-KEY-DIFFERENT", new RefundRequest(null, null)))
                .isInstanceOf(PaymentConflictException.class)
                .hasMessageContaining("already been refunded");
        verify(paymentProvider, never()).refund(any());
    }

    @Test
    @DisplayName("Should preserve REFUND_PENDING and never mark REFUNDED when provider refund throws")
    void shouldPreserveRefundPendingOnProviderTimeout() {
        Payment existing = Payment.create("PAY-102", "ORD-102", 42L, new BigDecimal("50.00"), "USD", "MOCK_CARD", "KEY-3", PaymentStatus.PENDING);
        existing.markSuccess("TXN-102");
        when(paymentRepository.findByPaymentId("PAY-102")).thenReturn(Optional.of(existing));
        when(paymentRepository.saveAndFlush(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentProvider.refund(any())).thenThrow(new RuntimeException("Provider timeout"));

        PaymentResponse response = paymentService.refundPayment(
                "PAY-102",
                "REFUND-KEY-TIMEOUT",
                new RefundRequest(new BigDecimal("50.00"), "Timeout test")
        );

        assertThat(response.status()).isEqualTo(PaymentStatus.REFUND_PENDING);
        verify(paymentProvider, times(1)).refund(any());
    }

    @Test
    @DisplayName("Should throw PaymentNotFoundException when looking up non-existent payment by orderNumber")
    void shouldThrowNotFoundForNonExistentOrder() {
        when(paymentRepository.findByOrderNumber("ORD-999")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> paymentService.getPaymentByOrderNumber("ORD-999", 42L, false))
                .isInstanceOf(PaymentNotFoundException.class);
    }

    @Test
    @DisplayName("Verify: Should accept valid signature and confirm payment for authenticated owner")
    void shouldAcceptValidSignatureAndVerifyPaymentSuccessfully() {
        Payment payment = Payment.create(
                "PAY-V1", "ORD-V1", 42L, new BigDecimal("100.00"), "INR", "RAZORPAY", "IDEM-V1",
                PaymentStatus.CREATED, "order_rzp_original", java.time.LocalDateTime.now().plusMinutes(5)
        );
        VerifyPaymentRequest request = new VerifyPaymentRequest(
                "ORD-V1", "order_rzp_original", "pay_rzp_123", "valid_signature_hex"
        );

        when(paymentRepository.findByGatewayOrderId("order_rzp_original")).thenReturn(Optional.of(payment));
        when(paymentProvider.verifyPaymentSignature(eq("order_rzp_original"), eq("pay_rzp_123"), eq("valid_signature_hex")))
                .thenReturn(true);
        when(paymentRepository.saveAndFlush(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        PaymentResponse response = paymentService.verifyPayment(request, 42L, false);

        assertThat(response.status()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(payment.getGatewayPaymentId()).isEqualTo("pay_rzp_123");
        verify(paymentRepository).saveAndFlush(payment);
    }

    @Test
    @DisplayName("Verify: User A cannot verify User B's payment (PaymentAccessDeniedException)")
    void shouldDenyVerificationWhenUserAttemptsToVerifyAnotherUserPayment() {
        Payment payment = Payment.create(
                "PAY-V2", "ORD-V2", 99L, new BigDecimal("100.00"), "INR", "RAZORPAY", "IDEM-V2",
                PaymentStatus.CREATED, "order_rzp_v2", java.time.LocalDateTime.now().plusMinutes(5)
        );
        VerifyPaymentRequest request = new VerifyPaymentRequest(
                "ORD-V2", "order_rzp_v2", "pay_rzp_123", "valid_sig"
        );

        when(paymentRepository.findByGatewayOrderId("order_rzp_v2")).thenReturn(Optional.of(payment));

        assertThatThrownBy(() -> paymentService.verifyPayment(request, 42L, false))
                .isInstanceOf(PaymentAccessDeniedException.class)
                .hasMessageContaining("does not have permission");

        verifyNoInteractions(paymentProvider);
    }

    @Test
    @DisplayName("Verify: ADMIN access allows verification of another user's payment")
    void shouldAllowAdminToVerifyAnotherUserPayment() {
        Payment payment = Payment.create(
                "PAY-V3", "ORD-V3", 99L, new BigDecimal("100.00"), "INR", "RAZORPAY", "IDEM-V3",
                PaymentStatus.CREATED, "order_rzp_v3", java.time.LocalDateTime.now().plusMinutes(5)
        );
        VerifyPaymentRequest request = new VerifyPaymentRequest(
                "ORD-V3", "order_rzp_v3", "pay_rzp_admin", "valid_sig"
        );

        when(paymentRepository.findByGatewayOrderId("order_rzp_v3")).thenReturn(Optional.of(payment));
        when(paymentProvider.verifyPaymentSignature(eq("order_rzp_v3"), eq("pay_rzp_admin"), eq("valid_sig")))
                .thenReturn(true);
        when(paymentRepository.saveAndFlush(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        PaymentResponse response = paymentService.verifyPayment(request, 1L, true);

        assertThat(response.status()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
    }

    @Test
    @DisplayName("Verify: User cannot substitute another gateway order ID (PaymentConflictException)")
    void shouldRejectVerificationWhenGatewayOrderIdMismatchesPersisted() {
        Payment payment = Payment.create(
                "PAY-V4", "ORD-V4", 42L, new BigDecimal("100.00"), "INR", "RAZORPAY", "IDEM-V4",
                PaymentStatus.CREATED, "order_rzp_REAL", java.time.LocalDateTime.now().plusMinutes(5)
        );
        VerifyPaymentRequest request = new VerifyPaymentRequest(
                "ORD-V4", "order_rzp_ATTACKER", "pay_rzp_123", "valid_sig"
        );

        // findByGatewayOrderId returns empty, findByOrderNumber returns payment with real order_rzp_REAL
        when(paymentRepository.findByGatewayOrderId("order_rzp_ATTACKER")).thenReturn(Optional.empty());
        when(paymentRepository.findByOrderNumber("ORD-V4")).thenReturn(Optional.of(payment));

        assertThatThrownBy(() -> paymentService.verifyPayment(request, 42L, false))
                .isInstanceOf(PaymentConflictException.class)
                .hasMessageContaining("Supplied gateway order ID does not match persisted payment record");

        verifyNoInteractions(paymentProvider);
    }

    @Test
    @DisplayName("Verify: Invalid signature is rejected and marks payment DECLINED")
    void shouldRejectVerificationWhenSignatureIsInvalid() {
        Payment payment = Payment.create(
                "PAY-V5", "ORD-V5", 42L, new BigDecimal("100.00"), "INR", "RAZORPAY", "IDEM-V5",
                PaymentStatus.CREATED, "order_rzp_v5", java.time.LocalDateTime.now().plusMinutes(5)
        );
        VerifyPaymentRequest request = new VerifyPaymentRequest(
                "ORD-V5", "order_rzp_v5", "pay_rzp_bad", "tampered_signature"
        );

        when(paymentRepository.findByGatewayOrderId("order_rzp_v5")).thenReturn(Optional.of(payment));
        when(paymentProvider.verifyPaymentSignature(eq("order_rzp_v5"), eq("pay_rzp_bad"), eq("tampered_signature")))
                .thenReturn(false);

        assertThatThrownBy(() -> paymentService.verifyPayment(request, 42L, false))
                .isInstanceOf(PaymentDeclinedException.class)
                .hasMessageContaining("invalid signature");

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.DECLINED);
        verify(paymentRepository).save(payment);
    }

    @Test
    @DisplayName("Verify: Frontend-supplied SUCCESS status cannot bypass verification when signature is invalid")
    void shouldIgnoreFrontendSuppliedSuccessStatusWhenSignatureIsInvalid() {
        Payment payment = Payment.create(
                "PAY-V6", "ORD-V6", 42L, new BigDecimal("100.00"), "INR", "RAZORPAY", "IDEM-V6",
                PaymentStatus.CREATED, "order_rzp_v6", java.time.LocalDateTime.now().plusMinutes(5)
        );
        VerifyPaymentRequest request = new VerifyPaymentRequest(
                null, "ORD-V6", "order_rzp_v6", "pay_rzp_bad", "invalid_signature", null, null, "SUCCESS"
        );

        when(paymentRepository.findByGatewayOrderId("order_rzp_v6")).thenReturn(Optional.of(payment));
        when(paymentProvider.verifyPaymentSignature(eq("order_rzp_v6"), eq("pay_rzp_bad"), eq("invalid_signature")))
                .thenReturn(false);

        assertThatThrownBy(() -> paymentService.verifyPayment(request, 42L, false))
                .isInstanceOf(PaymentDeclinedException.class);

        // Crucial safety check: status is DECLINED, never SUCCESS!
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.DECLINED);
    }

    @Test
    @DisplayName("Verify: Already SUCCESS payment returns idempotent response without recharging")
    void shouldReturnIdempotentSuccessWhenPaymentAlreadyInTerminalSuccess() {
        Payment payment = Payment.create(
                "PAY-V7", "ORD-V7", 42L, new BigDecimal("100.00"), "INR", "RAZORPAY", "IDEM-V7",
                PaymentStatus.SUCCESS, "order_rzp_v7", java.time.LocalDateTime.now().plusMinutes(5)
        );
        payment.markSuccess("pay_captured_already");
        VerifyPaymentRequest request = new VerifyPaymentRequest(
                "ORD-V7", "order_rzp_v7", "pay_rzp_repeat", "any_sig"
        );

        when(paymentRepository.findByGatewayOrderId("order_rzp_v7")).thenReturn(Optional.of(payment));

        PaymentResponse response = paymentService.verifyPayment(request, 42L, false);

        assertThat(response.status()).isEqualTo(PaymentStatus.SUCCESS);
        verifyNoInteractions(paymentProvider);
    }

    @Test
    @DisplayName("Verify: Mismatched amount or currency is rejected with PaymentConflictException")
    void shouldRejectVerificationWhenAmountOrCurrencyMismatchesPersisted() {
        Payment payment = Payment.create(
                "PAY-V8", "ORD-V8", 42L, new BigDecimal("100.00"), "INR", "RAZORPAY", "IDEM-V8",
                PaymentStatus.CREATED, "order_rzp_v8", java.time.LocalDateTime.now().plusMinutes(5)
        );
        VerifyPaymentRequest badAmountRequest = new VerifyPaymentRequest(
                null, "ORD-V8", "order_rzp_v8", "pay_rzp_1", "sig", new BigDecimal("500.00"), "INR", null
        );

        when(paymentRepository.findByGatewayOrderId("order_rzp_v8")).thenReturn(Optional.of(payment));

        assertThatThrownBy(() -> paymentService.verifyPayment(badAmountRequest, 42L, false))
                .isInstanceOf(PaymentConflictException.class)
                .hasMessageContaining("Supplied amount does not match persisted payment amount");

        VerifyPaymentRequest badCurrencyRequest = new VerifyPaymentRequest(
                null, "ORD-V8", "order_rzp_v8", "pay_rzp_1", "sig", new BigDecimal("100.00"), "USD", null
        );

        assertThatThrownBy(() -> paymentService.verifyPayment(badCurrencyRequest, 42L, false))
                .isInstanceOf(PaymentConflictException.class)
                .hasMessageContaining("Supplied currency does not match persisted payment currency");
    }

    @Test
    @DisplayName("Verify: Denies access when authenticatedUserId is null and not admin")
    void shouldDenyVerificationWhenAuthenticatedUserIdIsNullAndNotAdmin() {
        VerifyPaymentRequest request = new VerifyPaymentRequest(
                "ORD-V9", "order_rzp_v9", "pay_rzp_1", "sig"
        );

        assertThatThrownBy(() -> paymentService.verifyPayment(request, null, false))
                .isInstanceOf(PaymentAccessDeniedException.class)
                .hasMessageContaining("Authenticated user ID could not be determined");

        verifyNoInteractions(paymentRepository);
        verifyNoInteractions(paymentProvider);
    }

    @Test
    @DisplayName("Internal Refund: Successfully refunds SUCCESS payment and records refundIdempotencyKey")
    void shouldProcessInternalRefundSuccessfully() {
        Payment payment = Payment.create(
                "PAY-IR-1", "ORD-IR-1", 101L, new BigDecimal("150.00"), "USD", "MOCK_CARD", "IDEM-IR-1",
                PaymentStatus.SUCCESS
        );
        payment.markSuccess("TXN-IR-1");

        when(paymentRepository.findByPaymentId("PAY-IR-1")).thenReturn(Optional.of(payment));
        when(paymentRepository.saveAndFlush(any(Payment.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(paymentProvider.refund(any())).thenReturn(PaymentProviderResult.success("REF-TXN-IR-1"));

        InternalRefundRequest request = new InternalRefundRequest("ORD-IR-1", new BigDecimal("150.00"), "USD", "Auto refund");

        PaymentResponse response = paymentService.processInternalRefund("PAY-IR-1", "REFUND-KEY-01", request);

        assertThat(response.status()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(payment.getRefundIdempotencyKey()).isEqualTo("REFUND-KEY-01");
        assertThat(payment.getRefundTransactionId()).isEqualTo("REF-TXN-IR-1");
    }

    @Test
    @DisplayName("Internal Refund: Idempotent replay with same key returns already REFUNDED payment without calling provider")
    void shouldReturnIdempotentResponseWhenAlreadyRefundedWithSameKey() {
        Payment payment = Payment.create(
                "PAY-IR-2", "ORD-IR-2", 102L, new BigDecimal("75.00"), "USD", "MOCK_CARD", "IDEM-IR-2",
                PaymentStatus.REFUNDED
        );
        payment.markRefunded("REF-TXN-IR-2");
        payment.setRefundIdempotencyKey("REFUND-KEY-02");

        when(paymentRepository.findByPaymentId("PAY-IR-2")).thenReturn(Optional.of(payment));

        InternalRefundRequest request = new InternalRefundRequest("ORD-IR-2", new BigDecimal("75.00"), "USD", "Replay refund");

        PaymentResponse response = paymentService.processInternalRefund("PAY-IR-2", "REFUND-KEY-02", request);

        assertThat(response.status()).isEqualTo(PaymentStatus.REFUNDED);
        verify(paymentProvider, never()).refund(any());
    }

    @Test
    @DisplayName("Internal Refund: Order number mismatch throws PaymentConflictException")
    void shouldRejectInternalRefundWhenOrderNumberMismatches() {
        Payment payment = Payment.create(
                "PAY-IR-3", "ORD-IR-REAL", 103L, new BigDecimal("50.00"), "USD", "MOCK_CARD", "IDEM-IR-3",
                PaymentStatus.SUCCESS
        );

        when(paymentRepository.findByPaymentId("PAY-IR-3")).thenReturn(Optional.of(payment));

        InternalRefundRequest request = new InternalRefundRequest("ORD-IR-WRONG", new BigDecimal("50.00"), "USD", "Wrong order");

        assertThatThrownBy(() -> paymentService.processInternalRefund("PAY-IR-3", "REFUND-KEY-03", request))
                .isInstanceOf(PaymentConflictException.class)
                .hasMessageContaining("Order number does not match payment record");

        verifyNoInteractions(paymentProvider);
    }

    @Test
    @DisplayName("Internal Refund: Amount mismatch throws PaymentConflictException")
    void shouldRejectInternalRefundWhenAmountMismatches() {
        Payment payment = Payment.create(
                "PAY-IR-4", "ORD-IR-4", 104L, new BigDecimal("100.00"), "USD", "MOCK_CARD", "IDEM-IR-4",
                PaymentStatus.SUCCESS
        );

        when(paymentRepository.findByPaymentId("PAY-IR-4")).thenReturn(Optional.of(payment));

        InternalRefundRequest request = new InternalRefundRequest("ORD-IR-4", new BigDecimal("200.00"), "USD", "Mismatched amount");

        assertThatThrownBy(() -> paymentService.processInternalRefund("PAY-IR-4", "REFUND-KEY-04", request))
                .isInstanceOf(PaymentConflictException.class)
                .hasMessageContaining("does not match payment amount");

        verifyNoInteractions(paymentProvider);
    }

    @Test
    @DisplayName("Internal Refund: Provider timeout or UNKNOWN keeps REFUND_PENDING and never marks REFUNDED")
    void shouldPreserveRefundPendingWhenProviderTimesOutOrUnknown() {
        Payment payment = Payment.create(
                "PAY-IR-5", "ORD-IR-5", 105L, new BigDecimal("60.00"), "USD", "MOCK_CARD", "IDEM-IR-5",
                PaymentStatus.SUCCESS
        );
        payment.markSuccess("TXN-IR-5");

        when(paymentRepository.findByPaymentId("PAY-IR-5")).thenReturn(Optional.of(payment));
        when(paymentRepository.saveAndFlush(any(Payment.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(paymentProvider.refund(any())).thenReturn(PaymentProviderResult.unknown("Gateway timed out"));

        InternalRefundRequest request = new InternalRefundRequest("ORD-IR-5", new BigDecimal("60.00"), "USD", "Timeout test");

        PaymentResponse response = paymentService.processInternalRefund("PAY-IR-5", "REFUND-KEY-05", request);

        assertThat(response.status()).isEqualTo(PaymentStatus.REFUND_PENDING);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUND_PENDING);
        assertThat(payment.getRefundTransactionId()).isNull();
    }

    @Test
    @DisplayName("Internal Refund: Identical refund key while already REFUND_PENDING returns state without submitting another provider refund")
    void shouldNotResubmitProviderRefundWhenSameKeyIsAlreadyInRefundPending() {
        Payment payment = Payment.create(
                "PAY-IR-6", "ORD-IR-6", 106L, new BigDecimal("85.00"), "USD", "MOCK_CARD", "IDEM-IR-6",
                PaymentStatus.REFUND_PENDING
        );
        payment.setRefundIdempotencyKey("REFUND-KEY-06");

        when(paymentRepository.findByPaymentId("PAY-IR-6")).thenReturn(Optional.of(payment));

        InternalRefundRequest request = new InternalRefundRequest("ORD-IR-6", new BigDecimal("85.00"), "USD", "Retry refund");

        PaymentResponse response = paymentService.processInternalRefund("PAY-IR-6", "REFUND-KEY-06", request);

        assertThat(response.status()).isEqualTo(PaymentStatus.REFUND_PENDING);
        // Crucial safety guarantee: zero interactions with payment provider refund
        verify(paymentProvider, never()).refund(any());
    }

    @Test
    @DisplayName("Webhook: Valid webhook when payment is not yet in database saves event as PENDING without throwing")
    void shouldPersistWebhookAsPendingWhenPaymentNotFound() {
        byte[] payload = """
                {
                    "id": "evt_hook_1",
                    "event": "payment.captured",
                    "payload": {
                        "payment": {
                            "entity": {
                                "id": "pay_hook_1",
                                "order_id": "order_hook_1",
                                "notes": {
                                    "orderNumber": "ORD-HOOK-1"
                                }
                            }
                        }
                    }
                }
                """.getBytes(java.nio.charset.StandardCharsets.UTF_8);

        when(paymentProvider.verifyWebhookSignature(any(), eq("sig_valid"))).thenReturn(true);
        when(webhookEventRepository.findByEventId("evt_hook_1")).thenReturn(Optional.empty());
        when(webhookEventRepository.save(any(PaymentWebhookEvent.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepository.findByOrderNumber("ORD-HOOK-1")).thenReturn(Optional.empty());

        paymentService.processWebhook(payload, "sig_valid");

        org.mockito.ArgumentCaptor<PaymentWebhookEvent> captor = org.mockito.ArgumentCaptor.forClass(PaymentWebhookEvent.class);
        verify(webhookEventRepository, atLeastOnce()).save(captor.capture());
        PaymentWebhookEvent savedEvent = captor.getValue();
        assertThat(savedEvent.getStatus()).isEqualTo(PaymentWebhookEvent.STATUS_PENDING);
        assertThat(savedEvent.getOrderNumber()).isEqualTo("ORD-HOOK-1");
    }

    @Test
    @DisplayName("Webhook: Valid webhook when payment exists applies SUCCESS transition and marks event PROCESSED")
    void shouldProcessWebhookAndMarkProcessedWhenPaymentFound() {
        byte[] payload = """
                {
                    "id": "evt_hook_2",
                    "event": "payment.captured",
                    "payload": {
                        "payment": {
                            "entity": {
                                "id": "pay_hook_2",
                                "order_id": "order_hook_2",
                                "notes": {
                                    "orderNumber": "ORD-HOOK-2"
                                }
                            }
                        }
                    }
                }
                """.getBytes(java.nio.charset.StandardCharsets.UTF_8);

        Payment payment = Payment.create(
                "PAY-HOOK-2", "ORD-HOOK-2", 42L, new BigDecimal("100.00"), "INR", "RAZORPAY", "IDEM-H2",
                PaymentStatus.PENDING, "order_hook_2", java.time.LocalDateTime.now().plusMinutes(5)
        );

        when(paymentProvider.verifyWebhookSignature(any(), eq("sig_valid"))).thenReturn(true);
        when(webhookEventRepository.findByEventId("evt_hook_2")).thenReturn(Optional.empty());
        when(webhookEventRepository.save(any(PaymentWebhookEvent.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepository.findByOrderNumber("ORD-HOOK-2")).thenReturn(Optional.of(payment));
        when(paymentRepository.saveAndFlush(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        paymentService.processWebhook(payload, "sig_valid");

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
        verify(outboxService).scheduleNotification(eq("ORD-HOOK-2"), eq(PaymentStatus.SUCCESS), eq("PAY-HOOK-2"), eq("pay_hook_2"), eq(null), eq(new BigDecimal("100.00")), eq("INR"));
        org.mockito.ArgumentCaptor<PaymentWebhookEvent> captor = org.mockito.ArgumentCaptor.forClass(PaymentWebhookEvent.class);
        verify(webhookEventRepository, atLeastOnce()).save(captor.capture());
        PaymentWebhookEvent savedEvent = captor.getValue();
        assertThat(savedEvent.getStatus()).isEqualTo(PaymentWebhookEvent.STATUS_PROCESSED);
    }

    @Test
    @DisplayName("Webhook: Duplicate webhook event with status PROCESSED is ignored safely")
    void shouldIgnoreDuplicateProcessedWebhook() {
        byte[] payload = """
                {
                    "id": "evt_hook_dup",
                    "event": "payment.captured",
                    "payload": {
                        "payment": {
                            "entity": {
                                "id": "pay_hook_dup",
                                "order_id": "order_hook_dup"
                            }
                        }
                    }
                }
                """.getBytes(java.nio.charset.StandardCharsets.UTF_8);

        PaymentWebhookEvent existing = PaymentWebhookEvent.processed(
                "evt_hook_dup", "payment.captured", "ORD-DUP", "order_hook_dup", "pay_hook_dup", "{}"
        );

        when(paymentProvider.verifyWebhookSignature(any(), eq("sig_dup"))).thenReturn(true);
        when(webhookEventRepository.findByEventId("evt_hook_dup")).thenReturn(Optional.of(existing));

        paymentService.processWebhook(payload, "sig_dup");

        verify(paymentRepository, never()).findByOrderNumber(any());
        verifyNoInteractions(outboxService);
    }

    @Test
    @DisplayName("Webhook: Invalid signature throws PaymentAccessDeniedException")
    void shouldRejectWebhookWithInvalidSignature() {
        byte[] payload = "{}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        when(paymentProvider.verifyWebhookSignature(any(), eq("invalid_sig"))).thenReturn(false);

        assertThatThrownBy(() -> paymentService.processWebhook(payload, "invalid_sig"))
                .isInstanceOf(PaymentAccessDeniedException.class)
                .hasMessageContaining("Invalid webhook signature");
    }

    @Test
    @DisplayName("Webhook: Older payment.failed event arriving after payment is already SUCCESS does not overwrite SUCCESS")
    void shouldNotOverwriteSuccessWithDeclinedWebhookEvent() {
        byte[] payload = """
                {
                    "id": "evt_hook_late_fail",
                    "event": "payment.failed",
                    "payload": {
                        "payment": {
                            "entity": {
                                "id": "pay_hook_lf",
                                "order_id": "order_hook_lf",
                                "error_description": "Late failure notification",
                                "notes": {
                                    "orderNumber": "ORD-LATE-FAIL"
                                }
                            }
                        }
                    }
                }
                """.getBytes(java.nio.charset.StandardCharsets.UTF_8);

        Payment payment = Payment.create(
                "PAY-LF", "ORD-LATE-FAIL", 42L, new BigDecimal("100.00"), "INR", "RAZORPAY", "IDEM-LF",
                PaymentStatus.SUCCESS, "order_hook_lf", java.time.LocalDateTime.now().plusMinutes(5)
        );
        payment.markSuccess("pay_captured_already");

        when(paymentProvider.verifyWebhookSignature(any(), eq("sig_valid"))).thenReturn(true);
        when(webhookEventRepository.findByEventId("evt_hook_late_fail")).thenReturn(Optional.empty());
        when(webhookEventRepository.save(any(PaymentWebhookEvent.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepository.findByOrderNumber("ORD-LATE-FAIL")).thenReturn(Optional.of(payment));

        paymentService.processWebhook(payload, "sig_valid");

        // Payment status must remain SUCCESS
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
        verify(paymentRepository, never()).saveAndFlush(payment);
    }

    @Test
    @DisplayName("Admin Visibility: getPendingRefundsForAdmin returns pending and failed refunds")
    void shouldProvidePendingRefundsForAdmin() {
        Payment p1 = Payment.create("P-1", "O-1", 1L, new BigDecimal("10.00"), "USD", "CARD", "K-1", PaymentStatus.REFUND_PENDING);
        Payment p2 = Payment.create("P-2", "O-2", 2L, new BigDecimal("20.00"), "USD", "CARD", "K-2", PaymentStatus.REFUND_FAILED);

        when(paymentRepository.findByStatusInOrderByCreatedAtDesc(any())).thenReturn(java.util.List.of(p1, p2));

        java.util.List<PaymentResponse> results = paymentService.getPendingRefundsForAdmin();

        assertThat(results).hasSize(2);
        assertThat(results.get(0).paymentId()).isEqualTo("P-1");
        assertThat(results.get(1).paymentId()).isEqualTo("P-2");
    }

    @Test
    @DisplayName("JWT Forwarding: processPayment forwards customer JWT to OrderServiceClient")
    void shouldForwardCustomerJwtToOrderServiceClient() {
        OrderServiceClient mockOrderClient = mock(OrderServiceClient.class);
        PaymentServiceImpl serviceWithClient = new PaymentServiceImpl(
                paymentRepository,
                paymentProvider,
                mockOrderClient,
                outboxService,
                webhookEventRepository,
                new ObjectMapper(),
                "mock"
        );

        String orderNumber = "ORD-JWT-FWD";
        InternalOrderDto orderDto = new InternalOrderDto(
                orderNumber,
                42L,
                "alice@test.com",
                new BigDecimal("100.00"),
                "USD",
                "PENDING_PAYMENT",
                java.time.LocalDateTime.now().plusMinutes(15)
        );

        when(paymentRepository.findByIdempotencyKey(any())).thenReturn(Optional.empty());
        when(paymentRepository.findByOrderNumber(orderNumber)).thenReturn(Optional.empty());
        when(paymentRepository.saveAndFlush(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(mockOrderClient.getOrderDetails(orderNumber, "customer-jwt-token")).thenReturn(orderDto);
        when(paymentProvider.charge(any())).thenReturn(PaymentProviderResult.success("TXN-JWT"));

        ProcessPaymentRequest request = new ProcessPaymentRequest(orderNumber, 42L, new BigDecimal("100.00"), "USD", "MOCK_CARD");
        PaymentResponse response = serviceWithClient.processPayment("KEY-JWT", request, 42L, false, null, "customer-jwt-token");

        assertThat(response).isNotNull();
        assertThat(response.status()).isEqualTo(PaymentStatus.SUCCESS);
        verify(mockOrderClient).getOrderDetails(orderNumber, "customer-jwt-token");
    }

    @Test
    @DisplayName("Validation: should reject payment when currency does not match authoritative order currency")
    void shouldRejectPaymentWhenCurrencyMismatches() {
        OrderServiceClient mockOrderClient = mock(OrderServiceClient.class);
        PaymentServiceImpl serviceWithClient = new PaymentServiceImpl(
                paymentRepository,
                paymentProvider,
                mockOrderClient,
                outboxService,
                webhookEventRepository,
                new ObjectMapper(),
                "mock"
        );

        String orderNumber = "ORD-CURR-MISMATCH";
        InternalOrderDto orderDto = new InternalOrderDto(
                orderNumber,
                42L,
                "alice@test.com",
                new BigDecimal("100.00"),
                "EUR",
                "PENDING_PAYMENT",
                java.time.LocalDateTime.now().plusMinutes(15)
        );

        when(paymentRepository.findByIdempotencyKey(any())).thenReturn(Optional.empty());
        when(paymentRepository.findByOrderNumber(orderNumber)).thenReturn(Optional.empty());
        when(mockOrderClient.getOrderDetails(orderNumber, "jwt")).thenReturn(orderDto);

        ProcessPaymentRequest request = new ProcessPaymentRequest(orderNumber, 42L, new BigDecimal("100.00"), "USD", "MOCK_CARD");

        assertThatThrownBy(() -> serviceWithClient.processPayment("KEY-CURR", request, 42L, false, null, "jwt"))
                .isInstanceOf(PaymentConflictException.class)
                .hasMessageContaining("Payment currency USD does not match order currency EUR");
    }

    @Test
    @DisplayName("Provider Security: should reject RAZORPAY request when server provider is configured as mock")
    void shouldRejectRazorpayWhenProviderIsMock() {
        ProcessPaymentRequest request = new ProcessPaymentRequest("ORD-RZP-ON-MOCK", 42L, new BigDecimal("100.00"), "USD", "RAZORPAY");
        when(paymentRepository.findByIdempotencyKey(any())).thenReturn(Optional.empty());
        when(paymentRepository.findByOrderNumber("ORD-RZP-ON-MOCK")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> paymentService.processPayment("KEY-RZP", request, 42L, false, null, "jwt"))
                .isInstanceOf(PaymentConflictException.class)
                .hasMessageContaining("Razorpay payment provider is not enabled on this instance");
    }

    @Test
    @DisplayName("Provider Security: should reject MOCK payment request when server provider is configured as razorpay")
    void shouldRejectMockWhenProviderIsRazorpay() {
        PaymentServiceImpl razorpayService = new PaymentServiceImpl(
                paymentRepository,
                paymentProvider,
                null,
                outboxService,
                webhookEventRepository,
                new ObjectMapper(),
                "razorpay"
        );

        ProcessPaymentRequest request = new ProcessPaymentRequest("ORD-MOCK-ON-RZP", 42L, new BigDecimal("100.00"), "USD", "MOCK_CARD");
        when(paymentRepository.findByIdempotencyKey(any())).thenReturn(Optional.empty());
        when(paymentRepository.findByOrderNumber("ORD-MOCK-ON-RZP")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> razorpayService.processPayment("KEY-MOCK", request, 42L, false, null, "jwt"))
                .isInstanceOf(PaymentConflictException.class)
                .hasMessageContaining("Mock payment is disabled on this instance");
    }
}


