package com.shopverse.orderservice.repository;

import com.shopverse.orderservice.entity.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class OrderRepositoryTest {

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private OrderSagaRepository sagaRepository;

    @Autowired
    private OrderOutboxRepository outboxRepository;

    @org.junit.jupiter.api.BeforeEach
    void cleanUp() {
        outboxRepository.deleteAll();
        sagaRepository.deleteAll();
        orderRepository.deleteAll();
    }

    @Test
    @DisplayName("Persist order with order items and retrieve by order number")
    void testSaveAndFindByOrderNumber() {
        Order order = Order.create(
                "ORD-TEST-001",
                "idem-001",
                "fingerprint-001",
                101L,
                "customer@example.com",
                new BigDecimal("199.98"),
                "USD",
                "123 Test Street, New York, NY 10001",
                "123 Test Street, New York, NY 10001",
                OrderStatus.PENDING_PAYMENT,
                "SYSTEM"
        );

        OrderItem item1 = OrderItem.create(
                "res-item-1",
                1L,
                "Mechanical Keyboard",
                "TECH-KEY-001",
                new BigDecimal("99.99"),
                2,
                new BigDecimal("199.98")
        );

        order.addItem(item1);

        Order saved = orderRepository.saveAndFlush(order);
        assertThat(saved.getId()).isNotNull();

        Optional<Order> fetched = orderRepository.findByOrderNumber("ORD-TEST-001");
        assertThat(fetched).isPresent();
        assertThat(fetched.get().getItems()).hasSize(1);
        assertThat(fetched.get().getItems().get(0).getProductName()).isEqualTo("Mechanical Keyboard");
        assertThat(fetched.get().getTotalAmount()).isEqualByComparingTo(new BigDecimal("199.98"));
    }

    @Test
    @DisplayName("Check order existence by user ID and idempotency key")
    void testExistsByUserIdAndIdempotencyKey() {
        Order order = Order.create(
                "ORD-TEST-002",
                "idem-unique-key",
                "fingerprint-002",
                202L,
                "buyer@example.com",
                new BigDecimal("50.00"),
                "USD",
                "456 Elm St",
                "456 Elm St",
                OrderStatus.PENDING_PAYMENT,
                "SYSTEM"
        );

        orderRepository.saveAndFlush(order);

        boolean exists = orderRepository.existsByUserIdAndIdempotencyKey(202L, "idem-unique-key");
        assertThat(exists).isTrue();

        boolean notExists = orderRepository.existsByUserIdAndIdempotencyKey(202L, "non-existent-key");
        assertThat(notExists).isFalse();
    }

    @Test
    @DisplayName("Find orders by user ID with pagination")
    void testFindByUserIdPagination() {
        for (int i = 1; i <= 3; i++) {
            Order order = Order.create(
                    "ORD-PAGE-" + i,
                    "idem-page-" + i,
                    "fp-" + i,
                    303L,
                    "page@example.com",
                    BigDecimal.valueOf(10 * i),
                    "USD",
                    "789 Oak Ave",
                    "789 Oak Ave",
                    OrderStatus.PENDING_PAYMENT,
                    "SYSTEM"
            );
            orderRepository.save(order);
        }
        orderRepository.flush();

        Page<Order> userOrders = orderRepository.findByUserId(303L, PageRequest.of(0, 2));
        assertThat(userOrders.getTotalElements()).isEqualTo(3);
        assertThat(userOrders.getContent()).hasSize(2);
    }

    @Test
    @DisplayName("OrderSaga: Persist and find by saga ID and idempotency")
    void testOrderSagaOperations() {
        OrderSaga saga = OrderSaga.create(
                "saga-uuid-123",
                "ORD-SAGA-001",
                404L,
                "idem-saga-1",
                "fp-saga-1",
                "{\"items\":[]}"
        );

        sagaRepository.saveAndFlush(saga);

        Optional<OrderSaga> bySagaId = sagaRepository.findBySagaId("saga-uuid-123");
        assertThat(bySagaId).isPresent();
        assertThat(bySagaId.get().getState()).isEqualTo(SagaState.STARTED);

        Optional<OrderSaga> byIdem = sagaRepository.findByUserIdAndIdempotencyKey(404L, "idem-saga-1");
        assertThat(byIdem).isPresent();
        assertThat(byIdem.get().getOrderNumber()).isEqualTo("ORD-SAGA-001");
    }

    @Test
    @DisplayName("OrderOutbox: Persist and find pending events")
    void testOrderOutboxOperations() {
        OrderOutbox outbox = OrderOutbox.create(
                "event-uuid-456",
                "ORDER_CREATED",
                "ORD-OUT-001",
                "{\"orderNumber\":\"ORD-OUT-001\"}"
        );

        outboxRepository.saveAndFlush(outbox);

        List<OrderOutbox> pending = outboxRepository.findPendingEvents(
                OutboxStatus.PENDING,
                LocalDateTime.now().plusSeconds(5),
                PageRequest.of(0, 10)
        );

        assertThat(pending).isNotEmpty();
        assertThat(pending).anyMatch(e -> e.getEventId().equals("event-uuid-456") && e.getStatus() == OutboxStatus.PENDING);
    }

    @Test
    @DisplayName("findByUserIdAndIdempotencyKey eagerly loads order items via EntityGraph")
    void testFindByUserIdAndIdempotencyKey_LoadsItems() {
        Order order = Order.create(
                "ORD-TEST-IDEM",
                "idem-key-test",
                "fingerprint-test",
                555L,
                "buyer555@example.com",
                new BigDecimal("80.00"),
                "USD",
                "123 Pine St",
                "123 Pine St",
                OrderStatus.PENDING_PAYMENT,
                "SYSTEM"
        );

        OrderItem item = OrderItem.create(
                "res-item-idem",
                50L,
                "USB-C Hub",
                "TECH-HUB-01",
                new BigDecimal("80.00"),
                1,
                new BigDecimal("80.00")
        );
        order.addItem(item);

        orderRepository.saveAndFlush(order);

        Optional<Order> fetched = orderRepository.findByUserIdAndIdempotencyKey(555L, "idem-key-test");
        assertThat(fetched).isPresent();
        assertThat(fetched.get().getItems()).hasSize(1);
        assertThat(fetched.get().getItems().get(0).getProductName()).isEqualTo("USB-C Hub");
    }
}
