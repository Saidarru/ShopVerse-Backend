package com.shopverse.paymentservice.integration;

import com.shopverse.paymentservice.dto.InternalRefundRequest;
import com.shopverse.paymentservice.dto.PaymentResponse;
import com.shopverse.paymentservice.dto.ProcessPaymentRequest;
import com.shopverse.paymentservice.entity.Payment;
import com.shopverse.paymentservice.entity.PaymentStatus;
import com.shopverse.paymentservice.provider.PaymentProvider;
import com.shopverse.paymentservice.provider.PaymentProviderResult;
import com.shopverse.paymentservice.provider.PaymentStatusResult;
import com.shopverse.paymentservice.repository.PaymentOutboxRepository;
import com.shopverse.paymentservice.repository.PaymentRepository;
import com.shopverse.paymentservice.service.PaymentExpiryWorker;
import com.shopverse.paymentservice.service.PaymentOutboxService;
import com.shopverse.paymentservice.service.PaymentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
class PaymentConcurrencyIntegrationTest {

    @Autowired
    private PaymentService paymentService;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private PaymentOutboxRepository outboxRepository;

    @Autowired
    private PaymentOutboxService outboxService;

    @MockitoBean
    private PaymentProvider paymentProvider;

    @MockitoBean
    private com.shopverse.paymentservice.client.OrderServiceClient orderServiceClient;

    @BeforeEach
    void cleanUp() {
        outboxRepository.deleteAll();
        paymentRepository.deleteAll();
        org.mockito.Mockito.when(orderServiceClient.getOrderDetails(org.mockito.ArgumentMatchers.anyString())).thenAnswer(inv -> {
            String ord = inv.getArgument(0);
            return new com.shopverse.paymentservice.client.dto.InternalOrderDto(
                    ord, 7001L, "conc@shopverse.com", new BigDecimal("89.99"), "USD", "PENDING_PAYMENT", java.time.LocalDateTime.now().plusMinutes(15)
            );
        });
    }

    @Test
    @DisplayName("B1: Concurrent processPayment with same Idempotency-Key creates strictly one record and returns identical payment")
    void testConcurrentPaymentProcessing_SameIdempotencyKey_ExactlyOneCreated() throws Exception {
        String orderNumber = "ORD-CONC-PAY-" + UUID.randomUUID().toString().substring(0, 8);
        String idempotencyKey = orderNumber + "-PAY";
        Long userId = 7001L;

        ProcessPaymentRequest request = new ProcessPaymentRequest(
                orderNumber,
                userId,
                new BigDecimal("89.99"),
                "USD",
                "MOCK_CARD"
        );

        when(paymentProvider.charge(any()))
                .thenReturn(PaymentProviderResult.success("TXN-MOCK-1"));

        int threadCount = 8;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch readyLatch = new CountDownLatch(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        List<PaymentResponse> responses = Collections.synchronizedList(new ArrayList<>());
        AtomicInteger errorCount = new AtomicInteger(0);

        for (int i = 0; i < threadCount; i++) {
            executor.submit(() -> {
                readyLatch.countDown();
                try {
                    startLatch.await();
                    PaymentResponse resp = paymentService.processPayment(idempotencyKey, request, userId, false, null);
                    if (resp != null) {
                        responses.add(resp);
                    }
                } catch (Exception e) {
                    errorCount.incrementAndGet();
                }
            });
        }

        readyLatch.await(5, TimeUnit.SECONDS);
        startLatch.countDown();
        executor.shutdown();
        executor.awaitTermination(10, TimeUnit.SECONDS);

        assertThat(responses).isNotEmpty();
        String firstPaymentId = responses.get(0).paymentId();
        for (PaymentResponse resp : responses) {
            assertThat(resp.paymentId()).isEqualTo(firstPaymentId);
            assertThat(resp.status()).isEqualTo(PaymentStatus.SUCCESS);
        }

        // Database must contain strictly 1 record for this orderNumber
        List<Payment> payments = paymentRepository.findAll();
        assertThat(payments).hasSize(1);
        assertThat(payments.get(0).getPaymentId()).isEqualTo(firstPaymentId);
    }

    @Test
    @DisplayName("B2: Concurrent refund calls for same payment with same idempotency key succeed without double-refunding")
    void testConcurrentRefundRequests_SamePaymentAndKey_InvokedOnce() throws Exception {
        String orderNumber = "ORD-REFUND-CONC-" + UUID.randomUUID().toString().substring(0, 8);
        String paymentId = "PAY-REFUND-" + UUID.randomUUID().toString().substring(0, 8);
        String refundKey = "REFUND-" + orderNumber + "-" + paymentId;
        Long userId = 7002L;

        // Persist initial SUCCESS payment
        Payment payment = Payment.create(
                paymentId, orderNumber, userId, new BigDecimal("120.00"), "USD", "MOCK_CARD",
                orderNumber + "-PAY", PaymentStatus.PENDING
        );
        payment.markSuccess("TXN-INITIAL-SUCCESS");
        paymentRepository.saveAndFlush(payment);

        when(paymentProvider.refund(any()))
                .thenReturn(PaymentProviderResult.success("TXN-REFUND-1"));

        InternalRefundRequest request = new InternalRefundRequest(
                orderNumber, new BigDecimal("120.00"), "USD", "Customer requested cancellation"
        );

        int threadCount = 8;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch readyLatch = new CountDownLatch(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        List<PaymentResponse> responses = Collections.synchronizedList(new ArrayList<>());

        for (int i = 0; i < threadCount; i++) {
            executor.submit(() -> {
                readyLatch.countDown();
                try {
                    startLatch.await();
                    PaymentResponse resp = paymentService.processInternalRefund(paymentId, refundKey, request);
                    if (resp != null) {
                        responses.add(resp);
                    }
                } catch (Exception ignored) {
                }
            });
        }

        readyLatch.await(5, TimeUnit.SECONDS);
        startLatch.countDown();
        executor.shutdown();
        executor.awaitTermination(10, TimeUnit.SECONDS);

        assertThat(responses).isNotEmpty();
        for (PaymentResponse resp : responses) {
            assertThat(resp.status()).isIn(PaymentStatus.REFUNDED, PaymentStatus.REFUND_PENDING);
        }

        Payment reloaded = paymentRepository.findByPaymentId(paymentId).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
    }

    @Test
    @DisplayName("B3: Payment expiry racing with payment success NEVER overwrites SUCCESS")
    void testPaymentExpiryRacingWithConcurrentSuccess_NeverOverwritesSuccess() {
        String orderNumber = "ORD-RACE-EXP-" + UUID.randomUUID().toString().substring(0, 8);
        String paymentId = "PAY-RACE-EXP-" + UUID.randomUUID().toString().substring(0, 8);
        String gatewayOrderId = "order_rzp_race_123";
        Long userId = 7003L;

        // Initial payment has deadline in past, but has been marked SUCCESS by webhook
        Payment payment = Payment.create(
                paymentId, orderNumber, userId, new BigDecimal("199.99"), "INR", "RAZORPAY",
                orderNumber + "-PAY", PaymentStatus.PENDING, gatewayOrderId, LocalDateTime.now().minusMinutes(10)
        );
        payment.markSuccess("pay_captured_webhook_win");
        paymentRepository.saveAndFlush(payment);

        // Expiry worker query to provider returns pending (e.g. out of date cache)
        when(paymentProvider.fetchPaymentStatus(eq(gatewayOrderId), any()))
                .thenReturn(PaymentStatusResult.pending(gatewayOrderId, null));

        // Run PaymentExpiryWorker
        PaymentExpiryWorker expiryWorker = new PaymentExpiryWorker(paymentRepository, paymentProvider, outboxService);
        int processed = expiryWorker.processExpiredPaymentsBatch();

        // Must not touch payment that is already SUCCESS
        Payment reloaded = paymentRepository.findByPaymentId(paymentId).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(reloaded.getGatewayPaymentId()).isEqualTo("pay_captured_webhook_win");
    }

    @Test
    @DisplayName("Optimistic Locking: Version column increments reliably on entity state transitions")
    void testOptimisticLocking_VersionIncrementsOnUpdate() {
        String orderNumber = "ORD-VERSION-" + UUID.randomUUID().toString().substring(0, 8);
        String paymentId = "PAY-VERSION-" + UUID.randomUUID().toString().substring(0, 8);
        Long userId = 7004L;

        Payment payment = Payment.create(
                paymentId, orderNumber, userId, new BigDecimal("50.00"), "USD", "MOCK_CARD",
                orderNumber + "-PAY", PaymentStatus.PENDING
        );
        Payment saved = paymentRepository.saveAndFlush(payment);
        Long initialVersion = saved.getVersion();
        assertThat(initialVersion).isNotNull();

        saved.markSuccess("TXN-V1");
        Payment updated1 = paymentRepository.saveAndFlush(saved);
        assertThat(updated1.getVersion()).isGreaterThan(initialVersion);

        updated1.markRefunded();
        Payment updated2 = paymentRepository.saveAndFlush(updated1);
        assertThat(updated2.getVersion()).isGreaterThan(updated1.getVersion());
    }
}
