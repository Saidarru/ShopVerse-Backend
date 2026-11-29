package com.shopverse.orderservice.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.orderservice.client.PaymentServiceClient;
import com.shopverse.orderservice.client.ProductInventoryClient;
import com.shopverse.orderservice.client.dto.PaymentRequestDto;
import com.shopverse.orderservice.client.dto.PaymentResponseDto;
import com.shopverse.orderservice.dto.CreateOrderRequest;
import com.shopverse.orderservice.dto.OrderItemRequest;
import com.shopverse.orderservice.entity.Order;
import com.shopverse.orderservice.entity.OrderSaga;
import com.shopverse.orderservice.entity.SagaState;
import com.shopverse.orderservice.exception.PaymentNetworkException;
import com.shopverse.orderservice.repository.OrderRepository;
import com.shopverse.orderservice.repository.OrderSagaRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Component
@ConditionalOnProperty(name = "app.saga.recovery.enabled", havingValue = "true", matchIfMissing = true)
public class SagaRecoveryWorker {

    private static final Logger log = LoggerFactory.getLogger(SagaRecoveryWorker.class);

    private final OrderSagaRepository sagaRepository;
    private final ProductInventoryClient inventoryClient;
    private final PaymentServiceClient paymentClient;
    private final OrderPersistenceService persistenceService;
    private final OrderRepository orderRepository;
    private final ObjectMapper objectMapper;
    private final int stuckThresholdMinutes;

    public SagaRecoveryWorker(
            OrderSagaRepository sagaRepository,
            ProductInventoryClient inventoryClient,
            PaymentServiceClient paymentClient,
            OrderPersistenceService persistenceService,
            OrderRepository orderRepository,
            ObjectMapper objectMapper,
            @Value("${app.saga.recovery.threshold-minutes:5}") int stuckThresholdMinutes) {
        this.sagaRepository = sagaRepository;
        this.inventoryClient = inventoryClient;
        this.paymentClient = paymentClient;
        this.persistenceService = persistenceService;
        this.orderRepository = orderRepository;
        this.objectMapper = objectMapper;
        this.stuckThresholdMinutes = stuckThresholdMinutes;
    }

    @Scheduled(fixedDelayString = "${app.saga.recovery.fixed-delay-ms:60000}", initialDelayString = "${app.saga.recovery.initial-delay-ms:30000}")
    public void recoverStuckSagas() {
        LocalDateTime cutoff = LocalDateTime.now().minusMinutes(stuckThresholdMinutes);
        List<SagaState> stuckStates = List.of(
                SagaState.STARTED,
                SagaState.RESERVING,
                SagaState.RESERVED,
                SagaState.ORDER_PERSISTED,
                SagaState.PAYMENT_PENDING,
                SagaState.CONFIRMING,
                SagaState.COMPENSATING,
                SagaState.COMPENSATION_FAILED
        );

        List<OrderSaga> stuckSagas = sagaRepository.findStuckSagas(stuckStates, cutoff);
        if (stuckSagas.isEmpty()) {
            return;
        }

        log.warn("Found {} stuck sagas requiring recovery", stuckSagas.size());

        for (OrderSaga saga : stuckSagas) {
            recoverSaga(saga);
        }
    }

    public void recoverSaga(OrderSaga saga) {
        log.info("Attempting recovery for stuck saga [{}], state={}, orderNumber={}",
                saga.getSagaId(), saga.getState(), saga.getOrderNumber());

        try {
            switch (saga.getState()) {
                case STARTED, RESERVING, RESERVED -> recoverPrePersistenceSaga(saga);
                case ORDER_PERSISTED, PAYMENT_PENDING -> recoverPaymentPendingSaga(saga);
                case CONFIRMING -> recoverConfirmingSaga(saga);
                case COMPENSATING, COMPENSATION_FAILED -> recoverCompensatingSaga(saga);
                default -> log.debug("Saga [{}] in state {} does not require recovery action", saga.getSagaId(), saga.getState());
            }
        } catch (Exception ex) {
            log.error("Error during saga recovery for [{}]: {}", saga.getSagaId(), ex.getMessage(), ex);
            saga.incrementRetry(ex.getMessage());
            sagaRepository.save(saga);
        }
    }

    private void recoverPrePersistenceSaga(OrderSaga saga) {
        log.info("Releasing reservations for pre-persistence failed saga [{}]", saga.getSagaId());
        releaseReservationsFromPayload(saga, "Saga recovery worker releasing unpersisted reservation");
        saga.transition(SagaState.FAILED, "Aborted and compensated by SagaRecoveryWorker due to pre-persistence timeout");
        sagaRepository.save(saga);
        log.info("Saga [{}] marked FAILED after recovery compensation", saga.getSagaId());
    }

    private void recoverPaymentPendingSaga(OrderSaga saga) {
        String orderNumber = saga.getOrderNumber();
        log.info("Reconciling payment status for saga [{}] order [{}]", saga.getSagaId(), orderNumber);

        Optional<PaymentResponseDto> paymentOpt;
        try {
            paymentOpt = paymentClient.getPaymentByOrderNumber(orderNumber, null);
        } catch (PaymentNetworkException ex) {
            // Payment Service unavailable: Keep Saga pending and retry later.
            // A missing payment record or unavailable Payment Service must NEVER automatically trigger order cancellation or inventory release.
            log.warn("Payment Service unavailable while recovering saga [{}]: {}. Keeping saga pending.",
                    saga.getSagaId(), ex.getMessage());
            saga.incrementRetry("Payment Service unavailable during recovery");
            sagaRepository.save(saga);
            return;
        }

        if (paymentOpt.isPresent()) {
            PaymentResponseDto payment = paymentOpt.get();
            if (payment.isSuccess()) {
                log.info("Saga [{}]: Recovered payment SUCCESS for order {}. Continuing confirmation.", saga.getSagaId(), orderNumber);
                completeOrderConfirmation(saga);
            } else if (payment.isDeclined()) {
                log.warn("Saga [{}]: Recovered payment DECLINED for order {}. Cancelling order and compensating.",
                        saga.getSagaId(), orderNumber);
                cancelOrderAndCompensate(saga, "Payment declined: " + payment.failureReason());
            } else {
                // PENDING or UNKNOWN: Keep Saga pending and reconcile later.
                log.info("Saga [{}]: Recovered payment status is {} for order {}. Keeping saga pending.",
                        saga.getSagaId(), payment.status(), orderNumber);
                saga.incrementRetry("Payment status is " + payment.status() + ", pending reconciliation");
                sagaRepository.save(saga);
            }
        } else {
            // NOT FOUND: Payment does not exist in Payment Service yet.
            // Safely retry the original payment request using its original idempotency key: orderNumber + "-PAY".
            log.info("Saga [{}]: Payment record NOT FOUND for order {}. Retrying payment with original key {}.",
                    saga.getSagaId(), orderNumber, orderNumber + "-PAY");

            Optional<Order> orderOpt = orderRepository.findByOrderNumber(orderNumber);
            if (orderOpt.isEmpty()) {
                log.error("Saga [{}]: Order {} missing from DB during recovery. Keeping saga pending.", saga.getSagaId(), orderNumber);
                saga.incrementRetry("Order entity not found");
                sagaRepository.save(saga);
                return;
            }

            Order order = orderOpt.get();
            String paymentIdempotencyKey = orderNumber + "-PAY";
            PaymentRequestDto paymentRequest = new PaymentRequestDto(
                    orderNumber,
                    order.getUserId(),
                    order.getTotalAmount(),
                    order.getCurrency(),
                    "MOCK_CARD"
            );

            PaymentResponseDto retryResponse = paymentClient.processPayment(paymentIdempotencyKey, paymentRequest, null);

            if (retryResponse != null && retryResponse.isSuccess()) {
                log.info("Saga [{}]: Safe payment retry SUCCEEDED for order {}. Continuing confirmation.", saga.getSagaId(), orderNumber);
                completeOrderConfirmation(saga);
            } else if (retryResponse != null && retryResponse.isDeclined()) {
                log.warn("Saga [{}]: Safe payment retry DECLINED for order {}. Cancelling order and compensating.",
                        saga.getSagaId(), orderNumber);
                cancelOrderAndCompensate(saga, "Payment retry declined: " + retryResponse.failureReason());
            } else {
                log.info("Saga [{}]: Payment retry outcome is {} for order {}. Keeping saga pending.",
                        saga.getSagaId(), retryResponse != null ? retryResponse.status() : "UNKNOWN", orderNumber);
                saga.incrementRetry("Payment retry pending or unknown");
                sagaRepository.save(saga);
            }
        }
    }

    private void recoverConfirmingSaga(OrderSaga saga) {
        log.info("Saga [{}]: Retrying reservation confirmation for order {}", saga.getSagaId(), saga.getOrderNumber());
        completeOrderConfirmation(saga);
    }

    private void recoverCompensatingSaga(OrderSaga saga) {
        log.info("Saga [{}]: Retrying compensation release for order {}", saga.getSagaId(), saga.getOrderNumber());
        boolean allReleased = releaseReservationsFromPayload(saga, "Saga recovery worker retry compensation");
        if (allReleased) {
            persistenceService.updateSagaState(saga.getSagaId(), SagaState.COMPENSATED, null);
            persistenceService.updateSagaState(saga.getSagaId(), SagaState.FAILED, "Compensated during recovery");
            log.info("Saga [{}] marked FAILED after recovery compensation", saga.getSagaId());
        } else {
            saga.incrementRetry("Some reservations could not be released during compensation");
            sagaRepository.save(saga);
        }
    }

    private void completeOrderConfirmation(OrderSaga saga) {
        String orderNumber = saga.getOrderNumber();
        persistenceService.confirmOrderAndSaga(orderNumber, saga.getSagaId());

        boolean allConfirmed = true;
        try {
            com.fasterxml.jackson.databind.JsonNode root = objectMapper.readTree(saga.getPayload());
            com.fasterxml.jackson.databind.JsonNode itemsNode = root.get("items");
            if (itemsNode != null && itemsNode.isArray()) {
                for (com.fasterxml.jackson.databind.JsonNode itemNode : itemsNode) {
                    if (itemNode.has("productId")) {
                        long productId = itemNode.get("productId").asLong();
                        String reservationId = orderNumber + "-P" + productId;
                        try {
                            inventoryClient.confirm(reservationId);
                        } catch (Exception ex) {
                            log.warn("Saga [{}]: Non-fatal error confirming reservation {}: {}",
                                    saga.getSagaId(), reservationId, ex.getMessage());
                            allConfirmed = false;
                        }
                    }
                }
            }
        } catch (Exception ex) {
            log.error("Failed to parse saga payload for confirmation: {}", ex.getMessage());
            allConfirmed = false;
        }

        if (allConfirmed) {
            persistenceService.updateSagaState(saga.getSagaId(), SagaState.COMPLETED, null);
            log.info("Saga [{}] successfully completed via recovery worker", saga.getSagaId());
        } else {
            saga.incrementRetry("Product Service reservation confirmation pending retry");
            sagaRepository.save(saga);
        }
    }

    private void cancelOrderAndCompensate(OrderSaga saga, String reason) {
        String orderNumber = saga.getOrderNumber();
        persistenceService.cancelOrderAndSaga(orderNumber, saga.getSagaId(), reason);
        boolean allReleased = releaseReservationsFromPayload(saga, reason);
        if (allReleased) {
            persistenceService.updateSagaState(saga.getSagaId(), SagaState.COMPENSATED, null);
            persistenceService.updateSagaState(saga.getSagaId(), SagaState.FAILED, reason);
            log.info("Saga [{}] successfully compensated and marked FAILED", saga.getSagaId());
        } else {
            saga.incrementRetry("Some reservations could not be released during compensation");
            sagaRepository.save(saga);
        }
    }

    private boolean releaseReservationsFromPayload(OrderSaga saga, String reason) {
        boolean allReleased = true;
        try {
            com.fasterxml.jackson.databind.JsonNode root = objectMapper.readTree(saga.getPayload());
            com.fasterxml.jackson.databind.JsonNode itemsNode = root.get("items");
            if (itemsNode != null && itemsNode.isArray()) {
                for (com.fasterxml.jackson.databind.JsonNode itemNode : itemsNode) {
                    if (itemNode.has("productId")) {
                        long productId = itemNode.get("productId").asLong();
                        String reservationId = saga.getOrderNumber() + "-P" + productId;
                        try {
                            inventoryClient.release(reservationId, reason);
                        } catch (Exception ex) {
                            log.warn("Recovery failed to release reservation {}: {}", reservationId, ex.getMessage());
                            allReleased = false;
                        }
                    }
                }
            }
        } catch (Exception ex) {
            log.error("Failed to parse saga payload: {}", ex.getMessage());
            allReleased = false;
        }
        return allReleased;
    }
}
