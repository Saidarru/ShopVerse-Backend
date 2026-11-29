package com.shopverse.orderservice.service;

import com.fasterxml.jackson.databind.ObjectMapper;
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
import com.shopverse.orderservice.entity.Order;
import com.shopverse.orderservice.entity.OrderItem;
import com.shopverse.orderservice.entity.OrderOutbox;
import com.shopverse.orderservice.entity.OrderSaga;
import com.shopverse.orderservice.entity.OrderStatus;
import com.shopverse.orderservice.entity.SagaState;
import com.shopverse.orderservice.exception.IdempotencyConflictException;
import com.shopverse.orderservice.exception.InventoryAllocationException;
import com.shopverse.orderservice.exception.InvalidOrderStateException;
import com.shopverse.orderservice.exception.OrderAccessDeniedException;
import com.shopverse.orderservice.repository.OrderOutboxRepository;
import com.shopverse.orderservice.repository.OrderRepository;
import com.shopverse.orderservice.repository.OrderSagaRepository;
import com.shopverse.orderservice.util.RequestFingerprintUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock
    private ProductInventoryClient inventoryClient;

    @Mock
    private PaymentServiceClient paymentClient;

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private OrderOutboxRepository outboxRepository;

    @Mock
    private OrderSagaRepository sagaRepository;

    @Mock
    private OrderRefundOutboxService refundOutboxService;

    @Mock
    private OrderInventoryReleaseOutboxService inventoryReleaseOutboxService;

    @Mock
    private AdminAuditLogService adminAuditLogService;

    @Mock
    private com.shopverse.orderservice.shipment.repository.ShipmentRepository shipmentRepository;

    private ObjectMapper objectMapper;
    private OrderPersistenceService persistenceService;
    private OrderSagaOrchestrator sagaOrchestrator;
    private OrderServiceImpl orderService;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper().findAndRegisterModules();
        persistenceService = new OrderPersistenceService(orderRepository, outboxRepository, sagaRepository, objectMapper);
        sagaOrchestrator = new OrderSagaOrchestrator(inventoryClient, paymentClient, persistenceService, orderRepository, sagaRepository, objectMapper);
        orderService = new OrderServiceImpl(sagaOrchestrator, orderRepository, inventoryClient, paymentClient, refundOutboxService, inventoryReleaseOutboxService);
        orderService.setAdminAuditLogService(adminAuditLogService);
        orderService.setShipmentRepository(shipmentRepository);
    }

    @Test
    @DisplayName("Create Order: Multi-item success reserves inventory, persists order, and confirms reservations")
    void testCreateOrder_Success() {
        CreateOrderRequest request = new CreateOrderRequest(
                List.of(
                        new OrderItemRequest(1L, 2),
                        new OrderItemRequest(2L, 1)
                ),
                "123 Tech Lane, Austin, TX",
                "123 Tech Lane, Austin, TX",
                new BigDecimal("109.97"), "USD",
                List.of(
                        new ExpectedOrderItemRequest(1L, 2, new BigDecimal("29.99")),
                        new ExpectedOrderItemRequest(2L, 1, new BigDecimal("49.99"))
                )
        );

        ReservationResponse res1 = new ReservationResponse(
                "RES-1", "ORD-1", 1L, "Wireless Mouse", "TECH-WM-01",
                new BigDecimal("29.99"), 2, "RESERVED",
                LocalDateTime.now().plusMinutes(15), null, null, null
        );
        ReservationResponse res2 = new ReservationResponse(
                "RES-2", "ORD-1", 2L, "USB-C Hub", "TECH-HUB-02",
                new BigDecimal("49.99"), 1, "RESERVED",
                LocalDateTime.now().plusMinutes(15), null, null, null
        );

        when(inventoryClient.reserve(any(ReservationRequest.class)))
                .thenReturn(res1)
                .thenReturn(res2);

        when(sagaRepository.save(any(OrderSaga.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(outboxRepository.save(any(OrderOutbox.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(sagaRepository.findBySagaId(anyString())).thenReturn(Optional.of(
                OrderSaga.create("saga-1", "ORD-1", 10L, "key-1", "fp-1", "{}")
        ));
        when(paymentClient.processPayment(anyString(), any(PaymentRequestDto.class), any())).thenReturn(
                new PaymentResponseDto("PAY-1", "ORD-1", 10L, new BigDecimal("109.97"), "USD", "SUCCESS", "MOCK_CARD", "TXN-1", null)
        );

        OrderResponse response = orderService.createOrder(10L, "buyer@shopverse.com", "key-1", request);

        assertThat(response).isNotNull();
        assertThat(response.items()).hasSize(2);
        // (29.99 * 2) + (49.99 * 1) = 59.98 + 49.99 = 109.97
        assertThat(response.totalAmount()).isEqualByComparingTo(new BigDecimal("109.97"));
        assertThat(response.status()).isEqualTo(OrderStatus.CONFIRMED);

        // Verify confirm was called for both reservations
        verify(inventoryClient, times(1)).confirm(res1.reservationId());
        verify(inventoryClient, times(1)).confirm(res2.reservationId());
        verify(paymentClient, times(1)).processPayment(endsWith("-PAY"), any(), any());
        // Verify outbox event was saved
        verify(outboxRepository, times(1)).save(any(OrderOutbox.class));
    }

    @Test
    @DisplayName("Create Order: Failure on 2nd item triggers compensation release of 1st item and aborts")
    void testCreateOrder_SecondItemFails_CompensatesFirst() {
        CreateOrderRequest request = new CreateOrderRequest(
                List.of(
                        new OrderItemRequest(1L, 1),
                        new OrderItemRequest(2L, 5) // out of stock
                ),
                "456 Elm St", "456 Elm St",
                new BigDecimal("135.00"), "USD",
                List.of(
                        new ExpectedOrderItemRequest(1L, 1, new BigDecimal("35.00")),
                        new ExpectedOrderItemRequest(2L, 5, new BigDecimal("20.00"))
                )
        );

        ReservationResponse res1 = new ReservationResponse(
                "RES-SUCCESS-1", "ORD-1", 1L, "Laptop Stand", "TECH-LS-01",
                new BigDecimal("35.00"), 1, "RESERVED",
                LocalDateTime.now().plusMinutes(15), null, null, null
        );

        when(inventoryClient.reserve(any(ReservationRequest.class)))
                .thenReturn(res1)
                .thenThrow(new InventoryAllocationException(2L, "Insufficient available stock"));

        when(sagaRepository.save(any(OrderSaga.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(sagaRepository.findBySagaId(anyString())).thenReturn(Optional.of(
                OrderSaga.create("saga-2", "ORD-1", 10L, "key-2", "fp-2", "{}")
        ));

        assertThatThrownBy(() -> orderService.createOrder(10L, "buyer@shopverse.com", "key-2", request))
                .isInstanceOf(InventoryAllocationException.class)
                .hasMessageContaining("Insufficient available stock");

        // Verify release was called for item 1 during compensation!
        verify(inventoryClient, times(1)).release(eq(res1.reservationId()), anyString());
        // Verify order was never saved
        verify(orderRepository, never()).save(any(Order.class));
        verify(outboxRepository, never()).save(any(OrderOutbox.class));
    }

    @Test
    @DisplayName("Create Order: Idempotent replay returns existing order when fingerprint matches")
    void testCreateOrder_IdempotentReplay() {
        CreateOrderRequest request = new CreateOrderRequest(
                List.of(new OrderItemRequest(1L, 1)),
                "789 Oak Ave", "789 Oak Ave",
                new BigDecimal("50.00"), "USD",
                List.of(new ExpectedOrderItemRequest(1L, 1, new BigDecimal("50.00")))
        );

        String fp = RequestFingerprintUtil.calculateFingerprint(request);

        Order existing = Order.create(
                "ORD-EXISTING-99", "idem-key-99", fp, 10L, "buyer@shopverse.com",
                new BigDecimal("50.00"), "USD", "789 Oak Ave", "789 Oak Ave",
                OrderStatus.PENDING_PAYMENT, "SYSTEM"
        );
        OrderItem existingItem = OrderItem.create(
                "RES-99", 1L, "Test Product", "SKU-99",
                new BigDecimal("50.00"), 1, new BigDecimal("50.00")
        );
        existing.addItem(existingItem);

        when(orderRepository.findByUserIdAndIdempotencyKey(10L, "idem-key-99"))
                .thenReturn(Optional.of(existing));

        OrderResponse response = orderService.createOrder(10L, "buyer@shopverse.com", "idem-key-99", request);

        assertThat(response.orderNumber()).isEqualTo("ORD-EXISTING-99");
        assertThat(response.items()).hasSize(1);
        assertThat(response.items().get(0).productName()).isEqualTo("Test Product");
        assertThat(response.items().get(0).lineTotal()).isEqualByComparingTo(new BigDecimal("50.00"));
        verifyNoInteractions(inventoryClient);
    }

    @Test
    @DisplayName("Create Order: Idempotency conflict throws IdempotencyConflictException when fingerprint differs")
    void testCreateOrder_IdempotencyConflict() {
        CreateOrderRequest request1 = new CreateOrderRequest(
                List.of(new OrderItemRequest(1L, 1)),
                "789 Oak Ave", "789 Oak Ave",
                new BigDecimal("50.00"), "USD",
                List.of(new ExpectedOrderItemRequest(1L, 1, new BigDecimal("50.00")))
        );

        Order existing = Order.create(
                "ORD-EXISTING-99", "idem-key-99", "DIFFERENT-FINGERPRINT", 10L, "buyer@shopverse.com",
                new BigDecimal("50.00"), "USD", "789 Oak Ave", "789 Oak Ave",
                OrderStatus.PENDING_PAYMENT, "SYSTEM"
        );

        when(orderRepository.findByUserIdAndIdempotencyKey(10L, "idem-key-99"))
                .thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> orderService.createOrder(10L, "buyer@shopverse.com", "idem-key-99", request1))
                .isInstanceOf(IdempotencyConflictException.class)
                .hasMessageContaining("already used with different request parameters");

        verifyNoInteractions(inventoryClient);
    }

    @Test
    @DisplayName("Get Order By ID: User can view own order")
    void testGetOrderById_Owner() {
        Order order = Order.create(
                "ORD-101", "key-101", "fp", 20L, "user20@example.com",
                new BigDecimal("100.00"), "USD", "Address", "Address",
                OrderStatus.PENDING_PAYMENT, "SYSTEM"
        );

        when(orderRepository.findByIdWithItems(1L)).thenReturn(Optional.of(order));

        OrderResponse response = orderService.getOrderById(1L, 20L, false);
        assertThat(response.orderNumber()).isEqualTo("ORD-101");
    }

    @Test
    @DisplayName("Get Order By ID: Non-owner non-admin user is rejected with 403 Forbidden")
    void testGetOrderById_AccessDenied() {
        Order order = Order.create(
                "ORD-101", "key-101", "fp", 20L, "user20@example.com",
                new BigDecimal("100.00"), "USD", "Address", "Address",
                OrderStatus.PENDING_PAYMENT, "SYSTEM"
        );

        when(orderRepository.findByIdWithItems(1L)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.getOrderById(1L, 999L, false))
                .isInstanceOf(OrderAccessDeniedException.class)
                .hasMessageContaining("You do not have permission");
    }

    @Test
    @DisplayName("Get Order By ID: Admin can view any user's order")
    void testGetOrderById_Admin() {
        Order order = Order.create(
                "ORD-101", "key-101", "fp", 20L, "user20@example.com",
                new BigDecimal("100.00"), "USD", "Address", "Address",
                OrderStatus.PENDING_PAYMENT, "SYSTEM"
        );

        when(orderRepository.findByIdWithItems(1L)).thenReturn(Optional.of(order));

        OrderResponse response = orderService.getOrderById(1L, 999L, true);
        assertThat(response.orderNumber()).isEqualTo("ORD-101");
    }

    @Test
    @DisplayName("Cancel Order: Successfully cancels PENDING_PAYMENT order, releases stock, and does NOT schedule refund")
    void testCancelOrder_PendingPayment_Success() {
        Order order = Order.create(
                "ORD-CANCEL-1", "k", "fp", 30L, "user30@example.com",
                new BigDecimal("50.00"), "USD", "Addr", "Addr",
                OrderStatus.PENDING_PAYMENT, "SYSTEM"
        );
        OrderItem item = OrderItem.create("RES-CANCEL-ITEM", 1L, "Widget", "WIDGET-01",
                new BigDecimal("50.00"), 1, new BigDecimal("50.00"));
        order.addItem(item);

        when(orderRepository.findByIdWithItems(10L)).thenReturn(Optional.of(order));
        when(orderRepository.save(any(Order.class))).thenAnswer(i -> i.getArgument(0));

        OrderResponse response = orderService.cancelOrder(10L, 30L, false, "Customer changed mind");

        assertThat(response.status()).isEqualTo(OrderStatus.CANCELLED);
        verify(inventoryReleaseOutboxService, times(1)).scheduleRelease(eq("ORD-CANCEL-1"), eq("RES-CANCEL-ITEM"), eq("Customer changed mind"));
        verify(inventoryClient, times(1)).release(eq("RES-CANCEL-ITEM"), eq("Customer changed mind"));
        verifyNoInteractions(refundOutboxService);
        verifyNoInteractions(adminAuditLogService);
    }

    @Test
    @DisplayName("Cancel Order: Successfully cancels CONFIRMED order, releases stock, and schedules durable refund")
    void testCancelOrder_Confirmed_SchedulesRefundAndReleasesStock() {
        Order order = Order.create(
                "ORD-CONFIRMED-1", "k", "fp", 30L, "user30@example.com",
                new BigDecimal("120.50"), "USD", "Addr", "Addr",
                OrderStatus.CONFIRMED, "SYSTEM"
        );
        order.setPaymentId("PAY-CONFIRMED-99");
        OrderItem item = OrderItem.create("RES-CONFIRMED-ITEM", 1L, "Widget", "WIDGET-01",
                new BigDecimal("120.50"), 1, new BigDecimal("120.50"));
        order.addItem(item);

        when(orderRepository.findByIdWithItems(20L)).thenReturn(Optional.of(order));
        when(orderRepository.save(any(Order.class))).thenAnswer(i -> i.getArgument(0));

        OrderResponse response = orderService.cancelOrder(20L, 30L, false, "Item defective");

        assertThat(response.status()).isEqualTo(OrderStatus.CANCELLED);
        verify(refundOutboxService, times(1)).scheduleRefund(
                eq("ORD-CONFIRMED-1"),
                eq("PAY-CONFIRMED-99"),
                eq(new BigDecimal("120.50")),
                eq("USD"),
                eq("Item defective")
        );
        verify(inventoryReleaseOutboxService, times(1)).scheduleRelease(eq("ORD-CONFIRMED-1"), eq("RES-CONFIRMED-ITEM"), eq("Item defective"));
        verify(inventoryClient, times(1)).release(eq("RES-CONFIRMED-ITEM"), eq("Item defective"));
        verify(orderRepository, times(1)).save(order);
    }

    @Test
    @DisplayName("Cancel Order: CONFIRMED order missing paymentId throws InvalidOrderStateException, saves nothing, and schedules no refund")
    void testCancelOrder_Confirmed_MissingPaymentId_ThrowsException() {
        Order order = Order.create(
                "ORD-CONFIRMED-NOPAY", "k", "fp", 30L, "user30@example.com",
                new BigDecimal("80.00"), "USD", "Addr", "Addr",
                OrderStatus.CONFIRMED, "SYSTEM"
        );
        assertThat(order.getPaymentId()).isNull();

        when(orderRepository.findByIdWithItems(21L)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.cancelOrder(21L, 30L, false, "Cancel reason"))
                .isInstanceOf(InvalidOrderStateException.class)
                .hasMessageContaining("missing payment information for refund processing");

        verifyNoInteractions(refundOutboxService);
        verifyNoInteractions(inventoryReleaseOutboxService);
        verify(orderRepository, never()).save(any(Order.class));
        verifyNoInteractions(inventoryClient);
    }

    @Test
    @DisplayName("Cancel Order: RefundOutboxService failure propagates and aborts order cancellation")
    void testCancelOrder_Confirmed_RefundOutboxFailure_ThrowsException() {
        Order order = Order.create(
                "ORD-CONFIRMED-FAIL", "k", "fp", 30L, "user30@example.com",
                new BigDecimal("60.00"), "USD", "Addr", "Addr",
                OrderStatus.CONFIRMED, "SYSTEM"
        );
        order.setPaymentId("PAY-FAIL-1");

        when(orderRepository.findByIdWithItems(22L)).thenReturn(Optional.of(order));
        when(refundOutboxService.scheduleRefund(anyString(), anyString(), any(BigDecimal.class), anyString(), anyString()))
                .thenThrow(new RuntimeException("Database error saving refund outbox"));

        assertThatThrownBy(() -> orderService.cancelOrder(22L, 30L, false, "Cancel reason"))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("Database error saving refund outbox");

        verifyNoInteractions(inventoryReleaseOutboxService);
        verify(orderRepository, never()).save(any(Order.class));
        verifyNoInteractions(inventoryClient);
    }

    @Test
    @DisplayName("Cancel Order: Already CANCELLED order is idempotent and does not schedule refund")
    void testCancelOrder_AlreadyCancelled() {
        Order order = Order.create(
                "ORD-ALREADY-CANCEL", "k", "fp", 30L, "user30@example.com",
                new BigDecimal("50.00"), "USD", "Addr", "Addr",
                OrderStatus.CANCELLED, "SYSTEM"
        );
        order.setPaymentId("PAY-ALREADY");

        when(orderRepository.findByIdWithItems(11L)).thenReturn(Optional.of(order));

        OrderResponse response = orderService.cancelOrder(11L, 30L, false, null);

        assertThat(response.status()).isEqualTo(OrderStatus.CANCELLED);
        verifyNoInteractions(refundOutboxService);
        verifyNoInteractions(inventoryReleaseOutboxService);
        verifyNoInteractions(inventoryClient);
        verify(orderRepository, never()).save(any(Order.class));
    }

    @Test
    @DisplayName("Cancel Order: Non-owner non-admin user is rejected with 403 Forbidden and no refund scheduled")
    void testCancelOrder_AccessDenied() {
        Order order = Order.create(
                "ORD-SEC-1", "k", "fp", 30L, "user30@example.com",
                new BigDecimal("50.00"), "USD", "Addr", "Addr",
                OrderStatus.CONFIRMED, "SYSTEM"
        );
        order.setPaymentId("PAY-SEC-1");

        when(orderRepository.findByIdWithItems(13L)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.cancelOrder(13L, 999L, false, "Attacker cancelling"))
                .isInstanceOf(OrderAccessDeniedException.class)
                .hasMessageContaining("You do not have permission");

        verifyNoInteractions(refundOutboxService);
        verifyNoInteractions(inventoryReleaseOutboxService);
        verify(orderRepository, never()).save(any(Order.class));
        verifyNoInteractions(inventoryClient);
    }

    @Test
    @DisplayName("Cancel Order: Admin can cancel any user's CONFIRMED order and schedules refund with admin actor reason")
    void testCancelOrder_AdminCanCancelConfirmedOrder() {
        Order order = Order.create(
                "ORD-ADMIN-CANCEL", "k", "fp", 30L, "user30@example.com",
                new BigDecimal("75.00"), "USD", "Addr", "Addr",
                OrderStatus.CONFIRMED, "SYSTEM"
        );
        order.setPaymentId("PAY-ADMIN-77");
        OrderItem item = OrderItem.create("RES-ADMIN-ITEM", 1L, "Widget", "WIDGET-01",
                new BigDecimal("75.00"), 1, new BigDecimal("75.00"));
        order.addItem(item);

        when(orderRepository.findByIdWithItems(14L)).thenReturn(Optional.of(order));
        when(orderRepository.save(any(Order.class))).thenAnswer(i -> i.getArgument(0));

        // When reason is null/blank, actor is "ADMIN" and cancelReason is "Order cancelled by ADMIN"
        OrderResponse response = orderService.cancelOrder(14L, 999L, true, null);

        assertThat(response.status()).isEqualTo(OrderStatus.CANCELLED);
        verify(refundOutboxService, times(1)).scheduleRefund(
                eq("ORD-ADMIN-CANCEL"),
                eq("PAY-ADMIN-77"),
                eq(new BigDecimal("75.00")),
                eq("USD"),
                eq("Order cancelled by ADMIN")
        );
        verify(inventoryClient, times(1)).release(eq("RES-ADMIN-ITEM"), eq("Order cancelled by ADMIN"));
        verify(orderRepository, times(1)).save(order);
        verify(adminAuditLogService, times(1)).record(
                eq("ORDER_CANCELLED"),
                eq("ORDER"),
                eq("ORDER"),
                eq("ORD-ADMIN-CANCEL"),
                eq("status=CONFIRMED"),
                eq("status=CANCELLED"),
                eq("Order cancelled by ADMIN")
        );
    }

    @Test
    @DisplayName("Cancel Order: Non-cancellable status (DELIVERED) throws InvalidOrderStateException")
    void testCancelOrder_Delivered_ThrowsException() {
        Order order = Order.create(
                "ORD-DELIVERED", "k", "fp", 30L, "user30@example.com",
                new BigDecimal("50.00"), "USD", "Addr", "Addr",
                OrderStatus.DELIVERED, "SYSTEM"
        );

        when(orderRepository.findByIdWithItems(12L)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.cancelOrder(12L, 30L, false, null))
                .isInstanceOf(InvalidOrderStateException.class)
                .hasMessageContaining("cannot be cancelled");

        verifyNoInteractions(refundOutboxService);
        verifyNoInteractions(inventoryClient);
        verify(orderRepository, never()).save(any(Order.class));
    }

    @Test
    @DisplayName("getRecentOrdersForCustomer: returns formatted summaries with item counts and descriptions")
    void testGetRecentOrdersForCustomer_Success() {
        Order o1 = Order.create("ORD-1", "k1", "fp1", 42L, "u42@example.com",
                new BigDecimal("100.00"), "USD", "Addr", "Addr", OrderStatus.CONFIRMED, "SYSTEM");
        OrderItem i1 = OrderItem.create("res1", 101L, "Laptop", "SKU-LAP", new BigDecimal("100.00"), 1, new BigDecimal("100.00"));
        o1.addItem(i1);

        Order o2 = Order.create("ORD-2", "k2", "fp2", 42L, "u42@example.com",
                new BigDecimal("50.00"), "USD", "Addr", "Addr", OrderStatus.DELIVERED, "SYSTEM");
        OrderItem i2a = OrderItem.create("res2a", 102L, "Mouse", "SKU-MOU", new BigDecimal("25.00"), 1, new BigDecimal("25.00"));
        OrderItem i2b = OrderItem.create("res2b", 103L, "Keyboard", "SKU-KEY", new BigDecimal("25.00"), 1, new BigDecimal("25.00"));
        o2.addItem(i2a);
        o2.addItem(i2b);

        org.springframework.data.domain.Page<Order> mockPage = new org.springframework.data.domain.PageImpl<>(
                List.of(o1, o2),
                org.springframework.data.domain.PageRequest.of(0, 5),
                2
        );

        when(orderRepository.findByUserId(eq(42L), any(org.springframework.data.domain.Pageable.class)))
                .thenReturn(mockPage);

        List<com.shopverse.orderservice.dto.InternalOrderSummaryDto> summaries =
                orderService.getRecentOrdersForCustomer(42L, 5);

        assertThat(summaries).hasSize(2);
        assertThat(summaries.get(0).orderNumber()).isEqualTo("ORD-1");
        assertThat(summaries.get(0).status()).isEqualTo("CONFIRMED");
        assertThat(summaries.get(0).totalAmount()).isEqualByComparingTo("100.00");
        assertThat(summaries.get(0).itemCount()).isEqualTo(1);
        assertThat(summaries.get(0).itemSummary()).isEqualTo("Laptop (x1)");

        assertThat(summaries.get(1).orderNumber()).isEqualTo("ORD-2");
        assertThat(summaries.get(1).status()).isEqualTo("DELIVERED");
        assertThat(summaries.get(1).itemCount()).isEqualTo(2);
        assertThat(summaries.get(1).itemSummary()).isEqualTo("Mouse (x1), Keyboard (x1)");
    }

    @Test
    @DisplayName("getRecentOrdersForCustomer: >2 items summarizes with other item count")
    void testGetRecentOrdersForCustomer_MoreThanTwoItems_SummarizesCleanly() {
        Order o = Order.create("ORD-3", "k3", "fp3", 42L, "u42@example.com",
                new BigDecimal("150.00"), "USD", "Addr", "Addr", OrderStatus.PROCESSING, "SYSTEM");
        o.addItem(OrderItem.create("r1", 1L, "Item A", "S1", new BigDecimal("50.00"), 1, new BigDecimal("50.00")));
        o.addItem(OrderItem.create("r2", 2L, "Item B", "S2", new BigDecimal("50.00"), 2, new BigDecimal("50.00")));
        o.addItem(OrderItem.create("r3", 3L, "Item C", "S3", new BigDecimal("50.00"), 1, new BigDecimal("50.00")));

        when(orderRepository.findByUserId(eq(42L), any(org.springframework.data.domain.Pageable.class)))
                .thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(o)));

        List<com.shopverse.orderservice.dto.InternalOrderSummaryDto> summaries =
                orderService.getRecentOrdersForCustomer(42L, 5);

        assertThat(summaries).hasSize(1);
        assertThat(summaries.get(0).itemCount()).isEqualTo(4); // 1 + 2 + 1
        assertThat(summaries.get(0).itemSummary()).isEqualTo("Item A (x1), Item B (x2) and 1 other item(s)");
    }

    @Test
    @DisplayName("getInternalOrderDetails: returns items and shipment details when shipment exists")
    void testGetInternalOrderDetails_WithShipment_ReturnsEnrichedDto() {
        Order o = Order.create("ORD-FULL", "kf", "fpf", 42L, "u42@example.com",
                new BigDecimal("299.99"), "USD", "Addr", "Addr", OrderStatus.SHIPPED, "SYSTEM");
        o.addItem(OrderItem.create("rf", 201L, "Monitor", "SKU-MON", new BigDecimal("299.99"), 1, new BigDecimal("299.99")));

        com.shopverse.orderservice.shipment.entity.Shipment shipment =
                com.shopverse.orderservice.shipment.entity.Shipment.create(
                        "SHP-001", 1L, "ORD-FULL", 42L, "DHL", "TRK-DHL-999", "Alice", "Addr",
                        LocalDateTime.of(2026, 11, 22, 18, 0)
                );

        when(orderRepository.findByOrderNumber("ORD-FULL")).thenReturn(Optional.of(o));
        when(shipmentRepository.findByOrderNumber("ORD-FULL")).thenReturn(Optional.of(shipment));

        com.shopverse.orderservice.dto.InternalOrderDetailsDto details =
                orderService.getInternalOrderDetails("ORD-FULL");

        assertThat(details.orderNumber()).isEqualTo("ORD-FULL");
        assertThat(details.items()).hasSize(1);
        assertThat(details.items().get(0).productName()).isEqualTo("Monitor");
        assertThat(details.items().get(0).sku()).isEqualTo("SKU-MON");
        assertThat(details.carrier()).isEqualTo("DHL");
        assertThat(details.trackingNumber()).isEqualTo("TRK-DHL-999");
    }

    @Test
    @DisplayName("getInternalOrderDetails: returns null shipment fields when no shipment exists")
    void testGetInternalOrderDetails_NoShipment_ReturnsNullShipmentFields() {
        Order o = Order.create("ORD-NO-SHIP", "kns", "fpns", 42L, "u42@example.com",
                new BigDecimal("50.00"), "USD", "Addr", "Addr", OrderStatus.CONFIRMED, "SYSTEM");

        when(orderRepository.findByOrderNumber("ORD-NO-SHIP")).thenReturn(Optional.of(o));
        when(shipmentRepository.findByOrderNumber("ORD-NO-SHIP")).thenReturn(Optional.empty());

        com.shopverse.orderservice.dto.InternalOrderDetailsDto details =
                orderService.getInternalOrderDetails("ORD-NO-SHIP");

        assertThat(details.orderNumber()).isEqualTo("ORD-NO-SHIP");
        assertThat(details.carrier()).isNull();
        assertThat(details.trackingNumber()).isNull();
        assertThat(details.shipmentStatus()).isNull();
        assertThat(details.estimatedDeliveryAt()).isNull();
    }
}
