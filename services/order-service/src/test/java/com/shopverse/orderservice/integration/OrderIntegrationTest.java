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
import com.shopverse.orderservice.entity.Order;
import com.shopverse.orderservice.entity.OrderOutbox;
import com.shopverse.orderservice.entity.OrderSaga;
import com.shopverse.orderservice.entity.OrderStatus;
import com.shopverse.orderservice.entity.OutboxStatus;
import com.shopverse.orderservice.entity.SagaState;
import com.shopverse.orderservice.repository.OrderOutboxRepository;
import com.shopverse.orderservice.repository.OrderRepository;
import com.shopverse.orderservice.repository.OrderSagaRepository;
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
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
class OrderIntegrationTest {

    @Autowired
    private OrderService orderService;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private OrderSagaRepository sagaRepository;

    @Autowired
    private OrderOutboxRepository outboxRepository;

    @MockitoBean
    private ProductInventoryClient inventoryClient;

    @MockitoBean
    private PaymentServiceClient paymentClient;

    @Test
    @DisplayName("End-to-End: Full order placement flow persists Order, Items, Outbox, and marks Saga COMPLETED")
    void testEndToEndOrderPlacementAndCancellation() {
        // Arrange
        Long userId = 777L;
        String email = "vip@shopverse.com";
        String idempotencyKey = "e2e-idem-key-777";

        CreateOrderRequest request = new CreateOrderRequest(
                List.of(
                        new OrderItemRequest(101L, 2),
                        new OrderItemRequest(102L, 1)
                ),
                "777 Silicon Way, San Jose, CA",
                "777 Silicon Way, San Jose, CA",
                new BigDecimal("625.00"), "USD",
                List.of(
                        new ExpectedOrderItemRequest(101L, 2, new BigDecimal("300.00")),
                        new ExpectedOrderItemRequest(102L, 1, new BigDecimal("25.00"))
                )
        );

        ReservationResponse res1 = new ReservationResponse(
                "RES-E2E-1", "ORD-E2E", 101L, "4K Monitor", "TECH-MON-4K",
                new BigDecimal("300.00"), 2, "RESERVED",
                LocalDateTime.now().plusMinutes(15), null, null, null
        );
        ReservationResponse res2 = new ReservationResponse(
                "RES-E2E-2", "ORD-E2E", 102L, "HDMI 2.1 Cable", "TECH-HDMI-21",
                new BigDecimal("25.00"), 1, "RESERVED",
                LocalDateTime.now().plusMinutes(15), null, null, null
        );

        when(inventoryClient.reserve(any(ReservationRequest.class)))
                .thenReturn(res1)
                .thenReturn(res2);

        when(inventoryClient.confirm(anyString()))
                .thenReturn(res1);

        when(paymentClient.processPayment(anyString(), any(PaymentRequestDto.class), any()))
                .thenReturn(new PaymentResponseDto("PAY-E2E", "ORD-E2E", userId, new BigDecimal("625.00"), "USD", "SUCCESS", "MOCK_CARD", "TXN-E2E", null));

        // Act: 1. Create Order
        OrderResponse createdOrder = orderService.createOrder(userId, email, idempotencyKey, request);

        // Assert 1: OrderResponse
        assertThat(createdOrder).isNotNull();
        assertThat(createdOrder.orderNumber()).isNotNull();
        // (300.00 * 2) + (25.00 * 1) = 600.00 + 25.00 = 625.00
        assertThat(createdOrder.totalAmount()).isEqualByComparingTo(new BigDecimal("625.00"));
        assertThat(createdOrder.status()).isEqualTo(OrderStatus.CONFIRMED);
        assertThat(createdOrder.items()).hasSize(2);

        // Assert 2: Database Order persistence
        Optional<Order> orderOpt = orderRepository.findByOrderNumberWithItems(createdOrder.orderNumber());
        assertThat(orderOpt).isPresent();
        Order order = orderOpt.get();
        assertThat(order.getUserId()).isEqualTo(userId);
        assertThat(order.getCustomerEmail()).isEqualTo(email);
        assertThat(order.getItems()).hasSize(2);

        // Assert 3: Database Saga record
        Optional<OrderSaga> sagaOpt = sagaRepository.findByUserIdAndIdempotencyKey(userId, idempotencyKey);
        assertThat(sagaOpt).isPresent();
        assertThat(sagaOpt.get().getState()).isEqualTo(SagaState.COMPLETED);

        // Assert 4: Database Outbox record
        Optional<OrderOutbox> outboxOpt = outboxRepository.findAll().stream()
                .filter(o -> o.getAggregateId().equals(createdOrder.orderNumber()))
                .findFirst();
        assertThat(outboxOpt).isPresent();
        assertThat(outboxOpt.get().getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(outboxOpt.get().getEventType()).isEqualTo("ORDER_CREATED");

        // Verify Product Service interactions
        verify(inventoryClient, times(2)).reserve(any(ReservationRequest.class));
        verify(inventoryClient, times(1)).confirm(res1.reservationId());
        verify(inventoryClient, times(1)).confirm(res2.reservationId());

        // Act: 2. Cancel Order
        OrderResponse cancelledOrder = orderService.cancelOrder(order.getId(), userId, false, "Customer changed mind");

        // Assert 5: Cancellation status
        assertThat(cancelledOrder.status()).isEqualTo(OrderStatus.CANCELLED);

        // Verify reservations released
        verify(inventoryClient, times(1)).release(eq(res1.reservationId()), eq("Customer changed mind"));
        verify(inventoryClient, times(1)).release(eq(res2.reservationId()), eq("Customer changed mind"));
    }

    @Test
    @DisplayName("Idempotent Replay: Repeated request with same user and key returns original order with items, without duplicating reservations or orders, while isolating different users")
    void testIdempotentReplayReturnsOriginalOrderWithItemsAndIsolatesUsers() {
        Long userA = 888L;
        String emailA = "userA@shopverse.com";
        String sharedKey = "shared-idem-key-888";

        CreateOrderRequest requestA = new CreateOrderRequest(
                List.of(
                        new OrderItemRequest(201L, 3),
                        new OrderItemRequest(202L, 1)
                ),
                "888 Alpha Way, Seattle, WA",
                "888 Alpha Way, Seattle, WA",
                new BigDecimal("140.00"), "USD",
                List.of(
                        new ExpectedOrderItemRequest(201L, 3, new BigDecimal("40.00")),
                        new ExpectedOrderItemRequest(202L, 1, new BigDecimal("20.00"))
                )
        );

        ReservationResponse resA1 = new ReservationResponse(
                "RES-A-1", "ORD-A", 201L, "Wireless Mouse", "TECH-MOUSE-01",
                new BigDecimal("40.00"), 3, "RESERVED",
                LocalDateTime.now().plusMinutes(15), null, null, null
        );
        ReservationResponse resA2 = new ReservationResponse(
                "RES-A-2", "ORD-A", 202L, "Desk Mat", "TECH-MAT-01",
                new BigDecimal("20.00"), 1, "RESERVED",
                LocalDateTime.now().plusMinutes(15), null, null, null
        );

        when(inventoryClient.reserve(any(ReservationRequest.class)))
                .thenReturn(resA1)
                .thenReturn(resA2);
        when(inventoryClient.confirm(anyString()))
                .thenReturn(resA1);
        when(paymentClient.processPayment(anyString(), any(PaymentRequestDto.class), any()))
                .thenReturn(new PaymentResponseDto("PAY-A", "ORD-A", userA, new BigDecimal("140.00"), "USD", "SUCCESS", "MOCK_CARD", "TXN-A", null));

        // 1. First request by User A creates order
        OrderResponse firstResponse = orderService.createOrder(userA, emailA, sharedKey, requestA);

        assertThat(firstResponse).isNotNull();
        assertThat(firstResponse.items()).hasSize(2);
        assertThat(firstResponse.orderNumber()).isNotNull();
        String originalOrderNumber = firstResponse.orderNumber();

        // Verify reservations called for first request (2 items reserved, 2 items confirmed)
        verify(inventoryClient, times(2)).reserve(any(ReservationRequest.class));
        verify(inventoryClient, times(2)).confirm(anyString());

        // 2. Second request by SAME User A with SAME idempotency key (Idempotent replay)
        // Must succeed without LazyInitializationException and contain all original order items!
        OrderResponse replayResponse = orderService.createOrder(userA, emailA, sharedKey, requestA);

        assertThat(replayResponse).isNotNull();
        assertThat(replayResponse.orderNumber()).isEqualTo(originalOrderNumber);
        assertThat(replayResponse.userId()).isEqualTo(userA);
        assertThat(replayResponse.totalAmount()).isEqualByComparingTo(firstResponse.totalAmount());
        assertThat(replayResponse.items()).hasSize(2);
        assertThat(replayResponse.items().get(0).productName()).isEqualTo("Wireless Mouse");
        assertThat(replayResponse.items().get(0).quantity()).isEqualTo(3);
        assertThat(replayResponse.items().get(1).productName()).isEqualTo("Desk Mat");
        assertThat(replayResponse.items().get(1).quantity()).isEqualTo(1);

        // Verify NO duplicate inventory reservations or confirmations occurred (counts remain 2 and 2)
        verify(inventoryClient, times(2)).reserve(any(ReservationRequest.class));
        verify(inventoryClient, times(2)).confirm(anyString());

        // 3. User Isolation Check: User B submits with the SAME idempotency key
        Long userB = 999L;
        String emailB = "userB@shopverse.com";
        CreateOrderRequest requestB = new CreateOrderRequest(
                List.of(new OrderItemRequest(201L, 1)),
                "999 Beta Ave, Portland, OR",
                "999 Beta Ave, Portland, OR",
                new BigDecimal("40.00"), "USD",
                List.of(
                        new ExpectedOrderItemRequest(201L, 1, new BigDecimal("40.00"))
                )
        );

        ReservationResponse resB = new ReservationResponse(
                "RES-B-1", "ORD-B", 201L, "Wireless Mouse", "TECH-MOUSE-01",
                new BigDecimal("40.00"), 1, "RESERVED",
                LocalDateTime.now().plusMinutes(15), null, null, null
        );
        when(inventoryClient.reserve(any(ReservationRequest.class))).thenReturn(resB);
        when(paymentClient.processPayment(anyString(), any(PaymentRequestDto.class), any()))
                .thenReturn(new PaymentResponseDto("PAY-B", "ORD-B", userB, new BigDecimal("40.00"), "USD", "SUCCESS", "MOCK_CARD", "TXN-B", null));

        OrderResponse userBResponse = orderService.createOrder(userB, emailB, sharedKey, requestB);

        assertThat(userBResponse).isNotNull();
        assertThat(userBResponse.orderNumber()).isNotEqualTo(originalOrderNumber);
        assertThat(userBResponse.userId()).isEqualTo(userB);
        assertThat(userBResponse.items()).hasSize(1);
    }
}
