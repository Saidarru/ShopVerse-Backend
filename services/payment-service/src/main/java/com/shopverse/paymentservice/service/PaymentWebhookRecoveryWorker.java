package com.shopverse.paymentservice.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.paymentservice.entity.Payment;
import com.shopverse.paymentservice.entity.PaymentStatus;
import com.shopverse.paymentservice.entity.PaymentWebhookEvent;
import com.shopverse.paymentservice.repository.PaymentRepository;
import com.shopverse.paymentservice.repository.PaymentWebhookEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Component
@ConditionalOnProperty(name = "app.payment.webhook.recovery.enabled", havingValue = "true", matchIfMissing = true)
public class PaymentWebhookRecoveryWorker {

    private static final Logger log = LoggerFactory.getLogger(PaymentWebhookRecoveryWorker.class);

    private final PaymentWebhookEventRepository webhookEventRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentService paymentService;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactionTemplate;
    private final int maxRetries;
    private final int leaseDurationMinutes;

    public PaymentWebhookRecoveryWorker(
            PaymentWebhookEventRepository webhookEventRepository,
            PaymentRepository paymentRepository,
            PaymentService paymentService,
            ObjectMapper objectMapper,
            TransactionTemplate transactionTemplate,
            @Value("${app.payment.webhook.recovery.max-retries:10}") int maxRetries,
            @Value("${app.payment.webhook.recovery.lease-duration-minutes:2}") int leaseDurationMinutes) {
        this.webhookEventRepository = webhookEventRepository;
        this.paymentRepository = paymentRepository;
        this.paymentService = paymentService;
        this.objectMapper = objectMapper;
        this.transactionTemplate = transactionTemplate;
        this.maxRetries = maxRetries;
        this.leaseDurationMinutes = leaseDurationMinutes;
    }

    @Scheduled(
            fixedDelayString = "${app.payment.webhook.recovery.poll-interval-ms:5000}",
            initialDelayString = "${app.payment.webhook.recovery.initial-delay-ms:5000}"
    )
    public int processPendingWebhooksBatch() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime staleThreshold = now.minusMinutes(leaseDurationMinutes);

        List<PaymentWebhookEvent> candidates = webhookEventRepository.findReadyForRetry(
                now, staleThreshold, PageRequest.of(0, 20)
        );

        if (candidates.isEmpty()) {
            return 0;
        }

        log.debug("Found {} webhook event(s) eligible for recovery/retry", candidates.size());
        int processedCount = 0;

        for (PaymentWebhookEvent candidate : candidates) {
            LocalDateTime deadline = now.plusMinutes(leaseDurationMinutes);
            int claimed = webhookEventRepository.claimRecord(candidate.getId(), now, deadline);
            if (claimed == 0) {
                log.debug("Webhook event {} already claimed by another worker instance. Skipping.", candidate.getId());
                continue;
            }

            boolean success = processCandidate(candidate);
            if (success) {
                processedCount++;
            }
        }

        return processedCount;
    }

    private boolean processCandidate(PaymentWebhookEvent event) {
        try {
            JsonNode root = objectMapper.readTree(event.getPayload());
            String eventType = root.path("event").asText(event.getEventType());

            JsonNode paymentEntity = root.path("payload").path("payment").path("entity");
            JsonNode orderEntity = root.path("payload").path("order").path("entity");

            String gatewayPaymentId = paymentEntity.hasNonNull("id") ? paymentEntity.path("id").asText() : event.getGatewayPaymentId();
            String gatewayOrderId = paymentEntity.hasNonNull("order_id")
                    ? paymentEntity.path("order_id").asText()
                    : (orderEntity.hasNonNull("id") ? orderEntity.path("id").asText() : event.getGatewayOrderId());

            String orderNumber = paymentEntity.path("notes").path("orderNumber").asText(
                    orderEntity.path("receipt").asText(event.getOrderNumber())
            );

            // Look up payment
            Optional<Payment> paymentOpt = Optional.empty();
            if (orderNumber != null && !orderNumber.isBlank()) {
                paymentOpt = paymentRepository.findByOrderNumber(orderNumber);
            }
            if (paymentOpt.isEmpty() && gatewayOrderId != null && !gatewayOrderId.isBlank()) {
                paymentOpt = paymentRepository.findByGatewayOrderId(gatewayOrderId);
            }
            if (paymentOpt.isEmpty() && gatewayPaymentId != null && !gatewayPaymentId.isBlank()) {
                paymentOpt = paymentRepository.findByGatewayPaymentId(gatewayPaymentId);
            }

            if (paymentOpt.isEmpty()) {
                int retryDelay = calculateExponentialBackoff(event.getRetryCount() + 1);
                log.warn("Payment record still not found during webhook recovery for event {} (order={}, retry={}/{}). Next retry in {}s",
                        event.getEventId(), orderNumber, event.getRetryCount() + 1, maxRetries, retryDelay);

                event.incrementRetry(retryDelay, maxRetries, "Payment record not found yet");
                webhookEventRepository.save(event);
                return false;
            }

            // Determine target payment status
            PaymentStatus targetStatus = null;
            String errorReason = null;
            if ("order.paid".equalsIgnoreCase(eventType) ||
                    "payment.captured".equalsIgnoreCase(eventType) ||
                    "payment.authorized".equalsIgnoreCase(eventType)) {
                targetStatus = PaymentStatus.SUCCESS;
            } else if ("payment.failed".equalsIgnoreCase(eventType)) {
                targetStatus = PaymentStatus.DECLINED;
                errorReason = paymentEntity.path("error_description").asText("Payment failed on gateway");
            }

            if (targetStatus == null) {
                log.info("Webhook event {} is unhandled type {}. Marking PROCESSED.", event.getEventId(), eventType);
                event.markProcessed();
                webhookEventRepository.save(event);
                return true;
            }

            final PaymentStatus finalTargetStatus = targetStatus;
            final String finalErrorReason = errorReason;

            // Apply transition inside short transaction
            if (transactionTemplate != null) {
                transactionTemplate.executeWithoutResult(status -> {
                    paymentService.applyPaymentResult(orderNumber, gatewayOrderId, gatewayPaymentId, finalTargetStatus, finalErrorReason);
                    event.markProcessed();
                    webhookEventRepository.save(event);
                });
            } else {
                paymentService.applyPaymentResult(orderNumber, gatewayOrderId, gatewayPaymentId, finalTargetStatus, finalErrorReason);
                event.markProcessed();
                webhookEventRepository.save(event);
            }

            log.info("Successfully recovered and processed webhook event {} for order {}", event.getEventId(), orderNumber);
            return true;
        } catch (Exception ex) {
            log.error("Failed to recover webhook event {}: {}", event.getEventId(), ex.getMessage(), ex);
            int retryDelay = calculateExponentialBackoff(event.getRetryCount() + 1);
            event.incrementRetry(retryDelay, maxRetries, ex.getMessage());
            webhookEventRepository.save(event);
            return false;
        }
    }

    private int calculateExponentialBackoff(int attempt) {
        long delay = (long) (5 * Math.pow(2, attempt - 1));
        return (int) Math.min(delay, 300L);
    }
}

