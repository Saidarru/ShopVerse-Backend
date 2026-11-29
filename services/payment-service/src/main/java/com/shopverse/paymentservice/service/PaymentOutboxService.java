package com.shopverse.paymentservice.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.paymentservice.entity.PaymentOutbox;
import com.shopverse.paymentservice.entity.PaymentStatus;
import com.shopverse.paymentservice.repository.PaymentOutboxRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.Map;

@Service
public class PaymentOutboxService {

    private static final Logger log = LoggerFactory.getLogger(PaymentOutboxService.class);

    private final PaymentOutboxRepository outboxRepository;
    private final ObjectMapper objectMapper;

    public PaymentOutboxService(PaymentOutboxRepository outboxRepository, ObjectMapper objectMapper) {
        this.outboxRepository = outboxRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void scheduleNotification(String orderNumber, PaymentStatus status, String paymentId, String gatewayPaymentId, String failureReason, java.math.BigDecimal amount, String currency) {
        try {
            Map<String, Object> payload = new HashMap<>();
            payload.put("orderNumber", orderNumber);
            payload.put("paymentId", paymentId);
            payload.put("status", status.name());
            payload.put("gatewayPaymentId", gatewayPaymentId);
            payload.put("failureReason", failureReason);
            if (amount != null) {
                payload.put("amount", amount);
            }
            if (currency != null) {
                payload.put("currency", currency);
            }

            String payloadJson = objectMapper.writeValueAsString(payload);
            PaymentOutbox outbox = PaymentOutbox.create(orderNumber, "PAYMENT_RESULT", payloadJson);
            outboxRepository.save(outbox);
            log.info("Scheduled transactional payment notification outbox for orderNumber={}, status={}, amount={} {}",
                    orderNumber, status, amount, currency);
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize payment notification outbox payload for orderNumber={}: {}", orderNumber, e.getMessage());
            throw new IllegalStateException("Failed to serialize payment outbox payload", e);
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void scheduleNotification(String orderNumber, PaymentStatus status, String paymentId, String gatewayPaymentId, String failureReason) {
        scheduleNotification(orderNumber, status, paymentId, gatewayPaymentId, failureReason, null, null);
    }
}

