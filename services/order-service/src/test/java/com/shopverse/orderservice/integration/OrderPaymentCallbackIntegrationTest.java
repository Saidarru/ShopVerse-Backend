package com.shopverse.orderservice.integration;

import com.shopverse.orderservice.client.PaymentServiceClient;
import com.shopverse.orderservice.client.ProductInventoryClient;
import com.shopverse.orderservice.client.dto.ReservationResponse;
import com.shopverse.orderservice.dto.OrderResponse;
import com.shopverse.orderservice.dto.PaymentCallbackRequest;
import com.shopverse.orderservice.entity.Order;
import com.shopverse.orderservice.entity.OrderInventoryReleaseOutbox;
import com.shopverse.orderservice.entity.OrderItem;
import com.shopverse.orderservice.entity.OrderOutbox;
import com.shopverse.orderservice.entity.OrderRefundOutbox;
import com.shopverse.orderservice.entity.OrderSaga;
import com.shopverse.orderservice.entity.OrderStatus;
import com.shopverse.orderservice.entity.SagaState;
import com.shopverse.orderservice.event.OrderCreatedEvent;
import com.shopverse.orderservice.exception.InvalidOrderStateException;
import com.shopverse.orderservice.repository.OrderInventoryReleaseOutboxRepository;
import com.shopverse.orderservice.repository.OrderOutboxRepository;
import com.shopverse.orderservice.repository.OrderRefundOutboxRepository;
import com.shopverse.orderservice.repository.OrderRepository;
import com.shopverse.orderservice.repository.OrderSagaRepository;
import com.shopverse.orderservice.service.InventoryReleaseOutboxWorker;
import com.shopverse.orderservice.service.OrderService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@SpringBootTest
@ActiveProfiles("test")
class OrderPaymentCallbackIntegrationTest {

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

    private InventoryReleaseOutboxWorker inventoryReleaseWorker;


    @MockitoBean
    private ProductInventoryClient inventoryClient;

    @MockitoBean
    private PaymentServiceClient paymentClient;

    private Order createTestOrderWithItem(String orderNumber, Long userId, OrderStatus status) {
        Order order = Order.create(
                orderNumber,
                "idem-" + orderNumber,
                "fp-" + orderNumber,
                userId,
                "buyer" + userId + "@shopverse.com",
                new BigDecimal("150.00"),
                "INR",
                "100 Technology Square, Cambridge, MA",
                "100 Technology Square, Cambridge, MA",
                status,
                "SYSTEM"
        );
        OrderItem item = OrderItem.create(
                "RES-" + orderNumber,
                501L,
                "Wireless Mechanical Keyboard",
                "TECH-KB-01",
                new BigDecimal("150.00"),
                1,
                new BigDecimal("150.00")
        );
        order.addItem(item);
        return order;
    }

    private OrderSaga createTestSaga(String sagaId, String orderNumber, Long userId, SagaState state) {
        OrderSaga saga = OrderSaga.create(
                sagaId,
                orderNumber,
                userId,
                "idem-" + orderNumber,
                "fp-" + orderNumber,
                "{\"items\":[{\"productId\":501,\"quantity\":1}]}"
        );
        saga.transition(state, "Test setup");
        return saga;
    }

    @Test
    @DisplayName("1. Payment callback SUCCESS on PENDING_PAYMENT order confirms stock, order, and publishes outbox event")
    void testPaymentCallback_Success_ConfirmsOrderAndSaga() {
        String orderNumber = "ORD-CB-SUCCESS-01";
        String sagaId = UUID.randomUUID().toString();
        Long userId = 2001L;

        Order order = createTestOrderWithItem(orderNumber, userId, OrderStatus.PENDING_PAYMENT);
        orderRepository.save(order);

        OrderSaga saga = createTestSaga(sagaId, orderNumber, userId, SagaState.PAYMENT_PENDING);
        sagaRepository.save(saga);

        when(inventoryClient.confirm(eq("RES-" + orderNumber)))
                .thenReturn(new ReservationResponse("RES-" + orderNumber, orderNumber, 501L, "Keyboard", "TECH-KB", new BigDecimal("150.00"), 1, "CONFIRMED", LocalDateTime.now(), null, null, null));

        PaymentCallbackRequest callback = new PaymentCallbackRequest(
                orderNumber, "PAY-CB-01", "SUCCESS", "pay_rzp_success_1", null,
                order.getTotalAmount(), order.getCurrency()
        );

        // Act
        orderService.handlePaymentCallback(orderNumber, callback);

        // Assert 1: Inventory confirm was invoked
        verify(inventoryClient, times(1)).confirm(eq("RES-" + orderNumber));

        // Assert 2: Order status transitioned to CONFIRMED
        Order updatedOrder = orderRepository.findByOrderNumber(orderNumber).orElseThrow();
        assertThat(updatedOrder.getStatus()).isEqualTo(OrderStatus.CONFIRMED);

        // Assert 3: Saga transitioned to COMPLETED
        OrderSaga updatedSaga = sagaRepository.findBySagaId(sagaId).orElseThrow();
        assertThat(updatedSaga.getState()).isEqualTo(SagaState.COMPLETED);

        // Assert 4: OrderCreatedEvent was published to transactional Outbox
        boolean hasOrderCreatedEvent = outboxRepository.existsByAggregateIdAndEventType(orderNumber, OrderCreatedEvent.EVENT_TYPE);
        assertThat(hasOrderCreatedEvent).isTrue();
    }

    @Test
    @DisplayName("2. Payment callback DECLINED on PENDING_PAYMENT order cancels order, fails saga, and releases inventory")
    void testPaymentCallback_Declined_CancelsOrderAndReleasesInventory() {
        String orderNumber = "ORD-CB-DECLINED-02";
        String sagaId = UUID.randomUUID().toString();
        Long userId = 2002L;

        Order order = createTestOrderWithItem(orderNumber, userId, OrderStatus.PENDING_PAYMENT);
        orderRepository.save(order);

        OrderSaga saga = createTestSaga(sagaId, orderNumber, userId, SagaState.PAYMENT_PENDING);
        sagaRepository.save(saga);

        PaymentCallbackRequest callback = new PaymentCallbackRequest(
                orderNumber, "PAY-CB-02", "DECLINED", null, "Card expired"
        );

        // Act
        orderService.handlePaymentCallback(orderNumber, callback);

        // Assert 1: Inventory release was invoked
        verify(inventoryClient, times(1)).release(eq("RES-" + orderNumber), contains("Payment DECLINED"));

        // Assert 2: Order status transitioned to CANCELLED
        Order updatedOrder = orderRepository.findByOrderNumber(orderNumber).orElseThrow();
        assertThat(updatedOrder.getStatus()).isEqualTo(OrderStatus.CANCELLED);

        // Assert 3: Saga transitioned to FAILED
        OrderSaga updatedSaga = sagaRepository.findBySagaId(sagaId).orElseThrow();
        assertThat(updatedSaga.getState()).isEqualTo(SagaState.FAILED);

        // Assert 4: No OrderCreatedEvent published
        boolean hasOrderCreatedEvent = outboxRepository.existsByAggregateIdAndEventType(orderNumber, OrderCreatedEvent.EVENT_TYPE);
        assertThat(hasOrderCreatedEvent).isFalse();
    }

    @Test
    @DisplayName("3. Payment callback EXPIRED on PENDING_PAYMENT order cancels order and releases stock")
    void testPaymentCallback_Expired_CancelsOrderAndReleasesInventory() {
        String orderNumber = "ORD-CB-EXPIRED-03";
        String sagaId = UUID.randomUUID().toString();
        Long userId = 2003L;

        Order order = createTestOrderWithItem(orderNumber, userId, OrderStatus.PENDING_PAYMENT);
        orderRepository.save(order);

        OrderSaga saga = createTestSaga(sagaId, orderNumber, userId, SagaState.PAYMENT_PENDING);
        sagaRepository.save(saga);

        PaymentCallbackRequest callback = new PaymentCallbackRequest(
                orderNumber, "PAY-CB-03", "EXPIRED", null, "5-minute deadline exceeded"
        );

        // Act
        orderService.handlePaymentCallback(orderNumber, callback);

        // Assert: Inventory released and order CANCELLED
        verify(inventoryClient, times(1)).release(eq("RES-" + orderNumber), contains("Payment EXPIRED"));

        Order updatedOrder = orderRepository.findByOrderNumber(orderNumber).orElseThrow();
        assertThat(updatedOrder.getStatus()).isEqualTo(OrderStatus.CANCELLED);

        OrderSaga updatedSaga = sagaRepository.findBySagaId(sagaId).orElseThrow();
        assertThat(updatedSaga.getState()).isEqualTo(SagaState.FAILED);
    }

    @Test
    @DisplayName("4. Rule F Auto-Refund: Late payment callback SUCCESS for already CANCELLED order triggers automatic refund")
    void testPaymentCallback_LateSuccessForCancelledOrder_TriggersAutoRefund() {
        String orderNumber = "ORD-CB-LATE-04";
        Long userId = 2004L;

        Order order = createTestOrderWithItem(orderNumber, userId, OrderStatus.CANCELLED);
        orderRepository.save(order);

        PaymentCallbackRequest callback = new PaymentCallbackRequest(
                orderNumber, "PAY-CB-LATE-04", "SUCCESS", "pay_rzp_late_4", null,
                order.getTotalAmount(), order.getCurrency()
        );

        // Act
        orderService.handlePaymentCallback(orderNumber, callback);

        // Assert: Durable auto-refund persisted in OrderRefundOutbox
        String refundKey = "REFUND-" + orderNumber + "-PAY-CB-LATE-04";
        OrderRefundOutbox refundRecord = refundOutboxRepository.findByRefundIdempotencyKey(refundKey).orElseThrow();
        assertThat(refundRecord.getStatus()).isEqualTo("PENDING");
        assertThat(refundRecord.getAmount()).isEqualByComparingTo(new BigDecimal("150.00"));
        assertThat(refundRecord.getOrderNumber()).isEqualTo(orderNumber);
        assertThat(refundRecord.getPaymentId()).isEqualTo("PAY-CB-LATE-04");

        // Inventory confirm is NEVER called
        verify(inventoryClient, never()).confirm(anyString());

        // Order remains CANCELLED
        Order updatedOrder = orderRepository.findByOrderNumber(orderNumber).orElseThrow();
        assertThat(updatedOrder.getStatus()).isEqualTo(OrderStatus.CANCELLED);
    }

    @Test
    @DisplayName("5. Rule F Auto-Refund: SUCCESS callback when inventory confirmation fails (15m reservation TTL expired) cancels order and refunds")
    void testPaymentCallback_InventoryConfirmFails_CancelsOrderAndTriggersAutoRefund() {
        String orderNumber = "ORD-CB-EXPINV-05";
        String sagaId = UUID.randomUUID().toString();
        Long userId = 2005L;

        Order order = createTestOrderWithItem(orderNumber, userId, OrderStatus.PENDING_PAYMENT);
        orderRepository.save(order);

        OrderSaga saga = createTestSaga(sagaId, orderNumber, userId, SagaState.PAYMENT_PENDING);
        sagaRepository.save(saga);

        // Simulate reservation TTL expired (inventory confirm throws runtime exception)
        when(inventoryClient.confirm(eq("RES-" + orderNumber)))
                .thenThrow(new RuntimeException("Reservation RES-" + orderNumber + " has expired"));

        PaymentCallbackRequest callback = new PaymentCallbackRequest(
                orderNumber, "PAY-CB-EXPINV-05", "SUCCESS", "pay_rzp_expinv_5", null,
                order.getTotalAmount(), order.getCurrency()
        );

        // Act
        orderService.handlePaymentCallback(orderNumber, callback);

        // Assert 1: Inventory confirm was attempted
        verify(inventoryClient, times(1)).confirm(eq("RES-" + orderNumber));

        // Assert 2: Order cancelled
        Order updatedOrder = orderRepository.findByOrderNumber(orderNumber).orElseThrow();
        assertThat(updatedOrder.getStatus()).isEqualTo(OrderStatus.CANCELLED);

        // Assert 3: Durable auto-refund persisted in OrderRefundOutbox
        String refundKey = "REFUND-" + orderNumber + "-PAY-CB-EXPINV-05";
        OrderRefundOutbox refundRecord = refundOutboxRepository.findByRefundIdempotencyKey(refundKey).orElseThrow();
        assertThat(refundRecord.getStatus()).isEqualTo("PENDING");
        assertThat(refundRecord.getAmount()).isEqualByComparingTo(new BigDecimal("150.00"));
        assertThat(refundRecord.getOrderNumber()).isEqualTo(orderNumber);
        assertThat(refundRecord.getPaymentId()).isEqualTo("PAY-CB-EXPINV-05");
    }

    @Test
    @DisplayName("6. Idempotent duplicate callback on already CONFIRMED order is ignored safely")
    void testPaymentCallback_AlreadyConfirmed_IdempotentlyIgnored() {
        String orderNumber = "ORD-CB-DUP-06";
        Long userId = 2006L;

        Order order = createTestOrderWithItem(orderNumber, userId, OrderStatus.CONFIRMED);
        orderRepository.save(order);

        PaymentCallbackRequest callback = new PaymentCallbackRequest(
                orderNumber, "PAY-CB-06", "SUCCESS", "pay_rzp_dup_6", null,
                order.getTotalAmount(), order.getCurrency()
        );

        // Act
        orderService.handlePaymentCallback(orderNumber, callback);

        // Assert: No duplicate inventory confirm, no refund outbox created
        verify(inventoryClient, never()).confirm(anyString());
        assertThat(refundOutboxRepository.findByRefundIdempotencyKey("REFUND-" + orderNumber + "-PAY-CB-06")).isEmpty();
    }

    @Test
    @DisplayName("7. Cancel CONFIRMED order atomically persists PENDING refund in OrderRefundOutbox, updates status to CANCELLED, and releases inventory")
    void testCancelOrder_ConfirmedOrder_AtomicallySchedulesRefundInOutboxAndCancelsOrder() {
        String orderNumber = "ORD-CANCEL-CONF-07";
        Long userId = 2007L;

        Order order = createTestOrderWithItem(orderNumber, userId, OrderStatus.CONFIRMED);
        order.setPaymentId("PAY-RZP-CONF-07");
        Order savedOrder = orderRepository.save(order);

        // Act
        OrderResponse response = orderService.cancelOrder(savedOrder.getId(), userId, false, "Customer changed mind");

        // Assert 1: Response status is CANCELLED
        assertThat(response.status()).isEqualTo(OrderStatus.CANCELLED);

        // Assert 2: Database status is CANCELLED and paymentId preserved
        Order reloadedOrder = orderRepository.findByOrderNumber(orderNumber).orElseThrow();
        assertThat(reloadedOrder.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(reloadedOrder.getPaymentId()).isEqualTo("PAY-RZP-CONF-07");

        // Assert 3: Refund record in order_refund_outbox is persisted with status PENDING, authoritative amount and currency
        String expectedKey = "REFUND-" + orderNumber + "-PAY-RZP-CONF-07";
        OrderRefundOutbox refund = refundOutboxRepository.findByRefundIdempotencyKey(expectedKey).orElseThrow();
        assertThat(refund.getStatus()).isEqualTo("PENDING");
        assertThat(refund.getAmount()).isEqualByComparingTo(new BigDecimal("150.00"));
        assertThat(refund.getCurrency()).isEqualTo("INR");
        assertThat(refund.getPaymentId()).isEqualTo("PAY-RZP-CONF-07");
        assertThat(refund.getOrderNumber()).isEqualTo(orderNumber);
        assertThat(refund.getReason()).isEqualTo("Customer changed mind");

        // Assert 4: Inventory release was invoked with correct reservation ID and reason
        verify(inventoryClient, times(1)).release(eq("RES-" + orderNumber), eq("Customer changed mind"));
    }

    @Test
    @DisplayName("8. Cancel already CANCELLED order is idempotent: returns CANCELLED, does not create duplicate refund outbox record or release inventory again")
    void testCancelOrder_AlreadyCancelled_IdempotentNoDuplicateRefund() {
        String orderNumber = "ORD-CANCEL-DUP-08";
        Long userId = 2008L;

        Order order = createTestOrderWithItem(orderNumber, userId, OrderStatus.CONFIRMED);
        order.setPaymentId("PAY-RZP-DUP-08");
        Order savedOrder = orderRepository.save(order);

        // First cancel
        orderService.cancelOrder(savedOrder.getId(), userId, false, "First cancel");
        List<OrderRefundOutbox> firstRefunds = refundOutboxRepository.findByOrderNumber(orderNumber);
        assertThat(firstRefunds).hasSize(1);

        // Second cancel
        OrderResponse secondResponse = orderService.cancelOrder(savedOrder.getId(), userId, false, "Second cancel");
        assertThat(secondResponse.status()).isEqualTo(OrderStatus.CANCELLED);

        // Verify outbox count remains exactly 1
        List<OrderRefundOutbox> secondRefunds = refundOutboxRepository.findByOrderNumber(orderNumber);
        assertThat(secondRefunds).hasSize(1);
    }

    @Test
    @DisplayName("9. Cancel PENDING_PAYMENT order cancels order, releases inventory, and does NOT create refund outbox record")
    void testCancelOrder_PendingPayment_NoRefundCreated() {
        String orderNumber = "ORD-CANCEL-PENDING-09";
        Long userId = 2009L;

        Order order = createTestOrderWithItem(orderNumber, userId, OrderStatus.PENDING_PAYMENT);
        Order savedOrder = orderRepository.save(order);

        // Act
        OrderResponse response = orderService.cancelOrder(savedOrder.getId(), userId, false, "Payment timeout");

        // Assert
        assertThat(response.status()).isEqualTo(OrderStatus.CANCELLED);
        List<OrderRefundOutbox> refunds = refundOutboxRepository.findByOrderNumber(orderNumber);
        assertThat(refunds).isEmpty();
        verify(inventoryClient, times(1)).release(eq("RES-" + orderNumber), eq("Payment timeout"));
    }

    @Test
    @DisplayName("10. Cancel CONFIRMED order missing paymentId throws InvalidOrderStateException, rolls back transaction, leaving order CONFIRMED and no refund outbox")
    void testCancelOrder_ConfirmedMissingPaymentId_RollsBack() {
        String orderNumber = "ORD-CANCEL-NOPAY-10";
        Long userId = 2010L;

        Order order = createTestOrderWithItem(orderNumber, userId, OrderStatus.CONFIRMED);
        // paymentId is null
        assertThat(order.getPaymentId()).isNull();
        Order savedOrder = orderRepository.save(order);

        // Act & Assert
        org.junit.jupiter.api.Assertions.assertThrows(
                InvalidOrderStateException.class,
                () -> orderService.cancelOrder(savedOrder.getId(), userId, false, "Cancel without paymentId")
        );

        // Assert database state: order remains CONFIRMED, no refund record created
        Order reloadedOrder = orderRepository.findByOrderNumber(orderNumber).orElseThrow();
        assertThat(reloadedOrder.getStatus()).isEqualTo(OrderStatus.CONFIRMED);

        List<OrderRefundOutbox> refunds = refundOutboxRepository.findByOrderNumber(orderNumber);
        assertThat(refunds).isEmpty();

        List<OrderInventoryReleaseOutbox> releases = releaseOutboxRepository.findByOrderNumber(orderNumber);
        assertThat(releases).isEmpty();
    }

    @Test
    @DisplayName("11. Cancel order when Product Service is available immediately releases stock and marks release outbox COMPLETED")
    void testCancelOrder_ProductServiceAvailable_SchedulesAndCompletesRelease() {
        String orderNumber = "ORD-CANCEL-REL-11";
        Long userId = 2011L;

        Order order = createTestOrderWithItem(orderNumber, userId, OrderStatus.PENDING_PAYMENT);
        Order savedOrder = orderRepository.save(order);

        when(inventoryClient.release(eq("RES-" + orderNumber), any()))
                .thenReturn(new ReservationResponse("RES-" + orderNumber, orderNumber, 501L, "Keyboard", "SKU-KB", new BigDecimal("150.00"), 1, "RELEASED", LocalDateTime.now(), LocalDateTime.now(), null, "User cancelled"));

        // Act
        OrderResponse response = orderService.cancelOrder(savedOrder.getId(), userId, false, "User cancelled");

        // Assert
        assertThat(response.status()).isEqualTo(OrderStatus.CANCELLED);
        String releaseKey = "RELEASE-" + orderNumber + "-RES-" + orderNumber;
        OrderInventoryReleaseOutbox releaseItem = releaseOutboxRepository.findByReleaseIdempotencyKey(releaseKey).orElseThrow();
        assertThat(releaseItem.getStatus()).isEqualTo("COMPLETED");
        assertThat(releaseItem.getProcessedAt()).isNotNull();
    }

    @Test
    @DisplayName("12. Cancel order when Product Service is unavailable persists PENDING release outbox, then background worker retries successfully")
    void testCancelOrder_ProductServiceUnavailable_DurableWorkerRetriesSuccessfully() {
        releaseOutboxRepository.deleteAll();
        inventoryReleaseWorker = new InventoryReleaseOutboxWorker(releaseOutboxRepository, inventoryClient);

        String orderNumber = "ORD-CANCEL-REL-12";
        Long userId = 2012L;

        Order order = createTestOrderWithItem(orderNumber, userId, OrderStatus.PENDING_PAYMENT);
        Order savedOrder = orderRepository.save(order);

        // Simulate Product Service downtime during cancellation
        when(inventoryClient.release(eq("RES-" + orderNumber), any()))
                .thenThrow(new RuntimeException("Product Service is DOWN"));

        // Act 1: Cancel order - should NOT fail or block despite Product Service being down
        OrderResponse response = orderService.cancelOrder(savedOrder.getId(), userId, false, "Customer cancel");

        // Assert 1: Order is cancelled and release outbox is persisted as PENDING
        assertThat(response.status()).isEqualTo(OrderStatus.CANCELLED);
        String releaseKey = "RELEASE-" + orderNumber + "-RES-" + orderNumber;
        OrderInventoryReleaseOutbox releaseItem = releaseOutboxRepository.findByReleaseIdempotencyKey(releaseKey).orElseThrow();
        assertThat(releaseItem.getStatus()).isEqualTo("PENDING");

        // Act 2: Product Service recovers
        when(inventoryClient.release(eq("RES-" + orderNumber), any()))
                .thenReturn(new ReservationResponse("RES-" + orderNumber, orderNumber, 501L, "Keyboard", "SKU-KB", new BigDecimal("150.00"), 1, "RELEASED", LocalDateTime.now(), LocalDateTime.now(), null, "Customer cancel"));

        // Act 3: Background worker processes pending batch
        int processedCount = inventoryReleaseWorker.processPendingBatch();

        // Assert 2: Record was claimed, dispatched, and marked COMPLETED
        assertThat(processedCount).isEqualTo(1);
        OrderInventoryReleaseOutbox updatedReleaseItem = releaseOutboxRepository.findByReleaseIdempotencyKey(releaseKey).orElseThrow();
        assertThat(updatedReleaseItem.getStatus()).isEqualTo("COMPLETED");
        assertThat(updatedReleaseItem.getProcessedAt()).isNotNull();

        // Act 4: Repeated worker execution does not release again
        int secondRunCount = inventoryReleaseWorker.processPendingBatch();
        assertThat(secondRunCount).isZero();
    }

    @Test
    @DisplayName("13. Cancel CONFIRMED order atomically persists both refund outbox and inventory release outbox")
    void testCancelOrder_ConfirmedOrder_AtomicallyPersistsBothRefundAndInventoryOutbox() {
        String orderNumber = "ORD-CANCEL-DUAL-13";
        Long userId = 2013L;

        Order order = createTestOrderWithItem(orderNumber, userId, OrderStatus.CONFIRMED);
        order.setPaymentId("PAY-DUAL-13");
        Order savedOrder = orderRepository.save(order);

        when(inventoryClient.release(eq("RES-" + orderNumber), any()))
                .thenReturn(new ReservationResponse("RES-" + orderNumber, orderNumber, 501L, "Keyboard", "SKU-KB", new BigDecimal("150.00"), 1, "RELEASED", LocalDateTime.now(), LocalDateTime.now(), null, "Dual outbox test"));

        // Act
        OrderResponse response = orderService.cancelOrder(savedOrder.getId(), userId, false, "Dual outbox test");

        // Assert 1: Order cancelled
        assertThat(response.status()).isEqualTo(OrderStatus.CANCELLED);

        // Assert 2: Refund outbox record persisted
        String refundKey = "REFUND-" + orderNumber + "-PAY-DUAL-13";
        OrderRefundOutbox refund = refundOutboxRepository.findByRefundIdempotencyKey(refundKey).orElseThrow();
        assertThat(refund.getStatus()).isEqualTo("PENDING");
        assertThat(refund.getAmount()).isEqualByComparingTo(new BigDecimal("150.00"));

        // Assert 3: Inventory release outbox record persisted and completed
        String releaseKey = "RELEASE-" + orderNumber + "-RES-" + orderNumber;
        OrderInventoryReleaseOutbox release = releaseOutboxRepository.findByReleaseIdempotencyKey(releaseKey).orElseThrow();
        assertThat(release.getStatus()).isEqualTo("COMPLETED");
    }

    @Test
    @DisplayName("14. Rule: Payment callback with mismatched amount (underpayment/tampered) cancels order and triggers automatic refund")
    void testPaymentCallback_AmountMismatch_CancelsOrderAndTriggersAutoRefund() {
        String orderNumber = "ORD-CB-MISMATCH-14";
        String sagaId = UUID.randomUUID().toString();
        Long userId = 2014L;

        Order order = createTestOrderWithItem(orderNumber, userId, OrderStatus.PENDING_PAYMENT);
        orderRepository.save(order);

        OrderSaga saga = createTestSaga(sagaId, orderNumber, userId, SagaState.PAYMENT_PENDING);
        sagaRepository.save(saga);

        // Callback reports payment of 10.00 instead of order's 150.00
        PaymentCallbackRequest callback = new PaymentCallbackRequest(
                orderNumber, "PAY-CB-MISMATCH-14", "SUCCESS", "pay_rzp_mismatch", null,
                new BigDecimal("10.00"), "USD"
        );

        // Act
        orderService.handlePaymentCallback(orderNumber, callback);

        // Assert 1: Inventory confirm is NEVER called, inventory release is called
        verify(inventoryClient, never()).confirm(anyString());
        verify(inventoryClient, times(1)).release(eq("RES-" + orderNumber), contains("Payment amount mismatch"));

        // Assert 2: Order status transitioned to CANCELLED
        Order updatedOrder = orderRepository.findByOrderNumber(orderNumber).orElseThrow();
        assertThat(updatedOrder.getStatus()).isEqualTo(OrderStatus.CANCELLED);

        // Assert 3: Saga transitioned to FAILED
        OrderSaga updatedSaga = sagaRepository.findBySagaId(sagaId).orElseThrow();
        assertThat(updatedSaga.getState()).isEqualTo(SagaState.FAILED);

        // Assert 4: Durable refund scheduled for the tampered paid amount (10.00)
        String refundKey = "REFUND-" + orderNumber + "-PAY-CB-MISMATCH-14";
        OrderRefundOutbox refund = refundOutboxRepository.findByRefundIdempotencyKey(refundKey).orElseThrow();
        assertThat(refund.getStatus()).isEqualTo("PENDING");
        assertThat(refund.getAmount()).isEqualByComparingTo(new BigDecimal("10.00"));
    }

    @Test
    @DisplayName("15. Rule: Payment callback with mismatched currency cancels order and triggers automatic refund")
    void testPaymentCallback_CurrencyMismatch_CancelsOrderAndTriggersAutoRefund() {
        String orderNumber = "ORD-CB-CURR-15";
        String sagaId = UUID.randomUUID().toString();
        Long userId = 2015L;

        Order order = createTestOrderWithItem(orderNumber, userId, OrderStatus.PENDING_PAYMENT);
        orderRepository.save(order);

        OrderSaga saga = createTestSaga(sagaId, orderNumber, userId, SagaState.PAYMENT_PENDING);
        sagaRepository.save(saga);

        // Callback reports payment in EUR instead of order's currency
        PaymentCallbackRequest callback = new PaymentCallbackRequest(
                orderNumber, "PAY-CB-CURR-15", "SUCCESS", "pay_rzp_curr", null,
                new BigDecimal("150.00"), "EUR"
        );

        // Act
        orderService.handlePaymentCallback(orderNumber, callback);

        // Assert 1: Inventory confirm is NEVER called, inventory release is called
        verify(inventoryClient, never()).confirm(anyString());
        verify(inventoryClient, times(1)).release(eq("RES-" + orderNumber), contains("Payment amount mismatch"));

        // Assert 2: Order status transitioned to CANCELLED
        Order updatedOrder = orderRepository.findByOrderNumber(orderNumber).orElseThrow();
        assertThat(updatedOrder.getStatus()).isEqualTo(OrderStatus.CANCELLED);

        // Assert 3: Saga transitioned to FAILED
        OrderSaga updatedSaga = sagaRepository.findBySagaId(sagaId).orElseThrow();
        assertThat(updatedSaga.getState()).isEqualTo(SagaState.FAILED);

        // Assert 4: Durable refund scheduled for the paid amount and EUR currency
        String refundKey = "REFUND-" + orderNumber + "-PAY-CB-CURR-15";
        OrderRefundOutbox refund = refundOutboxRepository.findByRefundIdempotencyKey(refundKey).orElseThrow();
        assertThat(refund.getStatus()).isEqualTo("PENDING");
        assertThat(refund.getAmount()).isEqualByComparingTo(new BigDecimal("150.00"));
        assertThat(refund.getCurrency()).isEqualTo("EUR");
    }
}
