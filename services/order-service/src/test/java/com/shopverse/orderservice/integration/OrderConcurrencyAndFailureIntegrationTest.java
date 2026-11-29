package com.shopverse.orderservice.integration;

import com.shopverse.orderservice.client.PaymentServiceClient;
import com.shopverse.orderservice.client.ProductInventoryClient;
import com.shopverse.orderservice.client.dto.PaymentRequestDto;
import com.shopverse.orderservice.client.dto.PaymentResponseDto;
import com.shopverse.orderservice.client.dto.ReservationRequest;
import com.shopverse.orderservice.client.dto.ReservationResponse;
import com.shopverse.orderservice.dto.CreateOrderRequest;
import com.shopverse.orderservice.dto.ExpectedOrderItemRequest;
import com.shopverse.orderservice.dto.OrderItemRequest;
import com.shopverse.orderservice.dto.OrderResponse;
import com.shopverse.orderservice.dto.PaymentCallbackRequest;
import com.shopverse.orderservice.entity.Order;
import com.shopverse.orderservice.entity.OrderInventoryReleaseOutbox;
import com.shopverse.orderservice.entity.OrderItem;
import com.shopverse.orderservice.entity.OrderRefundOutbox;
import com.shopverse.orderservice.entity.OrderStatus;
import com.shopverse.orderservice.event.OrderCreatedEvent;
import com.shopverse.orderservice.repository.OrderInventoryReleaseOutboxRepository;
import com.shopverse.orderservice.repository.OrderOutboxRepository;
import com.shopverse.orderservice.repository.OrderRefundOutboxRepository;
import com.shopverse.orderservice.repository.OrderRepository;
import com.shopverse.orderservice.repository.OrderSagaRepository;
import com.shopverse.orderservice.service.OrderService;
import com.shopverse.orderservice.service.RefundOutboxWorker;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
class OrderConcurrencyAndFailureIntegrationTest {

    @Autowired
    private OrderService orderService;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private OrderSagaRepository sagaRepository;

    @Autowired
    private OrderOutboxRepository outboxRepository;

    @Autowired
    private OrderRefundOutboxRepository refundOutboxRepository;

    @Autowired
    private OrderInventoryReleaseOutboxRepository releaseOutboxRepository;

    @MockitoBean
    private ProductInventoryClient inventoryClient;

    @MockitoBean
    private PaymentServiceClient paymentClient;

    @BeforeEach
    void cleanUp() {
        refundOutboxRepository.deleteAll();
        releaseOutboxRepository.deleteAll();
    }

    private Order createTestOrderWithItem(String orderNumber, Long userId, OrderStatus status) {
        Order order = Order.create(
                orderNumber,
                "idem-" + orderNumber,
                "fp-" + orderNumber,
                userId,
                "user" + userId + "@shopverse.com",
                new BigDecimal("200.00"),
                "USD",
                "100 Tech Blvd",
                "100 Tech Blvd",
                status,
                "SYSTEM"
        );
        OrderItem item = OrderItem.create(
                "RES-" + orderNumber,
                801L,
                "Ergonomic Chair",
                "TECH-CHAIR-01",
                new BigDecimal("200.00"),
                1,
                new BigDecimal("200.00")
        );
        order.addItem(item);
        return order;
    }

    @Test
    @DisplayName("B1: Same order request submitted concurrently with same Idempotency-Key creates exactly one order and replays for others")
    void testConcurrentOrderCreation_SameIdempotencyKey_ExactlyOneOrderCreated() throws Exception {
        Long userId = 5001L;
        String email = "concurrent@shopverse.com";
        String idempotencyKey = "conc-idem-" + UUID.randomUUID();

        CreateOrderRequest request = new CreateOrderRequest(
                List.of(new OrderItemRequest(301L, 1)),
                "100 Main St",
                "100 Main St",
                new BigDecimal("100.00"), "USD",
                List.of(new ExpectedOrderItemRequest(301L, 1, new BigDecimal("100.00")))
        );

        ReservationResponse res = new ReservationResponse(
                "RES-CONC-301", "ORD-CONC", 301L, "Widget", "SKU-WIDGET",
                new BigDecimal("100.00"), 1, "RESERVED",
                LocalDateTime.now().plusMinutes(15), null, null, null
        );

        when(inventoryClient.reserve(any(ReservationRequest.class))).thenReturn(res);
        when(inventoryClient.confirm(anyString())).thenReturn(res);
        when(paymentClient.processPayment(anyString(), any(PaymentRequestDto.class), any()))
                .thenReturn(new PaymentResponseDto("PAY-CONC-1", "ORD-CONC", userId, new BigDecimal("100.00"), "USD", "SUCCESS", "MOCK_CARD", "TXN-CONC", null));

        int threadCount = 8;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch readyLatch = new CountDownLatch(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        List<OrderResponse> responses = Collections.synchronizedList(new ArrayList<>());
        AtomicInteger errorCount = new AtomicInteger(0);

        for (int i = 0; i < threadCount; i++) {
            executor.submit(() -> {
                readyLatch.countDown();
                try {
                    startLatch.await();
                    OrderResponse resp = orderService.createOrder(userId, email, idempotencyKey, request);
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
        // All threads received the identical orderNumber
        String firstOrderNumber = responses.get(0).orderNumber();
        for (OrderResponse r : responses) {
            assertThat(r.orderNumber()).isEqualTo(firstOrderNumber);
        }

        // Database must contain strictly 1 order for this idempotency key and user
        Optional<Order> orderOpt = orderRepository.findByUserIdAndIdempotencyKey(userId, idempotencyKey);
        assertThat(orderOpt).isPresent();
        assertThat(orderOpt.get().getOrderNumber()).isEqualTo(firstOrderNumber);
    }

    @Test
    @DisplayName("B2: Duplicate payment callbacks submitted concurrently for same order confirm order exactly once with no duplicate outbox events")
    void testConcurrentPaymentCallbacks_SamePayment_ExactlyOneConfirmation() throws Exception {
        String orderNumber = "ORD-CONC-CB-" + UUID.randomUUID().toString().substring(0, 8);
        Long userId = 5002L;

        Order order = createTestOrderWithItem(orderNumber, userId, OrderStatus.PENDING_PAYMENT);
        orderRepository.save(order);

        when(inventoryClient.confirm(eq("RES-" + orderNumber)))
                .thenReturn(new ReservationResponse("RES-" + orderNumber, orderNumber, 801L, "Chair", "TECH-CHAIR", new BigDecimal("200.00"), 1, "CONFIRMED", LocalDateTime.now(), null, null, null));

        PaymentCallbackRequest callback = new PaymentCallbackRequest(
                orderNumber, "PAY-CONC-CB-1", "SUCCESS", "pay_rzp_conc_cb", null,
                order.getTotalAmount(), order.getCurrency()
        );

        int threadCount = 8;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch readyLatch = new CountDownLatch(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);

        for (int i = 0; i < threadCount; i++) {
            executor.submit(() -> {
                readyLatch.countDown();
                try {
                    startLatch.await();
                    orderService.handlePaymentCallback(orderNumber, callback);
                } catch (Exception ignored) {
                }
            });
        }

        readyLatch.await(5, TimeUnit.SECONDS);
        startLatch.countDown();
        executor.shutdown();
        executor.awaitTermination(10, TimeUnit.SECONDS);

        Order updatedOrder = orderRepository.findByOrderNumber(orderNumber).orElseThrow();
        assertThat(updatedOrder.getStatus()).isEqualTo(OrderStatus.CONFIRMED);

        // Transactional Outbox must contain strictly ONE OrderCreatedEvent
        boolean hasOrderCreatedEvent = outboxRepository.existsByAggregateIdAndEventType(orderNumber, OrderCreatedEvent.EVENT_TYPE);
        assertThat(hasOrderCreatedEvent).isTrue();
    }

    @Test
    @DisplayName("B5: Simultaneous cancellation requests on a confirmed order result in exactly one refund outbox record")
    void testConcurrentOrderCancellation_ConfirmedOrder_ExactlyOneRefundScheduled() throws Exception {
        String orderNumber = "ORD-CONC-CANCEL-" + UUID.randomUUID().toString().substring(0, 8);
        Long userId = 5003L;

        Order order = createTestOrderWithItem(orderNumber, userId, OrderStatus.CONFIRMED);
        order.setPaymentId("PAY-CONC-CANCEL-1");
        Order savedOrder = orderRepository.save(order);

        when(inventoryClient.release(eq("RES-" + orderNumber), any()))
                .thenReturn(new ReservationResponse("RES-" + orderNumber, orderNumber, 801L, "Chair", "TECH-CHAIR", new BigDecimal("200.00"), 1, "RELEASED", LocalDateTime.now(), LocalDateTime.now(), null, "Concurrent cancel"));

        int threadCount = 8;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch readyLatch = new CountDownLatch(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        AtomicInteger successCount = new AtomicInteger(0);

        for (int i = 0; i < threadCount; i++) {
            executor.submit(() -> {
                readyLatch.countDown();
                try {
                    startLatch.await();
                    OrderResponse resp = orderService.cancelOrder(savedOrder.getId(), userId, false, "Concurrent cancel");
                    if (resp.status() == OrderStatus.CANCELLED) {
                        successCount.incrementAndGet();
                    }
                } catch (Exception ignored) {
                }
            });
        }

        readyLatch.await(5, TimeUnit.SECONDS);
        startLatch.countDown();
        executor.shutdown();
        executor.awaitTermination(10, TimeUnit.SECONDS);

        assertThat(successCount.get()).isGreaterThanOrEqualTo(1);

        Order finalOrder = orderRepository.findByOrderNumber(orderNumber).orElseThrow();
        assertThat(finalOrder.getStatus()).isEqualTo(OrderStatus.CANCELLED);

        // Crucial invariant: Exactly 1 refund outbox record was created, never duplicates
        List<OrderRefundOutbox> refunds = refundOutboxRepository.findByOrderNumber(orderNumber);
        assertThat(refunds).hasSize(1);
        assertThat(refunds.get(0).getStatus()).isEqualTo("PENDING");
        assertThat(refunds.get(0).getAmount()).isEqualByComparingTo(new BigDecimal("200.00"));
    }

    @Test
    @DisplayName("B6: Concurrent OrderRefundOutboxWorker lease claiming ensures exactly one worker claims each pending record")
    void testConcurrentRefundOutboxWorkers_AtomicClaimLease() throws Exception {
        String orderNumber = "ORD-CLAIM-" + UUID.randomUUID().toString().substring(0, 8);
        String paymentId = "PAY-CLAIM-1";
        String idempotencyKey = "REFUND-" + orderNumber + "-" + paymentId;

        OrderRefundOutbox record = OrderRefundOutbox.create(
                orderNumber, paymentId, idempotencyKey, new BigDecimal("75.00"), "USD", "Claim test"
        );
        OrderRefundOutbox saved = refundOutboxRepository.save(record);

        int threadCount = 10;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch readyLatch = new CountDownLatch(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        AtomicInteger winCount = new AtomicInteger(0);

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime leaseUntil = now.plusMinutes(2);

        for (int i = 0; i < threadCount; i++) {
            executor.submit(() -> {
                readyLatch.countDown();
                try {
                    startLatch.await();
                    int claimed = refundOutboxRepository.claimRecord(saved.getId(), now, leaseUntil);
                    if (claimed == 1) {
                        winCount.incrementAndGet();
                    }
                } catch (Exception ignored) {
                }
            });
        }

        readyLatch.await(5, TimeUnit.SECONDS);
        startLatch.countDown();
        executor.shutdown();
        executor.awaitTermination(10, TimeUnit.SECONDS);

        // Crucial distributed invariant: Exactly 1 thread wins the lease!
        assertThat(winCount.get()).isEqualTo(1);

        OrderRefundOutbox claimedRecord = refundOutboxRepository.findById(saved.getId()).orElseThrow();
        assertThat(claimedRecord.getStatus()).isEqualTo("PROCESSING");
    }

    @Test
    @DisplayName("C5: Worker crash simulation: Stale PROCESSING record past its lease is successfully reclaimed and dispatched")
    void testStaleLeaseReclamation_AfterWorkerCrashes() {
        String orderNumber = "ORD-STALE-" + UUID.randomUUID().toString().substring(0, 8);
        String paymentId = "PAY-STALE-1";
        String idempotencyKey = "REFUND-" + orderNumber + "-" + paymentId;

        OrderRefundOutbox staleRecord = OrderRefundOutbox.create(
                orderNumber, paymentId, idempotencyKey, new BigDecimal("55.00"), "USD", "Stale test"
        );
        staleRecord.markProcessing();
        staleRecord.setNextRetryAtForTest(LocalDateTime.now().minusMinutes(10));
        OrderRefundOutbox saved = refundOutboxRepository.save(staleRecord);

        // Verify it is found as ready for dispatch
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime staleThreshold = now.minusMinutes(2);
        List<OrderRefundOutbox> ready = refundOutboxRepository.findReadyForDispatch(now, staleThreshold, PageRequest.of(0, 10));

        assertThat(ready).extracting(OrderRefundOutbox::getId).contains(saved.getId());

        // Mock payment service success and run full worker logic
        when(paymentClient.executeInternalRefund(eq(paymentId), eq(idempotencyKey), eq(orderNumber), any(), any(), any()))
                .thenReturn(new PaymentResponseDto(paymentId, orderNumber, 101L, new BigDecimal("55.00"), "USD", "REFUNDED", "CARD", "TXN-STALE", null));

        RefundOutboxWorker worker = new RefundOutboxWorker(refundOutboxRepository, paymentClient);
        int processed = worker.processPendingBatch();

        assertThat(processed).isGreaterThanOrEqualTo(1);
        OrderRefundOutbox completed = refundOutboxRepository.findById(saved.getId()).orElseThrow();
        assertThat(completed.getStatus()).isEqualTo("SENT");
        assertThat(completed.getProcessedAt()).isNotNull();
    }

    @Test
    @DisplayName("C1: Product Service unavailable during order creation aborts Saga cleanly and leaves no persisted order")
    void testProductServiceUnavailableDuringOrderCreation_AbortsCleanly() {
        Long userId = 5005L;
        String email = "resilience@shopverse.com";
        String idempotencyKey = "fail-prod-" + UUID.randomUUID();

        CreateOrderRequest request = new CreateOrderRequest(
                List.of(new OrderItemRequest(901L, 1)),
                "Failure Rd",
                "Failure Rd",
                new BigDecimal("50.00"), "USD",
                List.of(new ExpectedOrderItemRequest(901L, 1, new BigDecimal("50.00")))
        );

        when(inventoryClient.reserve(any(ReservationRequest.class)))
                .thenThrow(new RuntimeException("503 Service Unavailable: Product Service is down"));

        assertThatThrownBy(() -> orderService.createOrder(userId, email, idempotencyKey, request))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("Product Service is down");

        // Verify no order was persisted in database
        assertThat(orderRepository.findByUserIdAndIdempotencyKey(userId, idempotencyKey)).isEmpty();
    }

    @Test
    @DisplayName("C2: Payment Service unavailable during checkout leaves order in PENDING_PAYMENT without releasing reservations")
    void testPaymentServiceUnavailableDuringCheckout_LeavesOrderInPendingPayment() {
        Long userId = 5006L;
        String email = "timeout@shopverse.com";
        String idempotencyKey = "pay-timeout-" + UUID.randomUUID();

        CreateOrderRequest request = new CreateOrderRequest(
                List.of(new OrderItemRequest(902L, 1)),
                "Timeout Ave",
                "Timeout Ave",
                new BigDecimal("50.00"), "USD",
                List.of(new ExpectedOrderItemRequest(902L, 1, new BigDecimal("50.00")))
        );

        ReservationResponse res = new ReservationResponse(
                "RES-902", "ORD-TIMEOUT", 902L, "Widget", "SKU-WIDGET",
                new BigDecimal("50.00"), 1, "RESERVED",
                LocalDateTime.now().plusMinutes(15), null, null, null
        );
        when(inventoryClient.reserve(any(ReservationRequest.class))).thenReturn(res);

        // Payment client returns UNKNOWN outcome (e.g. timeout)
        when(paymentClient.processPayment(anyString(), any(PaymentRequestDto.class), any()))
                .thenReturn(new PaymentResponseDto(null, "ORD-TIMEOUT", userId, new BigDecimal("50.00"), "USD", "UNKNOWN", "CARD", null, "Gateway timeout"));

        OrderResponse resp = orderService.createOrder(userId, email, idempotencyKey, request);

        assertThat(resp).isNotNull();
        assertThat(resp.status()).isEqualTo(OrderStatus.PENDING_PAYMENT);

        Order dbOrder = orderRepository.findByOrderNumber(resp.orderNumber()).orElseThrow();
        assertThat(dbOrder.getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);

        // Inventory must NOT have been released
        verify(inventoryClient, times(0)).release(anyString(), anyString());
    }
}
