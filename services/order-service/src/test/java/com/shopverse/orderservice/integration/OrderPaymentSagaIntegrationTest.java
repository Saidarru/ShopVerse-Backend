package com.shopverse.orderservice.integration;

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
import com.shopverse.orderservice.entity.OrderSaga;
import com.shopverse.orderservice.entity.OrderStatus;
import com.shopverse.orderservice.entity.SagaState;
import com.shopverse.orderservice.exception.PaymentDeclinedException;
import com.shopverse.orderservice.exception.PaymentNetworkException;
import com.shopverse.orderservice.repository.OrderRepository;
import com.shopverse.orderservice.repository.OrderSagaRepository;
import com.shopverse.orderservice.service.OrderPersistenceService;
import com.shopverse.orderservice.service.OrderService;
import com.shopverse.orderservice.service.SagaRecoveryWorker;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest(properties = "app.saga.recovery.enabled=true")
@ActiveProfiles("test")
class OrderPaymentSagaIntegrationTest {

    @Autowired
    private OrderService orderService;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private OrderSagaRepository sagaRepository;

    @Autowired
    private SagaRecoveryWorker sagaRecoveryWorker;

    @Autowired
    private OrderPersistenceService persistenceService;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private ProductInventoryClient inventoryClient;

    @MockitoBean
    private PaymentServiceClient paymentClient;

    private CreateOrderRequest createSampleOrderRequest() {
        return new CreateOrderRequest(
                List.of(
                        new OrderItemRequest(101L, 2),
                        new OrderItemRequest(102L, 1)
                ),
                "123 Market St, Suite 400",
                "123 Market St, Suite 400",
                new BigDecimal("1050.00"), "USD",
                List.of(
                        new ExpectedOrderItemRequest(101L, 2, new BigDecimal("500.00")),
                        new ExpectedOrderItemRequest(102L, 1, new BigDecimal("50.00"))
                )
        );
    }

    private void mockSuccessfulReservations() {
        ReservationResponse res1 = new ReservationResponse(
                "RES-101", "ORD-TEST", 101L, "Laptop", "SKU-LAPTOP",
                new BigDecimal("500.00"), 2, "RESERVED",
                LocalDateTime.now().plusMinutes(15), null, null, null
        );
        ReservationResponse res2 = new ReservationResponse(
                "RES-102", "ORD-TEST", 102L, "Mouse", "SKU-MOUSE",
                new BigDecimal("50.00"), 1, "RESERVED",
                LocalDateTime.now().plusMinutes(15), null, null, null
        );

        when(inventoryClient.reserve(any(ReservationRequest.class)))
                .thenReturn(res1)
                .thenReturn(res2);
        when(inventoryClient.confirm(anyString())).thenReturn(res1);
    }

    @Test
    @DisplayName("1. Successful payment completes the Saga, confirms Order, and confirms reservations")
    void testSuccessfulPayment_CompletesSagaAndConfirmsOrder() {
        Long userId = 1001L;
        String email = "buyer1001@shopverse.com";
        String idempotencyKey = "saga-idem-1001";
        CreateOrderRequest request = createSampleOrderRequest();
        mockSuccessfulReservations();

        when(paymentClient.processPayment(anyString(), any(PaymentRequestDto.class), any()))
                .thenReturn(new PaymentResponseDto("PAY-1001", "ORD-1001", userId, new BigDecimal("1050.00"), "USD", "SUCCESS", "MOCK_CARD", "TXN-1001", null));

        OrderResponse response = orderService.createOrder(userId, email, idempotencyKey, request);

        assertThat(response).isNotNull();
        assertThat(response.status()).isEqualTo(OrderStatus.CONFIRMED);
        assertThat(response.totalAmount()).isEqualByComparingTo(new BigDecimal("1050.00"));

        Order order = orderRepository.findByOrderNumber(response.orderNumber()).orElseThrow();
        assertThat(order.getStatus()).isEqualTo(OrderStatus.CONFIRMED);

        OrderSaga saga = sagaRepository.findByUserIdAndIdempotencyKey(userId, idempotencyKey).orElseThrow();
        assertThat(saga.getState()).isEqualTo(SagaState.COMPLETED);

        // Product Service confirm should have been called for both reservations
        verify(inventoryClient, times(2)).confirm(anyString());
        // Verify payment idempotency key follows orderNumber + "-PAY"
        verify(paymentClient, times(1)).processPayment(eq(response.orderNumber() + "-PAY"), any(), any());
    }

    @Test
    @DisplayName("2. Definitive DECLINED payment cancels Order, fails Saga, and compensates inventory exactly once")
    void testDeclinedPayment_CancelsOrderAndCompensatesReservations() {
        Long userId = 1002L;
        String email = "buyer1002@shopverse.com";
        String idempotencyKey = "saga-idem-1002";
        CreateOrderRequest request = createSampleOrderRequest();
        mockSuccessfulReservations();

        when(paymentClient.processPayment(anyString(), any(PaymentRequestDto.class), any()))
                .thenReturn(new PaymentResponseDto("PAY-1002", "ORD-1002", userId, new BigDecimal("1050.00"), "USD", "DECLINED", "MOCK_CARD", null, "Insufficient funds on card"));

        assertThatThrownBy(() -> orderService.createOrder(userId, email, idempotencyKey, request))
                .isInstanceOfSatisfying(PaymentDeclinedException.class, ex -> {
                    assertThat(ex.getMessage()).contains("Payment was declined for order");
                    assertThat(ex.getReason()).isEqualTo("Insufficient funds on card");
                });

        OrderSaga saga = sagaRepository.findByUserIdAndIdempotencyKey(userId, idempotencyKey).orElseThrow();
        assertThat(saga.getState()).isEqualTo(SagaState.FAILED);

        Order order = orderRepository.findByOrderNumber(saga.getOrderNumber()).orElseThrow();
        assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);

        // Reservations must be released (compensated)
        verify(inventoryClient, times(2)).release(anyString(), argThat(reason -> reason.contains("Payment declined")));
        // Confirm must NOT have been called
        verify(inventoryClient, never()).confirm(anyString());
    }

    @Test
    @DisplayName("3. Payment timeout/network failure keeps Order and Saga pending without releasing inventory")
    void testPaymentTimeout_KeepsOrderAndSagaPendingWithoutReleasingInventory() {
        Long userId = 1003L;
        String email = "buyer1003@shopverse.com";
        String idempotencyKey = "saga-idem-1003";
        CreateOrderRequest request = createSampleOrderRequest();
        mockSuccessfulReservations();

        // Payment client returns UNKNOWN (due to timeout / network exception caught in client)
        when(paymentClient.processPayment(anyString(), any(PaymentRequestDto.class), any()))
                .thenReturn(new PaymentResponseDto(null, "ORD-1003", userId, new BigDecimal("1050.00"), "USD", "UNKNOWN", "MOCK_CARD", null, "SocketTimeoutException"));

        OrderResponse response = orderService.createOrder(userId, email, idempotencyKey, request);

        assertThat(response).isNotNull();
        // Crucial safety check: Order remains PENDING_PAYMENT
        assertThat(response.status()).isEqualTo(OrderStatus.PENDING_PAYMENT);

        Order order = orderRepository.findByOrderNumber(response.orderNumber()).orElseThrow();
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);

        OrderSaga saga = sagaRepository.findByUserIdAndIdempotencyKey(userId, idempotencyKey).orElseThrow();
        assertThat(saga.getState()).isEqualTo(SagaState.PAYMENT_PENDING);

        // Crucial safety check: Inventory must NOT be released on timeout
        verify(inventoryClient, never()).release(anyString(), anyString());
    }

    private Order createOrderEntity(String orderNumber, String idempotencyKey, Long userId, OrderStatus status) {
        return Order.create(
                orderNumber,
                idempotencyKey,
                "fp-" + orderNumber,
                userId,
                "user" + userId + "@shopverse.com",
                new BigDecimal("100.00"),
                "USD",
                "123 St",
                "123 St",
                status,
                "SYSTEM"
        );
    }

    private OrderSaga createSagaEntity(String sagaId, String orderNumber, Long userId, String idempotencyKey, SagaState state) {
        OrderSaga saga = OrderSaga.create(
                sagaId,
                orderNumber,
                userId,
                idempotencyKey,
                "fp-" + orderNumber,
                "{\"items\":[{\"productId\":101,\"quantity\":1}]}"
        );
        saga.transition(state, "Initial test setup");
        return saga;
    }

    @Test
    @DisplayName("4. Recovery Worker: When payment is NOT FOUND, retries with original key orderNumber + '-PAY'")
    void testRecoveryWorker_PaymentNotFound_RetriesWithOriginalKey() {
        String orderNumber = "ORD-REC-401";
        String sagaId = UUID.randomUUID().toString();
        Long userId = 1004L;

        // Persist an order and stuck saga in PAYMENT_PENDING
        Order order = createOrderEntity(orderNumber, "idem-401", userId, OrderStatus.PENDING_PAYMENT);
        orderRepository.save(order);

        OrderSaga saga = createSagaEntity(sagaId, orderNumber, userId, "idem-401", SagaState.PAYMENT_PENDING);
        saga = sagaRepository.save(saga);

        // Status check returns empty (NOT FOUND)
        when(paymentClient.getPaymentByOrderNumber(eq(orderNumber), any())).thenReturn(Optional.empty());
        // Safe retry succeeds
        when(paymentClient.processPayment(eq(orderNumber + "-PAY"), any(PaymentRequestDto.class), any()))
                .thenReturn(new PaymentResponseDto("PAY-REC-401", orderNumber, userId, new BigDecimal("100.00"), "USD", "SUCCESS", "MOCK_CARD", "TXN-401", null));

        // Act: Run recovery
        sagaRecoveryWorker.recoverSaga(saga);

        // Assert: Saga transitions to COMPLETED, Order CONFIRMED
        Order updatedOrder = orderRepository.findByOrderNumber(orderNumber).orElseThrow();
        assertThat(updatedOrder.getStatus()).isEqualTo(OrderStatus.CONFIRMED);

        OrderSaga updatedSaga = sagaRepository.findBySagaId(sagaId).orElseThrow();
        assertThat(updatedSaga.getState()).isEqualTo(SagaState.COMPLETED);

        // Verify the original key was reused
        verify(paymentClient, times(1)).processPayment(eq(orderNumber + "-PAY"), any(), any());
    }

    @Test
    @DisplayName("5. Recovery Worker: When Payment Service is unavailable (503/timeout), keeps Saga pending")
    void testRecoveryWorker_PaymentServiceUnavailable_KeepsSagaPending() {
        String orderNumber = "ORD-REC-501";
        String sagaId = UUID.randomUUID().toString();
        Long userId = 1005L;

        Order order = createOrderEntity(orderNumber, "idem-501", userId, OrderStatus.PENDING_PAYMENT);
        orderRepository.save(order);

        OrderSaga saga = createSagaEntity(sagaId, orderNumber, userId, "idem-501", SagaState.PAYMENT_PENDING);
        saga = sagaRepository.save(saga);

        // Payment status throws network exception
        when(paymentClient.getPaymentByOrderNumber(eq(orderNumber), any()))
                .thenThrow(new PaymentNetworkException("Payment Service 503 Service Unavailable"));

        // Act: Run recovery
        sagaRecoveryWorker.recoverSaga(saga);

        // Assert: Saga remains PAYMENT_PENDING with incremented retry
        OrderSaga updatedSaga = sagaRepository.findBySagaId(sagaId).orElseThrow();
        assertThat(updatedSaga.getState()).isEqualTo(SagaState.PAYMENT_PENDING);
        assertThat(updatedSaga.getRetryCount()).isEqualTo(1);

        // Order remains PENDING_PAYMENT (NEVER cancelled on network failure)
        Order updatedOrder = orderRepository.findByOrderNumber(orderNumber).orElseThrow();
        assertThat(updatedOrder.getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);

        // Never release inventory
        verify(inventoryClient, never()).release(anyString(), anyString());
    }

    @Test
    @DisplayName("6. Recovery Worker: When Payment status is DECLINED, cancels Order and releases reservations")
    void testRecoveryWorker_PaymentDeclined_CancelsOrderAndReleasesReservations() {
        String orderNumber = "ORD-REC-601";
        String sagaId = UUID.randomUUID().toString();
        Long userId = 1006L;

        Order order = createOrderEntity(orderNumber, "idem-601", userId, OrderStatus.PENDING_PAYMENT);
        orderRepository.save(order);

        OrderSaga saga = createSagaEntity(sagaId, orderNumber, userId, "idem-601", SagaState.PAYMENT_PENDING);
        saga = sagaRepository.save(saga);

        when(paymentClient.getPaymentByOrderNumber(eq(orderNumber), any()))
                .thenReturn(Optional.of(new PaymentResponseDto("PAY-601", orderNumber, userId, new BigDecimal("100.00"), "USD", "DECLINED", "MOCK_CARD", null, "Card expired")));

        // Act: Run recovery
        sagaRecoveryWorker.recoverSaga(saga);

        // Assert: Order CANCELLED, Saga FAILED
        Order updatedOrder = orderRepository.findByOrderNumber(orderNumber).orElseThrow();
        assertThat(updatedOrder.getStatus()).isEqualTo(OrderStatus.CANCELLED);

        OrderSaga updatedSaga = sagaRepository.findBySagaId(sagaId).orElseThrow();
        assertThat(updatedSaga.getState()).isEqualTo(SagaState.FAILED);

        // Inventory release was triggered
        verify(inventoryClient, times(1)).release(eq(orderNumber + "-P101"), argThat(r -> r.contains("Card expired")));
    }

    @Test
    @DisplayName("7. Recovery Worker: When in CONFIRMING state, retries reservation confirmation until COMPLETED")
    void testRecoveryWorker_ConfirmingState_RetriesReservationConfirm() {
        String orderNumber = "ORD-REC-701";
        String sagaId = UUID.randomUUID().toString();
        Long userId = 1007L;

        Order order = createOrderEntity(orderNumber, "idem-701", userId, OrderStatus.CONFIRMED);
        orderRepository.save(order);

        OrderSaga saga = createSagaEntity(sagaId, orderNumber, userId, "idem-701", SagaState.CONFIRMING);
        saga = sagaRepository.save(saga);

        // Act: Run recovery
        sagaRecoveryWorker.recoverSaga(saga);

        // Assert: Saga transitions to COMPLETED
        OrderSaga updatedSaga = sagaRepository.findBySagaId(sagaId).orElseThrow();
        assertThat(updatedSaga.getState()).isEqualTo(SagaState.COMPLETED);

        // Inventory confirm was retried
        verify(inventoryClient, times(1)).confirm(eq(orderNumber + "-P101"));
    }

    @Test
    @DisplayName("8. Recovery Worker: When in COMPENSATING state, retries reservation release until FAILED")
    void testRecoveryWorker_CompensatingState_RetriesReservationRelease() {
        String orderNumber = "ORD-REC-801";
        String sagaId = UUID.randomUUID().toString();
        Long userId = 1008L;

        Order order = createOrderEntity(orderNumber, "idem-801", userId, OrderStatus.CANCELLED);
        orderRepository.save(order);

        OrderSaga saga = createSagaEntity(sagaId, orderNumber, userId, "idem-801", SagaState.COMPENSATING);
        saga = sagaRepository.save(saga);

        // Act: Run recovery
        sagaRecoveryWorker.recoverSaga(saga);

        // Assert: Saga transitions to FAILED
        OrderSaga updatedSaga = sagaRepository.findBySagaId(sagaId).orElseThrow();
        assertThat(updatedSaga.getState()).isEqualTo(SagaState.FAILED);

        // Inventory release was retried
        verify(inventoryClient, times(1)).release(eq(orderNumber + "-P101"), anyString());
    }

    @Test
    @DisplayName("9. Recovery Worker: When Payment status is PENDING, keeps Saga in PAYMENT_PENDING for future reconciliation")
    void testRecoveryWorker_PaymentPending_KeepsSagaPending() {
        String orderNumber = "ORD-REC-901";
        String sagaId = UUID.randomUUID().toString();
        Long userId = 1009L;

        Order order = createOrderEntity(orderNumber, "idem-901", userId, OrderStatus.PENDING_PAYMENT);
        orderRepository.save(order);

        OrderSaga saga = createSagaEntity(sagaId, orderNumber, userId, "idem-901", SagaState.PAYMENT_PENDING);
        saga = sagaRepository.save(saga);

        when(paymentClient.getPaymentByOrderNumber(eq(orderNumber), any()))
                .thenReturn(Optional.of(new PaymentResponseDto("PAY-901", orderNumber, userId, new BigDecimal("100.00"), "USD", "PENDING", "MOCK_CARD", null, null)));

        // Act: Run recovery
        sagaRecoveryWorker.recoverSaga(saga);

        // Assert: Saga remains PAYMENT_PENDING with retry count incremented
        OrderSaga updatedSaga = sagaRepository.findBySagaId(sagaId).orElseThrow();
        assertThat(updatedSaga.getState()).isEqualTo(SagaState.PAYMENT_PENDING);
        assertThat(updatedSaga.getRetryCount()).isEqualTo(1);

        // Order remains PENDING_PAYMENT
        Order updatedOrder = orderRepository.findByOrderNumber(orderNumber).orElseThrow();
        assertThat(updatedOrder.getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);

        // Neither confirm nor release called
        verify(inventoryClient, never()).confirm(anyString());
        verify(inventoryClient, never()).release(anyString(), anyString());
    }

    @Test
    @DisplayName("10. Recovery Worker: When in COMPENSATION_FAILED state, retries reservation release until FAILED")
    void testRecoveryWorker_CompensationFailedState_RetriesReservationRelease() {
        String orderNumber = "ORD-REC-802";
        String sagaId = UUID.randomUUID().toString();
        Long userId = 1010L;

        Order order = createOrderEntity(orderNumber, "idem-802", userId, OrderStatus.CANCELLED);
        orderRepository.save(order);

        OrderSaga saga = createSagaEntity(sagaId, orderNumber, userId, "idem-802", SagaState.COMPENSATION_FAILED);
        saga = sagaRepository.save(saga);

        // Act: Run recovery
        sagaRecoveryWorker.recoverSaga(saga);

        // Assert: Saga transitions to FAILED
        OrderSaga updatedSaga = sagaRepository.findBySagaId(sagaId).orElseThrow();
        assertThat(updatedSaga.getState()).isEqualTo(SagaState.FAILED);

        // Inventory release was retried
        verify(inventoryClient, times(1)).release(eq(orderNumber + "-P101"), anyString());
    }
}

