package com.shopverse.orderservice.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.orderservice.client.dto.ReservationResponse;
import com.shopverse.orderservice.dto.CreateOrderRequest;
import com.shopverse.orderservice.dto.OrderItemRequest;
import com.shopverse.orderservice.entity.Order;
import com.shopverse.orderservice.entity.OrderItem;
import com.shopverse.orderservice.entity.OrderOutbox;
import com.shopverse.orderservice.entity.OrderSaga;
import com.shopverse.orderservice.entity.OrderStatus;
import com.shopverse.orderservice.entity.SagaState;
import com.shopverse.orderservice.event.OrderCancelledEvent;
import com.shopverse.orderservice.event.OrderCreatedEvent;
import com.shopverse.orderservice.event.OrderCreatedItem;
import com.shopverse.orderservice.repository.OrderOutboxRepository;
import com.shopverse.orderservice.repository.OrderRepository;
import com.shopverse.orderservice.repository.OrderSagaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class OrderPersistenceService {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(OrderPersistenceService.class);

    private final OrderRepository orderRepository;
    private final OrderOutboxRepository outboxRepository;
    private final OrderSagaRepository sagaRepository;
    private final ObjectMapper objectMapper;
    private final com.shopverse.orderservice.shipment.service.ShipmentService shipmentService;

    public OrderPersistenceService(
            OrderRepository orderRepository,
            OrderOutboxRepository outboxRepository,
            OrderSagaRepository sagaRepository,
            ObjectMapper objectMapper) {
        this(orderRepository, outboxRepository, sagaRepository, objectMapper, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public OrderPersistenceService(
            OrderRepository orderRepository,
            OrderOutboxRepository outboxRepository,
            OrderSagaRepository sagaRepository,
            ObjectMapper objectMapper,
            @org.springframework.context.annotation.Lazy com.shopverse.orderservice.shipment.service.ShipmentService shipmentService) {
        this.orderRepository = orderRepository;
        this.outboxRepository = outboxRepository;
        this.sagaRepository = sagaRepository;
        this.objectMapper = objectMapper;
        this.shipmentService = shipmentService;
    }

    @Transactional
    public Order persistOrderAndOutbox(
            String orderNumber,
            String idempotencyKey,
            String requestFingerprint,
            Long userId,
            String customerEmail,
            CreateOrderRequest request,
            List<ReservationResponse> reservations,
            String sagaId) {
        return persistOrderAndOutbox(
                orderNumber,
                idempotencyKey,
                requestFingerprint,
                userId,
                customerEmail,
                request,
                reservations,
                sagaId,
                null
        );
    }

    @Transactional
    public Order persistOrderAndOutbox(
            String orderNumber,
            String idempotencyKey,
            String requestFingerprint,
            Long userId,
            String customerEmail,
            CreateOrderRequest request,
            List<ReservationResponse> reservations,
            String sagaId,
            ResolvedCheckoutAddresses resolvedAddresses) {

        Map<Long, ReservationResponse> resMap = reservations.stream()
                .collect(Collectors.toMap(ReservationResponse::productId, r -> r, (a, b) -> a));

        BigDecimal totalAmount = BigDecimal.ZERO;
        List<OrderItem> items = new ArrayList<>();

        for (OrderItemRequest reqItem : request.items()) {
            ReservationResponse res = resMap.get(reqItem.productId());
            if (res == null) {
                throw new IllegalStateException("Reservation missing for productId: " + reqItem.productId());
            }

            BigDecimal unitPrice = res.unitPrice();
            BigDecimal lineTotal = unitPrice.multiply(BigDecimal.valueOf(reqItem.quantity()));
            totalAmount = totalAmount.add(lineTotal);

            OrderItem orderItem = OrderItem.create(
                    res.reservationId(),
                    res.productId(),
                    res.productName(),
                    res.sku(),
                    unitPrice,
                    reqItem.quantity(),
                    lineTotal
            );
            items.add(orderItem);
        }

        String shippingAddressText = resolvedAddresses != null && resolvedAddresses.shippingAddress() != null
                ? resolvedAddresses.shippingAddress()
                : request.shippingAddress();
        String billingAddressText = resolvedAddresses != null && resolvedAddresses.billingAddress() != null
                ? resolvedAddresses.billingAddress()
                : (request.billingAddress() != null && !request.billingAddress().isBlank()
                        ? request.billingAddress()
                        : shippingAddressText);

        Order order = Order.create(
                orderNumber,
                idempotencyKey,
                requestFingerprint,
                userId,
                customerEmail,
                totalAmount,
                "USD",
                shippingAddressText,
                billingAddressText,
                resolvedAddresses != null ? resolvedAddresses.shippingAddressId() : null,
                resolvedAddresses != null ? resolvedAddresses.billingAddressId() : null,
                resolvedAddresses != null ? resolvedAddresses.shippingAddressSnapshotJson() : null,
                resolvedAddresses != null ? resolvedAddresses.billingAddressSnapshotJson() : null,
                OrderStatus.PENDING_PAYMENT,
                "SYSTEM"
        );

        for (OrderItem item : items) {
            order.addItem(item);
        }

        Order savedOrder = orderRepository.save(order);

        // Update Saga state
        sagaRepository.findBySagaId(sagaId).ifPresent(saga -> {
            saga.transition(SagaState.ORDER_PERSISTED, null);
            sagaRepository.save(saga);
        });

        return savedOrder;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void updateSagaState(String sagaId, SagaState newState, String error) {
        sagaRepository.findBySagaId(sagaId).ifPresent(saga -> {
            saga.transition(newState, error);
            sagaRepository.save(saga);
        });
    }

    @Transactional
    public void confirmOrderAndSaga(String orderNumber, String sagaId) {
        confirmOrderAndSaga(null, orderNumber, sagaId, null);
    }

    @Transactional
    public void confirmOrderAndSaga(Order order, String orderNumber, String sagaId) {
        confirmOrderAndSaga(order, orderNumber, sagaId, null);
    }

    @Transactional
    public void confirmOrderAndSaga(Order order, String orderNumber, String sagaId, String paymentId) {
        Order targetOrder = order;
        if (targetOrder == null) {
            targetOrder = orderRepository.findByOrderNumberWithItems(orderNumber).orElse(null);
        }
        if (targetOrder != null) {
            targetOrder.setStatus(OrderStatus.CONFIRMED, "PAYMENT_CONFIRMED");
            if (paymentId != null && !paymentId.isBlank()) {
                targetOrder.setPaymentId(paymentId);
            }
            orderRepository.save(targetOrder);

            // Write OrderCreatedEvent to outbox strictly upon verified payment and confirmation!
            if (!outboxRepository.existsByAggregateIdAndEventType(targetOrder.getOrderNumber(), OrderCreatedEvent.EVENT_TYPE)) {
                List<OrderCreatedItem> eventItems = targetOrder.getItems() != null
                        ? targetOrder.getItems().stream()
                        .map(item -> new OrderCreatedItem(
                                item.getProductId(),
                                item.getProductName(),
                                item.getSku(),
                                item.getUnitPrice(),
                                item.getQuantity(),
                                item.getLineTotal()
                        )).toList()
                        : List.of();

                String eventId = UUID.randomUUID().toString();
                OrderCreatedEvent event = new OrderCreatedEvent(
                        eventId,
                        OrderCreatedEvent.EVENT_TYPE,
                        Instant.now(),
                        targetOrder.getOrderNumber(),
                        targetOrder.getUserId(),
                        targetOrder.getCustomerEmail(),
                        targetOrder.getTotalAmount(),
                        targetOrder.getCurrency(),
                        targetOrder.getShippingAddress(),
                        eventItems
                );

                try {
                    String payloadJson = objectMapper.writeValueAsString(event);
                    OrderOutbox outbox = OrderOutbox.create(
                            eventId,
                            OrderCreatedEvent.EVENT_TYPE,
                            targetOrder.getOrderNumber(),
                            payloadJson
                    );
                    outboxRepository.save(outbox);
                } catch (JsonProcessingException e) {
                    throw new IllegalStateException("Failed to serialize OrderCreatedEvent to JSON", e);
                }
            }

            // Create initial shipment for confirmed order (single-vendor 1-to-1 cardinality)
            if (shipmentService != null) {
                try {
                    shipmentService.createShipmentForOrder(
                            targetOrder.getId(),
                            targetOrder.getOrderNumber(),
                            targetOrder.getUserId(),
                            targetOrder.getCustomerEmail(),
                            targetOrder.getShippingAddress(),
                            "STANDARD_COURIER"
                    );
                } catch (Exception ex) {
                    log.warn("Automatic shipment creation encountered an issue for confirmed order {}: {}",
                            targetOrder.getOrderNumber(), ex.getMessage());
                }
            }
        }

        if (sagaId != null) {
            sagaRepository.findBySagaId(sagaId).ifPresent(saga -> {
                saga.transition(SagaState.CONFIRMING, null);
                if (paymentId != null && !paymentId.isBlank()) {
                    saga.setPaymentId(paymentId);
                }
                sagaRepository.save(saga);
            });
        } else {
            sagaRepository.findByOrderNumber(orderNumber).ifPresent(saga -> {
                saga.transition(SagaState.CONFIRMING, null);
                if (paymentId != null && !paymentId.isBlank()) {
                    saga.setPaymentId(paymentId);
                }
                sagaRepository.save(saga);
            });
        }
    }

    @Transactional
    public void cancelOrderAndSaga(String orderNumber, String sagaId, String reason) {
        orderRepository.findByOrderNumber(orderNumber).ifPresent(order -> {
            order.setStatus(OrderStatus.CANCELLED, "PAYMENT_DECLINED");
            Order savedOrder = orderRepository.save(order);
            scheduleOrderCancelledEvent(savedOrder, reason);
        });

        if (sagaId != null) {
            sagaRepository.findBySagaId(sagaId).ifPresent(saga -> {
                saga.transition(SagaState.COMPENSATING, reason);
                sagaRepository.save(saga);
            });
        } else {
            sagaRepository.findByOrderNumber(orderNumber).ifPresent(saga -> {
                saga.transition(SagaState.COMPENSATING, reason);
                sagaRepository.save(saga);
            });
        }
    }

    @Transactional
    public void scheduleOrderCancelledEvent(Order order, String cancelReason) {
        if (order == null) {
            return;
        }
        try {
            if (!outboxRepository.existsByAggregateIdAndEventType(order.getOrderNumber(), OrderCancelledEvent.EVENT_TYPE)) {
                List<OrderCreatedItem> items = order.getItems() != null
                        ? order.getItems().stream()
                                .map(item -> new OrderCreatedItem(
                                        item.getProductId(),
                                        item.getProductName(),
                                        item.getSku(),
                                        item.getUnitPrice(),
                                        item.getQuantity(),
                                        item.getLineTotal()
                                ))
                                .toList()
                        : List.of();

                OrderCancelledEvent cancelledEvent = new OrderCancelledEvent(
                        UUID.randomUUID().toString(),
                        OrderCancelledEvent.EVENT_TYPE,
                        Instant.now(),
                        order.getOrderNumber(),
                        order.getUserId(),
                        order.getCustomerEmail(),
                        order.getTotalAmount(),
                        order.getCurrency(),
                        cancelReason != null && !cancelReason.isBlank() ? cancelReason : "Order cancelled",
                        items
                );

                String payloadJson = objectMapper.writeValueAsString(cancelledEvent);
                OrderOutbox outbox = OrderOutbox.create(
                        cancelledEvent.eventId(),
                        OrderCancelledEvent.EVENT_TYPE,
                        order.getOrderNumber(),
                        payloadJson
                );
                outboxRepository.save(outbox);
                log.info("Scheduled OrderCancelledEvent in outbox for order {}", order.getOrderNumber());
            }
        } catch (Exception ex) {
            log.error("Failed to schedule OrderCancelledEvent in outbox for order {}: {}", order.getOrderNumber(), ex.getMessage(), ex);
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public OrderSaga saveNewSaga(OrderSaga saga) {
        return sagaRepository.save(saga);
    }
}
