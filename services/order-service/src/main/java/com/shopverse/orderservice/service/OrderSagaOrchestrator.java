package com.shopverse.orderservice.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.orderservice.client.PaymentServiceClient;
import com.shopverse.orderservice.client.ProductInventoryClient;
import com.shopverse.orderservice.client.UserAddressClient;
import com.shopverse.orderservice.client.dto.InternalUserAddressDto;
import com.shopverse.orderservice.client.dto.PaymentRequestDto;
import com.shopverse.orderservice.client.dto.PaymentResponseDto;
import com.shopverse.orderservice.client.dto.ReservationRequest;
import com.shopverse.orderservice.client.dto.ReservationResponse;
import com.shopverse.orderservice.dto.CreateOrderRequest;
import com.shopverse.orderservice.dto.ExpectedOrderItemRequest;
import com.shopverse.orderservice.dto.OrderAddressSnapshotDto;
import com.shopverse.orderservice.dto.OrderItemRequest;
import com.shopverse.orderservice.dto.OrderResponse;
import com.shopverse.orderservice.dto.PricingItemDiff;
import com.shopverse.orderservice.entity.Order;
import com.shopverse.orderservice.entity.OrderSaga;
import com.shopverse.orderservice.entity.OrderStatus;
import com.shopverse.orderservice.entity.SagaState;
import com.shopverse.orderservice.exception.IdempotencyConflictException;
import com.shopverse.orderservice.exception.InventoryAllocationException;
import com.shopverse.orderservice.exception.PaymentDeclinedException;
import com.shopverse.orderservice.exception.PricingConflictException;
import com.shopverse.orderservice.exception.UserServiceUnavailableException;
import com.shopverse.orderservice.repository.OrderRepository;
import com.shopverse.orderservice.repository.OrderSagaRepository;
import com.shopverse.orderservice.util.RequestFingerprintUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class OrderSagaOrchestrator {

    private static final Logger log = LoggerFactory.getLogger(OrderSagaOrchestrator.class);

    private final ProductInventoryClient inventoryClient;
    private final PaymentServiceClient paymentClient;
    private final OrderPersistenceService persistenceService;
    private final OrderRepository orderRepository;
    private final OrderSagaRepository sagaRepository;
    private final ObjectMapper objectMapper;
    private final UserAddressClient userAddressClient;

    public OrderSagaOrchestrator(
            ProductInventoryClient inventoryClient,
            PaymentServiceClient paymentClient,
            OrderPersistenceService persistenceService,
            OrderRepository orderRepository,
            OrderSagaRepository sagaRepository,
            ObjectMapper objectMapper) {
        this(inventoryClient, paymentClient, persistenceService, orderRepository, sagaRepository, objectMapper, null);
    }

    @Autowired
    public OrderSagaOrchestrator(
            ProductInventoryClient inventoryClient,
            PaymentServiceClient paymentClient,
            OrderPersistenceService persistenceService,
            OrderRepository orderRepository,
            OrderSagaRepository sagaRepository,
            ObjectMapper objectMapper,
            UserAddressClient userAddressClient) {
        this.inventoryClient = inventoryClient;
        this.paymentClient = paymentClient;
        this.persistenceService = persistenceService;
        this.orderRepository = orderRepository;
        this.sagaRepository = sagaRepository;
        this.objectMapper = objectMapper;
        this.userAddressClient = userAddressClient;
    }

    public OrderResponse executeOrderCreationSaga(
            Long userId,
            String customerEmail,
            String idempotencyKey,
            CreateOrderRequest request) {

        String requestFingerprint = RequestFingerprintUtil.calculateFingerprint(request);

        // 1. Idempotency check against committed orders
        Optional<Order> existingOrderOpt = orderRepository.findByUserIdAndIdempotencyKey(userId, idempotencyKey);
        if (existingOrderOpt.isPresent()) {
            Order existingOrder = existingOrderOpt.get();
            if (existingOrder.getRequestFingerprint().equals(requestFingerprint)) {
                log.info("Idempotent replay detected for user {} with key {}. Returning existing order {}.",
                        userId, idempotencyKey, existingOrder.getOrderNumber());
                return OrderResponse.fromEntity(existingOrder);
            } else {
                log.warn("Idempotency conflict for user {}: key {} used with different payload fingerprint.",
                        userId, idempotencyKey);
                throw new IdempotencyConflictException(idempotencyKey,
                        "Idempotency key '" + idempotencyKey + "' was already used with different request parameters");
            }
        }

        // 2. Check for existing saga with same key (completed, in-flight, or terminal failed)
        Optional<OrderSaga> existingSagaOpt = sagaRepository.findByUserIdAndIdempotencyKey(userId, idempotencyKey);
        if (existingSagaOpt.isPresent()) {
            OrderSaga existingSaga = existingSagaOpt.get();
            if (!existingSaga.getRequestFingerprint().equals(requestFingerprint)) {
                throw new IdempotencyConflictException(idempotencyKey,
                        "Idempotency key '" + idempotencyKey + "' was already used with different request parameters");
            }
            SagaState state = existingSaga.getState();
            if (state == SagaState.COMPLETED
                    || state == SagaState.CONFIRMING
                    || state == SagaState.ORDER_PERSISTED
                    || state == SagaState.PAYMENT_PENDING) {
                Optional<Order> order = orderRepository.findByOrderNumber(existingSaga.getOrderNumber());
                if (order.isPresent()) {
                    return OrderResponse.fromEntity(order.get());
                }
            }
            if (state == SagaState.FAILED
                    || state == SagaState.COMPENSATED
                    || state == SagaState.COMPENSATION_FAILED
                    || state == SagaState.MANUAL_INTERVENTION) {
                throw new IdempotencyConflictException(idempotencyKey,
                        "Previous checkout attempt with idempotency key '" + idempotencyKey
                                + "' failed (state=" + state + "). Please retry with a new Idempotency-Key.");
            }
            throw new IdempotencyConflictException(idempotencyKey,
                    "Order creation with idempotency key '" + idempotencyKey + "' is already in progress.");
        }

        // 2b. Resolve and verify ownership of saved customer addresses outside transaction before reserving inventory
        ResolvedCheckoutAddresses resolvedAddresses = resolveCheckoutAddresses(userId, request);

        // 3. Initialize new Saga
        String orderNumber = "ORD-" + System.currentTimeMillis() + "-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        String sagaId = UUID.randomUUID().toString();

        String payloadJson;
        try {
            payloadJson = objectMapper.writeValueAsString(request);
        } catch (JsonProcessingException e) {
            payloadJson = "{}";
        }

        OrderSaga saga = OrderSaga.create(
                sagaId,
                orderNumber,
                userId,
                idempotencyKey,
                requestFingerprint,
                payloadJson
        );
        persistenceService.saveNewSaga(saga);

        persistenceService.updateSagaState(sagaId, SagaState.RESERVING, null);

        // 4. Multi-item inventory reservation with compensation tracking
        List<ReservationResponse> successfulReservations = new ArrayList<>();
        try {
            for (OrderItemRequest item : request.items()) {
                String reservationId = orderNumber + "-P" + item.productId();
                ReservationRequest reservationRequest = new ReservationRequest(
                        reservationId,
                        orderNumber,
                        item.productId(),
                        item.quantity(),
                        15 // 15 minutes TTL
                );

                log.info("Saga [{}]: Reserving {} units for product {}", sagaId, item.quantity(), item.productId());
                ReservationResponse res = inventoryClient.reserve(reservationRequest);
                if (res == null) {
                    throw new InventoryAllocationException(item.productId(), "Product service returned null reservation response");
                }
                successfulReservations.add(res);
            }

            persistenceService.updateSagaState(sagaId, SagaState.RESERVED, null);

        } catch (Exception ex) {
            log.error("Saga [{}]: Inventory reservation failed. Initiating compensation for {} items.",
                    sagaId, successfulReservations.size(), ex);

            compensateReservations(sagaId, successfulReservations, orderNumber, "Order creation failed: " + ex.getMessage());
            throw ex;
        }

        // 4b. Authoritative checkout price validation before order persistence
        validatePricingSnapshot(sagaId, orderNumber, request, successfulReservations);

        // 5. Persist Order and Outbox locally in SQL Server transaction
        Order savedOrder;
        try {
            savedOrder = persistenceService.persistOrderAndOutbox(
                    orderNumber,
                    idempotencyKey,
                    requestFingerprint,
                    userId,
                    customerEmail,
                    request,
                    successfulReservations,
                    sagaId,
                    resolvedAddresses
            );
        } catch (Exception ex) {
            log.error("Saga [{}]: Database persistence failed. Initiating compensation for {} reservations.",
                    sagaId, successfulReservations.size(), ex);

            compensateReservations(sagaId, successfulReservations, orderNumber, "Order persistence failed: " + ex.getMessage());
            throw new IllegalStateException("Failed to persist order locally: " + ex.getMessage(), ex);
        }

        // 6. Transition Saga to PAYMENT_PENDING before invoking remote Payment Service
        persistenceService.updateSagaState(sagaId, SagaState.PAYMENT_PENDING, null);

        // 7. Synchronous Payment Processing (Outside SQL Transaction)
        String paymentIdempotencyKey = orderNumber + "-PAY";
        PaymentRequestDto paymentRequest = new PaymentRequestDto(
                orderNumber,
                userId,
                savedOrder.getTotalAmount(),
                savedOrder.getCurrency(),
                "MOCK_CARD"
        );

        PaymentResponseDto paymentResponse = paymentClient.processPayment(paymentIdempotencyKey, paymentRequest, null);

        // 8. Branch based on payment outcome
        if (paymentResponse != null && paymentResponse.isSuccess()) {
            // Outcome A: SUCCESS -> Confirm Order and confirm reservations
            log.info("Saga [{}]: Payment SUCCESS for order {}. Confirming order and inventory reservations.", sagaId, orderNumber);
            savedOrder.setStatus(OrderStatus.CONFIRMED, "PAYMENT_CONFIRMED");
            if (paymentResponse.paymentId() != null) {
                savedOrder.setPaymentId(paymentResponse.paymentId());
            }
            persistenceService.confirmOrderAndSaga(savedOrder, orderNumber, sagaId, paymentResponse.paymentId());

            boolean allConfirmed = true;
            for (ReservationResponse res : successfulReservations) {
                try {
                    inventoryClient.confirm(res.reservationId());
                } catch (Exception ex) {
                    log.warn("Saga [{}]: Non-fatal error confirming reservation {}: {}",
                            sagaId, res.reservationId(), ex.getMessage());
                    allConfirmed = false;
                }
            }

            if (allConfirmed) {
                persistenceService.updateSagaState(sagaId, SagaState.COMPLETED, null);
                log.info("Saga [{}]: Order {} successfully completed and confirmed.", sagaId, orderNumber);
            } else {
                log.warn("Saga [{}]: Order {} confirmed, but some reservations require recovery worker confirmation.", sagaId, orderNumber);
            }

            return OrderResponse.fromEntity(savedOrder);

        } else if (paymentResponse != null && paymentResponse.isDeclined()) {
            // Outcome B: DECLINED -> Cancel order and release reservations
            log.warn("Saga [{}]: Payment DECLINED for order {}. Cancelling order and compensating reservations. Reason: {}",
                    sagaId, orderNumber, paymentResponse.failureReason());

            persistenceService.cancelOrderAndSaga(orderNumber, sagaId, "Payment declined: " + paymentResponse.failureReason());
            compensateReservations(sagaId, successfulReservations, orderNumber, "Payment declined: " + paymentResponse.failureReason());

            throw new PaymentDeclinedException("Payment was declined for order " + orderNumber, paymentResponse.failureReason());

        } else {
            // Outcome C: PENDING / UNKNOWN / TIMEOUT
            log.warn("Saga [{}]: Payment outcome is {} for order {}. Order remains PENDING_PAYMENT, Saga in PAYMENT_PENDING for async callback or background recovery.",
                    sagaId, paymentResponse != null ? paymentResponse.status() : "UNKNOWN", orderNumber);

            if (paymentResponse != null) {
                if (paymentResponse.paymentId() != null) {
                    savedOrder.setPaymentId(paymentResponse.paymentId());
                }
                if (paymentResponse.gatewayOrderId() != null) {
                    savedOrder.setGatewayOrderId(paymentResponse.gatewayOrderId());
                }
                java.time.LocalDateTime deadline = paymentResponse.paymentDeadline() != null
                        ? paymentResponse.paymentDeadline()
                        : java.time.LocalDateTime.now().plusMinutes(5);
                savedOrder.setPaymentDeadline(deadline);
                orderRepository.save(savedOrder);

                sagaRepository.findBySagaId(sagaId).ifPresent(s -> {
                    if (paymentResponse.paymentId() != null) {
                        s.setPaymentId(paymentResponse.paymentId());
                    }
                    if (paymentResponse.gatewayOrderId() != null) {
                        s.setGatewayOrderId(paymentResponse.gatewayOrderId());
                    }
                    s.setPaymentDeadline(deadline);
                    sagaRepository.save(s);
                });
            }

            // Crucial: Do NOT release inventory and do NOT cancel order!
            return OrderResponse.fromEntity(savedOrder);
        }
    }

    private void compensateReservations(
            String sagaId,
            List<ReservationResponse> reservations,
            String orderNumber,
            String reason) {

        persistenceService.updateSagaState(sagaId, SagaState.COMPENSATING, reason);
        boolean allCompensated = true;

        for (ReservationResponse res : reservations) {
            try {
                log.info("Saga [{}]: Compensating reservation {}", sagaId, res.reservationId());
                inventoryClient.release(res.reservationId(), reason);
            } catch (Exception ex) {
                log.error("Saga [{}]: Failed to release reservation {}: {}", sagaId, res.reservationId(), ex.getMessage());
                allCompensated = false;
            }
        }

        if (allCompensated) {
            persistenceService.updateSagaState(sagaId, SagaState.COMPENSATED, null);
            persistenceService.updateSagaState(sagaId, SagaState.FAILED, reason);
        } else {
            persistenceService.updateSagaState(sagaId, SagaState.COMPENSATION_FAILED, "Some reservations failed to release during compensation");
        }
    }

    public void completeOrderFromCallback(String orderNumber) {
        completeOrderFromCallback(orderNumber, null);
    }

    public void completeOrderFromCallback(String orderNumber, String paymentId) {
        persistenceService.confirmOrderAndSaga(null, orderNumber, null, paymentId);
        sagaRepository.findByOrderNumber(orderNumber).ifPresent(saga -> {
            saga.transition(SagaState.COMPLETED, null);
            if (paymentId != null && !paymentId.isBlank()) {
                saga.setPaymentId(paymentId);
            }
            sagaRepository.save(saga);
        });
    }

    public void cancelOrderFromCallback(String orderNumber, String reason) {
        persistenceService.cancelOrderAndSaga(orderNumber, null, reason);
        sagaRepository.findByOrderNumber(orderNumber).ifPresent(saga -> {
            saga.transition(SagaState.FAILED, reason);
            sagaRepository.save(saga);
        });
    }

    private void validatePricingSnapshot(
            String sagaId,
            String orderNumber,
            CreateOrderRequest request,
            List<ReservationResponse> successfulReservations) {

        // Expected snapshot is strictly mandatory: no request may bypass pricing validation
        if (request.expectedTotalAmount() == null || request.expectedCurrency() == null
                || request.expectedCurrency().isBlank() || request.expectedItems() == null
                || request.expectedItems().isEmpty()) {
            log.error("Saga [{}]: Missing mandatory expected price snapshot for order {}", sagaId, orderNumber);
            compensateReservations(sagaId, successfulReservations, orderNumber, "Missing mandatory expected price snapshot");
            throw new IllegalArgumentException("Expected price snapshot (expectedTotalAmount, expectedCurrency, expectedItems) is mandatory");
        }

        Map<Long, ReservationResponse> resMap = successfulReservations.stream()
                .collect(Collectors.toMap(ReservationResponse::productId, r -> r, (a, b) -> a));

        // Calculate authoritative actual total from reservations
        BigDecimal actualTotalAmount = BigDecimal.ZERO;
        for (OrderItemRequest reqItem : request.items()) {
            ReservationResponse res = resMap.get(reqItem.productId());
            BigDecimal unitPrice = res != null && res.unitPrice() != null ? res.unitPrice() : BigDecimal.ZERO;
            actualTotalAmount = actualTotalAmount.add(unitPrice.multiply(BigDecimal.valueOf(reqItem.quantity())));
        }

        // Currency validation: Store authoritative currency is USD.
        // Client-supplied expectedCurrency is strictly a comparison value and cannot alter store currency.
        String expectedCurr = request.expectedCurrency().trim().toUpperCase();
        if (!"USD".equals(expectedCurr)) {
            log.warn("Saga [{}]: Currency mismatch for order {}: expected={}, store=USD",
                    sagaId, orderNumber, expectedCurr);
            compensateReservations(sagaId, successfulReservations, orderNumber,
                    "Currency mismatch: expected " + expectedCurr + " but store currency is USD");
            throw new PricingConflictException(
                    "CURRENCY_MISMATCH",
                    request.expectedTotalAmount(),
                    actualTotalAmount,
                    expectedCurr,
                    Collections.emptyList()
            );
        }

        Map<Long, ExpectedOrderItemRequest> expectedMap = new HashMap<>();
        if (request.expectedItems() != null) {
            for (ExpectedOrderItemRequest exp : request.expectedItems()) {
                expectedMap.put(exp.productId(), exp);
            }
        }

        Map<Long, OrderItemRequest> requestedMap = new HashMap<>();
        for (OrderItemRequest req : request.items()) {
            requestedMap.put(req.productId(), req);
        }

        Set<Long> allProductIds = new TreeSet<>();
        allProductIds.addAll(expectedMap.keySet());
        allProductIds.addAll(requestedMap.keySet());

        List<PricingItemDiff> changedItems = new ArrayList<>();

        for (Long productId : allProductIds) {
            ExpectedOrderItemRequest exp = expectedMap.get(productId);
            OrderItemRequest req = requestedMap.get(productId);
            ReservationResponse res = resMap.get(productId);

            if (exp != null && req == null) {
                // Customer reviewed an item that is missing in the order items
                BigDecimal expPrice = exp.expectedUnitPrice();
                BigDecimal expLineTotal = expPrice != null ? expPrice.multiply(BigDecimal.valueOf(exp.quantity())) : BigDecimal.ZERO;
                changedItems.add(new PricingItemDiff(
                        productId,
                        "Product #" + productId,
                        0,
                        exp.quantity(),
                        expPrice,
                        null,
                        expLineTotal,
                        BigDecimal.ZERO,
                        "ITEM_MISSING"
                ));
            } else if (exp == null && req != null) {
                // Order has an item that was not in the customer's reviewed snapshot
                String productName = res != null && res.productName() != null ? res.productName() : "Product #" + productId;
                BigDecimal actualPrice = res != null && res.unitPrice() != null ? res.unitPrice() : BigDecimal.ZERO;
                BigDecimal actualLineTotal = actualPrice.multiply(BigDecimal.valueOf(req.quantity()));
                changedItems.add(new PricingItemDiff(
                        productId,
                        productName,
                        req.quantity(),
                        0,
                        null,
                        actualPrice,
                        BigDecimal.ZERO,
                        actualLineTotal,
                        "ITEM_UNEXPECTED"
                ));
            } else if (exp != null && req != null) {
                String productName = res != null && res.productName() != null ? res.productName() : "Product #" + productId;
                BigDecimal actualPrice = res != null && res.unitPrice() != null ? res.unitPrice() : BigDecimal.ZERO;
                BigDecimal expPrice = exp.expectedUnitPrice();
                BigDecimal actualLineTotal = actualPrice.multiply(BigDecimal.valueOf(req.quantity()));
                BigDecimal expLineTotal = expPrice != null ? expPrice.multiply(BigDecimal.valueOf(exp.quantity())) : BigDecimal.ZERO;

                String changeType = null;
                if (!req.quantity().equals(exp.quantity())) {
                    changeType = "QUANTITY_MISMATCH";
                } else if (expPrice != null && actualPrice.compareTo(expPrice) > 0) {
                    changeType = "PRICE_INCREASED";
                } else if (expPrice != null && actualPrice.compareTo(expPrice) < 0) {
                    changeType = "PRICE_DECREASED";
                }

                if (changeType != null) {
                    changedItems.add(new PricingItemDiff(
                            productId,
                            productName,
                            req.quantity(),
                            exp.quantity(),
                            expPrice,
                            actualPrice,
                            expLineTotal,
                            actualLineTotal,
                            changeType
                    ));
                }
            }
        }

        boolean totalMismatch = request.expectedTotalAmount().compareTo(actualTotalAmount) != 0;
        boolean itemsMismatch = !changedItems.isEmpty();

        if (totalMismatch || itemsMismatch) {
            log.warn("Saga [{}]: Pricing conflict detected for order {}. Expected total: {}, Actual total: {}, Changed items: {}",
                    sagaId, orderNumber, request.expectedTotalAmount(), actualTotalAmount, changedItems.size());
            compensateReservations(sagaId, successfulReservations, orderNumber,
                    "Checkout price conflict detected: customer consent required");

            throw new PricingConflictException(
                    "CHECKOUT_PRICE_CHANGED",
                    request.expectedTotalAmount(),
                    actualTotalAmount,
                    "USD",
                    changedItems
            );
        }
    }

    private ResolvedCheckoutAddresses resolveCheckoutAddresses(Long userId, CreateOrderRequest request) {
        Long shippingAddressId = request.shippingAddressId();
        String shippingText = null;
        String shippingSnapshotJson = null;
        InternalUserAddressDto resolvedShipDto = null;

        if (shippingAddressId != null) {
            if (userAddressClient == null) {
                throw new UserServiceUnavailableException("User address resolution client is not available");
            }
            resolvedShipDto = userAddressClient.resolveUserAddress(userId, shippingAddressId);
            shippingText = resolvedShipDto.formattedAddress();
            shippingSnapshotJson = serializeAddressSnapshot(toSnapshotDto(resolvedShipDto));
        } else if (request.shippingAddress() != null && !request.shippingAddress().isBlank()) {
            shippingText = request.shippingAddress().trim();
        } else {
            throw new IllegalArgumentException("Either shippingAddressId or shippingAddress must be provided");
        }

        Long billingAddressId = request.billingAddressId();
        String billingText;
        String billingSnapshotJson = null;

        if (billingAddressId != null) {
            if (resolvedShipDto != null && billingAddressId.equals(shippingAddressId)) {
                billingText = shippingText;
                billingSnapshotJson = shippingSnapshotJson;
            } else {
                if (userAddressClient == null) {
                    throw new UserServiceUnavailableException("User address resolution client is not available");
                }
                InternalUserAddressDto resolvedBillDto = userAddressClient.resolveUserAddress(userId, billingAddressId);
                billingText = resolvedBillDto.formattedAddress();
                billingSnapshotJson = serializeAddressSnapshot(toSnapshotDto(resolvedBillDto));
            }
        } else if (request.billingAddress() != null && !request.billingAddress().isBlank()) {
            billingText = request.billingAddress().trim();
        } else {
            billingAddressId = shippingAddressId;
            billingText = shippingText;
            billingSnapshotJson = shippingSnapshotJson;
        }

        return new ResolvedCheckoutAddresses(
                shippingAddressId,
                shippingText,
                shippingSnapshotJson,
                billingAddressId,
                billingText,
                billingSnapshotJson
        );
    }

    private OrderAddressSnapshotDto toSnapshotDto(InternalUserAddressDto dto) {
        return new OrderAddressSnapshotDto(
                dto.id(),
                dto.label(),
                dto.recipientName(),
                dto.phone(),
                dto.line1(),
                dto.line2(),
                dto.city(),
                dto.state(),
                dto.postalCode(),
                dto.countryCode(),
                dto.formattedAddress()
        );
    }

    private String serializeAddressSnapshot(OrderAddressSnapshotDto snapshot) {
        try {
            return objectMapper.writeValueAsString(snapshot);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize immutable order address snapshot", ex);
        }
    }
}

