package com.shopverse.orderservice.service;

import com.shopverse.orderservice.client.PaymentServiceClient;
import com.shopverse.orderservice.client.ProductInventoryClient;
import com.shopverse.orderservice.dto.CreateOrderRequest;
import com.shopverse.orderservice.dto.OrderResponse;
import com.shopverse.orderservice.dto.PagedResponse;
import com.shopverse.orderservice.dto.PaymentCallbackRequest;
import com.shopverse.orderservice.entity.Order;
import com.shopverse.orderservice.entity.OrderItem;
import com.shopverse.orderservice.entity.OrderStatus;
import com.shopverse.orderservice.exception.InvalidOrderStateException;
import com.shopverse.orderservice.exception.OrderAccessDeniedException;
import com.shopverse.orderservice.exception.OrderNotFoundException;
import com.shopverse.orderservice.repository.OrderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderServiceImpl implements OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderServiceImpl.class);

    private final OrderSagaOrchestrator sagaOrchestrator;
    private final OrderRepository orderRepository;
    private final ProductInventoryClient inventoryClient;
    private final PaymentServiceClient paymentClient;
    private final OrderRefundOutboxService refundOutboxService;
    private final OrderInventoryReleaseOutboxService inventoryReleaseOutboxService;
    private final com.shopverse.orderservice.shipment.service.ShipmentService shipmentService;
    private com.shopverse.orderservice.shipment.repository.ShipmentRepository shipmentRepository;
    private AdminAuditLogService adminAuditLogService;
    private OrderPersistenceService persistenceService;

    public OrderServiceImpl(
            OrderSagaOrchestrator sagaOrchestrator,
            OrderRepository orderRepository,
            ProductInventoryClient inventoryClient) {
        this(sagaOrchestrator, orderRepository, inventoryClient, null, null, null, null);
    }

    public OrderServiceImpl(
            OrderSagaOrchestrator sagaOrchestrator,
            OrderRepository orderRepository,
            ProductInventoryClient inventoryClient,
            PaymentServiceClient paymentClient) {
        this(sagaOrchestrator, orderRepository, inventoryClient, paymentClient, null, null, null);
    }

    public OrderServiceImpl(
            OrderSagaOrchestrator sagaOrchestrator,
            OrderRepository orderRepository,
            ProductInventoryClient inventoryClient,
            PaymentServiceClient paymentClient,
            OrderRefundOutboxService refundOutboxService) {
        this(sagaOrchestrator, orderRepository, inventoryClient, paymentClient, refundOutboxService, null, null);
    }

    public OrderServiceImpl(
            OrderSagaOrchestrator sagaOrchestrator,
            OrderRepository orderRepository,
            ProductInventoryClient inventoryClient,
            PaymentServiceClient paymentClient,
            OrderRefundOutboxService refundOutboxService,
            OrderInventoryReleaseOutboxService inventoryReleaseOutboxService) {
        this(sagaOrchestrator, orderRepository, inventoryClient, paymentClient, refundOutboxService, inventoryReleaseOutboxService, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public OrderServiceImpl(
            OrderSagaOrchestrator sagaOrchestrator,
            OrderRepository orderRepository,
            ProductInventoryClient inventoryClient,
            PaymentServiceClient paymentClient,
            OrderRefundOutboxService refundOutboxService,
            OrderInventoryReleaseOutboxService inventoryReleaseOutboxService,
            @org.springframework.context.annotation.Lazy com.shopverse.orderservice.shipment.service.ShipmentService shipmentService) {
        this.sagaOrchestrator = sagaOrchestrator;
        this.orderRepository = orderRepository;
        this.inventoryClient = inventoryClient;
        this.paymentClient = paymentClient;
        this.refundOutboxService = refundOutboxService;
        this.inventoryReleaseOutboxService = inventoryReleaseOutboxService;
        this.shipmentService = shipmentService;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setAdminAuditLogService(AdminAuditLogService adminAuditLogService) {
        this.adminAuditLogService = adminAuditLogService;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setPersistenceService(OrderPersistenceService persistenceService) {
        this.persistenceService = persistenceService;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setShipmentRepository(com.shopverse.orderservice.shipment.repository.ShipmentRepository shipmentRepository) {
        this.shipmentRepository = shipmentRepository;
    }


    @Override
    public OrderResponse createOrder(Long userId, String customerEmail, String idempotencyKey, CreateOrderRequest request) {
        return sagaOrchestrator.executeOrderCreationSaga(userId, customerEmail, idempotencyKey, request);
    }

    @Override
    @Transactional(readOnly = true)
    public OrderResponse getOrderById(Long id, Long currentUserId, boolean isAdmin) {
        Order order = orderRepository.findByIdWithItems(id)
                .orElseThrow(() -> new OrderNotFoundException("ID " + id));

        validateOwnership(order, currentUserId, isAdmin);
        return OrderResponse.fromEntity(order);
    }

    @Override
    @Transactional(readOnly = true)
    public com.shopverse.orderservice.dto.InternalOrderDetailsDto getInternalOrderDetails(String orderNumber) {
        Order order = orderRepository.findByOrderNumber(orderNumber)
                .orElseThrow(() -> new OrderNotFoundException("orderNumber " + orderNumber));

        java.util.List<com.shopverse.orderservice.dto.InternalOrderItemDto> items = order.getItems() != null
                ? order.getItems().stream()
                        .map(item -> new com.shopverse.orderservice.dto.InternalOrderItemDto(
                                item.getProductId(),
                                item.getProductName(),
                                item.getSku(),
                                item.getQuantity(),
                                item.getUnitPrice(),
                                item.getLineTotal()
                        ))
                        .toList()
                : java.util.Collections.emptyList();

        String shipmentStatus = null;
        String carrier = null;
        String trackingNumber = null;
        java.time.LocalDateTime estimatedDeliveryAt = null;

        if (shipmentRepository != null) {
            java.util.Optional<com.shopverse.orderservice.shipment.entity.Shipment> shipmentOpt =
                    shipmentRepository.findByOrderNumber(orderNumber);
            if (shipmentOpt.isPresent()) {
                var shipment = shipmentOpt.get();
                shipmentStatus = shipment.getStatus() != null ? shipment.getStatus().name() : null;
                carrier = shipment.getCarrier();
                trackingNumber = shipment.getTrackingNumber();
                estimatedDeliveryAt = shipment.getEstimatedDeliveryAt();
            }
        }

        return new com.shopverse.orderservice.dto.InternalOrderDetailsDto(
                order.getOrderNumber(),
                order.getUserId(),
                order.getCustomerEmail(),
                order.getTotalAmount(),
                order.getCurrency(),
                order.getStatus().name(),
                order.getPaymentDeadline(),
                order.getCreatedAt(),
                items,
                shipmentStatus,
                carrier,
                trackingNumber,
                estimatedDeliveryAt
        );
    }

    @Override
    @Transactional(readOnly = true)
    public java.util.List<com.shopverse.orderservice.dto.InternalOrderSummaryDto> getRecentOrdersForCustomer(Long userId, int limit) {
        int sanitizedLimit = Math.min(Math.max(1, limit), 10);
        org.springframework.data.domain.PageRequest pageRequest =
                org.springframework.data.domain.PageRequest.of(0, sanitizedLimit, org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Direction.DESC, "createdAt"));
        Page<Order> page = orderRepository.findByUserId(userId, pageRequest);
        return page.getContent().stream()
                .map(this::toInternalOrderSummary)
                .toList();
    }

    private com.shopverse.orderservice.dto.InternalOrderSummaryDto toInternalOrderSummary(Order order) {
        int itemCount = 0;
        String itemSummary = "No items";
        if (order.getItems() != null && !order.getItems().isEmpty()) {
            itemCount = order.getItems().stream()
                    .mapToInt(item -> item.getQuantity() != null ? item.getQuantity() : 0)
                    .sum();
            java.util.List<String> itemNames = order.getItems().stream()
                    .map(item -> item.getProductName() + " (x" + item.getQuantity() + ")")
                    .limit(2)
                    .toList();
            if (order.getItems().size() <= 2) {
                itemSummary = String.join(", ", itemNames);
            } else {
                itemSummary = String.join(", ", itemNames) + " and " + (order.getItems().size() - 2) + " other item(s)";
            }
        }
        return new com.shopverse.orderservice.dto.InternalOrderSummaryDto(
                order.getOrderNumber(),
                order.getStatus().name(),
                order.getTotalAmount(),
                order.getCurrency() != null ? order.getCurrency() : "USD",
                order.getCreatedAt(),
                itemCount,
                itemSummary
        );
    }

    @Override
    @Transactional(readOnly = true)
    public OrderResponse getOrderByOrderNumber(String orderNumber, Long currentUserId, boolean isAdmin) {
        Order order = orderRepository.findByOrderNumberWithItems(orderNumber)
                .orElseThrow(() -> new OrderNotFoundException("orderNumber " + orderNumber));

        validateOwnership(order, currentUserId, isAdmin);
        return OrderResponse.fromEntity(order);
    }

    @Override
    @Transactional(readOnly = true)
    public PagedResponse<OrderResponse> getOrders(Long currentUserId, boolean isAdmin, Pageable pageable) {
        Page<Order> page;
        if (isAdmin) {
            page = orderRepository.findAll(pageable);
        } else {
            page = orderRepository.findByUserId(currentUserId, pageable);
        }

        return PagedResponse.fromPage(page.map(OrderResponse::fromEntity));
    }

    @Override
    @Transactional
    public OrderResponse cancelOrder(Long id, Long currentUserId, boolean isAdmin, String reason) {
        Order order = orderRepository.findByIdWithItems(id)
                .orElseThrow(() -> new OrderNotFoundException("ID " + id));

        validateOwnership(order, currentUserId, isAdmin);

        if (order.getStatus() == OrderStatus.CANCELLED) {
            log.info("Order {} is already cancelled. Returning idempotent response.", order.getOrderNumber());
            return OrderResponse.fromEntity(order);
        }

        if (order.getStatus() != OrderStatus.PENDING_PAYMENT && order.getStatus() != OrderStatus.CONFIRMED) {
            throw new InvalidOrderStateException("Order with status " + order.getStatus() + " cannot be cancelled");
        }

        String actor = isAdmin ? "ADMIN" : "USER_" + currentUserId;
        String cancelReason = reason != null && !reason.isBlank() ? reason : "Order cancelled by " + actor;

        // Ensure shipment has not already been dispatched
        if (shipmentService != null && shipmentService.isShipmentDispatched(order.getOrderNumber())) {
            throw new InvalidOrderStateException("Cannot cancel order " + order.getOrderNumber() + ": shipment has already been dispatched");
        }

        // If order was CONFIRMED, durable refund MUST be scheduled atomically in this transaction
        if (order.getStatus() == OrderStatus.CONFIRMED) {
            String paymentId = order.getPaymentId();
            if (paymentId == null || paymentId.isBlank()) {
                log.error("Cannot cancel confirmed order {}: Missing payment ID required for refund", order.getOrderNumber());
                throw new InvalidOrderStateException("Cannot cancel confirmed order " + order.getOrderNumber() + ": missing payment information for refund processing");
            }

            if (refundOutboxService == null) {
                log.error("Cannot cancel confirmed order {}: RefundOutboxService is unavailable", order.getOrderNumber());
                throw new IllegalStateException("Refund service is unavailable; cannot cancel confirmed order without refund");
            }

            refundOutboxService.scheduleRefund(
                    order.getOrderNumber(),
                    paymentId,
                    order.getTotalAmount(),
                    order.getCurrency(),
                    cancelReason
            );
            log.info("Durable refund scheduled for confirmed order {}: paymentId={}, amount={} {}",
                    order.getOrderNumber(), paymentId, order.getTotalAmount(), order.getCurrency());
        }

        // Atomically schedule durable inventory release tasks within cancellation transaction
        if (inventoryReleaseOutboxService != null) {
            for (OrderItem item : order.getItems()) {
                inventoryReleaseOutboxService.scheduleRelease(
                        order.getOrderNumber(),
                        item.getReservationId(),
                        cancelReason
                );
            }
        }

        OrderStatus previousStatus = order.getStatus();
        order.setStatus(OrderStatus.CANCELLED, actor);
        Order savedOrder = orderRepository.save(order);

        if (persistenceService != null) {
            persistenceService.scheduleOrderCancelledEvent(savedOrder, cancelReason);
        }

        if (isAdmin && adminAuditLogService != null) {
            adminAuditLogService.record(
                    "ORDER_CANCELLED",
                    "ORDER",
                    "ORDER",
                    savedOrder.getOrderNumber(),
                    "status=" + previousStatus,
                    "status=CANCELLED",
                    cancelReason
            );
        }

        // Cancel associated shipment if present in pre-dispatch state
        if (shipmentService != null) {
            shipmentService.cancelShipmentForOrder(order.getOrderNumber(), cancelReason);
        }

        // Attempt immediate best-effort release of reservations in Product Service
        for (OrderItem item : order.getItems()) {
            try {
                var response = inventoryClient.release(item.getReservationId(), cancelReason);
                if (response != null && inventoryReleaseOutboxService != null) {
                    inventoryReleaseOutboxService.markCompletedByReservationId(item.getReservationId());
                }
            } catch (Exception ex) {
                log.warn("Immediate release failed for reservation {} (order {}). Durable worker will retry: {}",
                        item.getReservationId(), order.getOrderNumber(), ex.getMessage());
            }
        }

        log.info("Order {} cancelled successfully by {}", order.getOrderNumber(), actor);
        return OrderResponse.fromEntity(savedOrder);
    }

    @Override
    @Transactional
    public void handlePaymentCallback(String orderNumber, PaymentCallbackRequest request) {
        log.info("Processing payment callback for orderNumber={}, status={}", orderNumber, request.status());
        Order order = orderRepository.findByOrderNumberWithItems(orderNumber)
                .orElseThrow(() -> new OrderNotFoundException("orderNumber " + orderNumber));

        if (order.getStatus() == OrderStatus.CONFIRMED) {
            log.info("Order {} is already CONFIRMED. Ignoring idempotent callback.", orderNumber);
            return;
        }

        if (order.getStatus() == OrderStatus.CANCELLED) {
            if (request.isSuccess()) {
                // Rule F: Late payment received for already cancelled/expired order -> Auto-refund!
                log.warn("Late payment SUCCESS received for already CANCELLED order {}. Scheduling durable refund.", orderNumber);
                java.math.BigDecimal refundAmount = request.amount() != null ? request.amount() : order.getTotalAmount();
                String refundCurrency = request.currency() != null ? request.currency() : order.getCurrency();
                if (refundOutboxService != null && request.paymentId() != null) {
                    refundOutboxService.scheduleRefund(
                            orderNumber,
                            request.paymentId(),
                            refundAmount,
                            refundCurrency,
                            "Order was cancelled or expired prior to payment confirmation"
                    );
                } else if (paymentClient != null && request.paymentId() != null) {
                    paymentClient.refundPayment(
                            request.paymentId(),
                            refundAmount,
                            "Order was cancelled or expired prior to payment confirmation",
                            null
                    );
                }
            } else {
                log.info("Order {} is already CANCELLED and payment callback is {}. No action required.", orderNumber, request.status());
            }
            return;
        }

        if (order.getStatus() == OrderStatus.PENDING_PAYMENT) {
            if (request.isSuccess()) {
                // Verify payment amount and currency integrity against authoritative order total
                java.math.BigDecimal capturedAmount = request.amount();
                String capturedCurrency = request.currency();
                boolean amountMatches = capturedAmount == null || capturedAmount.compareTo(order.getTotalAmount()) == 0;
                boolean currencyMatches = capturedCurrency == null || capturedCurrency.equalsIgnoreCase(order.getCurrency());

                if (!amountMatches || !currencyMatches) {
                    log.error("Payment integrity violation for order {}: captured {} {}, expected {} {}. Cancelling order, releasing stock, and scheduling auto-refund.",
                            orderNumber, capturedAmount, capturedCurrency, order.getTotalAmount(), order.getCurrency());

                    order.setStatus(OrderStatus.CANCELLED, "PAYMENT_AMOUNT_MISMATCH");
                    orderRepository.save(order);

                    // Release inventory reservations
                    for (OrderItem item : order.getItems()) {
                        if (inventoryReleaseOutboxService != null) {
                            inventoryReleaseOutboxService.scheduleRelease(orderNumber, item.getReservationId(), "Payment amount mismatch");
                        }
                        try {
                            var response = inventoryClient.release(item.getReservationId(), "Payment amount mismatch");
                            if (response != null && inventoryReleaseOutboxService != null) {
                                inventoryReleaseOutboxService.markCompletedByReservationId(item.getReservationId());
                            }
                        } catch (Exception ex) {
                            log.error("Error releasing reservation {} for order {}: {}", item.getReservationId(), orderNumber, ex.getMessage());
                        }
                    }

                    sagaOrchestrator.cancelOrderFromCallback(orderNumber, "Payment amount mismatch: captured " + capturedAmount + " " + capturedCurrency + ", expected " + order.getTotalAmount() + " " + order.getCurrency());

                    // Schedule auto-refund for the amount that was actually captured
                    java.math.BigDecimal refundAmount = capturedAmount != null ? capturedAmount : order.getTotalAmount();
                    String refundCurrency = capturedCurrency != null ? capturedCurrency : order.getCurrency();
                    if (refundOutboxService != null && request.paymentId() != null) {
                        refundOutboxService.scheduleRefund(
                                orderNumber,
                                request.paymentId(),
                                refundAmount,
                                refundCurrency,
                                "Payment amount mismatch: captured " + capturedAmount + " " + capturedCurrency + ", expected " + order.getTotalAmount() + " " + order.getCurrency()
                        );
                    } else if (paymentClient != null && request.paymentId() != null) {
                        paymentClient.refundPayment(
                                request.paymentId(),
                                refundAmount,
                                "Payment amount mismatch",
                                null
                        );
                    }
                    return;
                }

                // 1. Confirm inventory reservations
                boolean allConfirmed = true;
                for (OrderItem item : order.getItems()) {
                    try {
                        inventoryClient.confirm(item.getReservationId());
                    } catch (Exception ex) {
                        log.error("Failed to confirm reservation {} for order {}: {}",
                                item.getReservationId(), orderNumber, ex.getMessage());
                        allConfirmed = false;
                    }
                }

                if (allConfirmed) {
                    sagaOrchestrator.completeOrderFromCallback(orderNumber, request.paymentId());
                    log.info("Order {} confirmed successfully via payment callback.", orderNumber);
                } else {
                    // Reservation could not be confirmed (e.g. expired 15m TTL). Compensate & Refund!
                    log.error("Stock confirmation failed for order {}. Cancelling order and scheduling durable refund.", orderNumber);
                    order.setStatus(OrderStatus.CANCELLED, "INVENTORY_CONFIRM_FAILED");
                    orderRepository.save(order);
                    for (OrderItem item : order.getItems()) {
                        try {
                            inventoryClient.release(item.getReservationId(), "Stock confirmation failed");
                        } catch (Exception ignored) {}
                    }
                    java.math.BigDecimal refundAmount = capturedAmount != null ? capturedAmount : order.getTotalAmount();
                    String refundCurrency = capturedCurrency != null ? capturedCurrency : order.getCurrency();
                    if (refundOutboxService != null && request.paymentId() != null) {
                        refundOutboxService.scheduleRefund(
                                orderNumber,
                                request.paymentId(),
                                refundAmount,
                                refundCurrency,
                                "Stock confirmation failed: reservation expired"
                        );
                    } else if (paymentClient != null && request.paymentId() != null) {
                        paymentClient.refundPayment(
                                request.paymentId(),
                                refundAmount,
                                "Stock confirmation failed: reservation expired",
                                null
                        );
                    }
                }
            } else if (request.isDeclined() || request.isExpired()) {
                log.warn("Payment {} for order {}. Cancelling order and releasing reservations.", request.status(), orderNumber);
                order.setStatus(OrderStatus.CANCELLED, "PAYMENT_" + request.status());
                orderRepository.save(order);
                for (OrderItem item : order.getItems()) {
                    if (inventoryReleaseOutboxService != null) {
                        inventoryReleaseOutboxService.scheduleRelease(orderNumber, item.getReservationId(), "Payment " + request.status());
                    }
                    try {
                        var response = inventoryClient.release(item.getReservationId(), "Payment " + request.status());
                        if (response != null && inventoryReleaseOutboxService != null) {
                            inventoryReleaseOutboxService.markCompletedByReservationId(item.getReservationId());
                        }
                    } catch (Exception ex) {
                        log.error("Error releasing reservation {} for order {}: {}", item.getReservationId(), orderNumber, ex.getMessage());
                    }
                }
                sagaOrchestrator.cancelOrderFromCallback(orderNumber, "Payment " + request.status() + ": " + request.failureReason());
            } else {
                log.warn("Payment status is UNKNOWN for order {}. Keeping order in PENDING_PAYMENT.", orderNumber);
            }
        }
    }

    private void validateOwnership(Order order, Long currentUserId, boolean isAdmin) {
        if (!isAdmin && !order.getUserId().equals(currentUserId)) {
            throw new OrderAccessDeniedException("You do not have permission to access or modify this order");
        }
    }

    @Override
    @Transactional(readOnly = true)
    public java.util.List<com.shopverse.orderservice.entity.OrderRefundOutbox> getFailedRefundsForAdmin() {
        if (refundOutboxService == null) {
            return java.util.Collections.emptyList();
        }
        return refundOutboxService.getFailedRefunds();
    }
}
