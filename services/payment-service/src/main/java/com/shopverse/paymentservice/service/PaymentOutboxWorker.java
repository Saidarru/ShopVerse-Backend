package com.shopverse.paymentservice.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.paymentservice.entity.PaymentOutbox;
import com.shopverse.paymentservice.repository.PaymentOutboxRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

@Component
@ConditionalOnProperty(name = "app.payment.outbox.enabled", havingValue = "true", matchIfMissing = true)
public class PaymentOutboxWorker {

    private static final Logger log = LoggerFactory.getLogger(PaymentOutboxWorker.class);

    private final PaymentOutboxRepository outboxRepository;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;
    private final String orderServiceUrl;
    private final String internalServiceKey;

    @Autowired
    public PaymentOutboxWorker(
            PaymentOutboxRepository outboxRepository,
            RestTemplate restTemplate,
            ObjectMapper objectMapper,
            @Value("${app.services.order-service.url:http://localhost:8084}") String orderServiceUrl,
            @Value("${app.service.internal-key:}") String internalServiceKey) {
        this.outboxRepository = Objects.requireNonNull(outboxRepository, "outboxRepository is required");
        this.restTemplate = Objects.requireNonNull(restTemplate, "restTemplate is required");
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper is required");
        this.orderServiceUrl = Objects.requireNonNull(orderServiceUrl, "orderServiceUrl is required");
        this.internalServiceKey = internalServiceKey != null ? internalServiceKey : "";
    }

    @Scheduled(fixedDelayString = "${app.payment.outbox.poll-interval-ms:3000}")
    public void processOutbox() {
        processPendingBatch();
    }

    /**
     * Dispatches payment status callbacks to Order Service:
     * 1. Claims candidate records atomically (one-by-one) with a 2-minute lease window.
     * 2. Executes HTTP call outside database transaction.
     * 3. Marks SENT only upon verified 2xx acknowledgement or genuine idempotent 409 duplicate.
     */
    public int processPendingBatch() {
        LocalDateTime now = LocalDateTime.now();
        // A PROCESSING record whose lease (nextRetryAt) has expired (<= now) is considered stale and eligible for reclamation
        LocalDateTime staleThreshold = now;

        List<Long> candidateIds = outboxRepository.findReadyForDispatch(now, staleThreshold, PageRequest.of(0, 50));
        if (candidateIds.isEmpty()) {
            return 0;
        }

        log.debug("Found {} payment outbox candidates ready for dispatch", candidateIds.size());
        int dispatchedCount = 0;

        for (Long id : candidateIds) {
            // Atomic lease claim: only one worker instance can successfully claim this record
            boolean claimed = claimRecordSafely(id, now, now.plusMinutes(2));
            if (!claimed) {
                log.debug("Payment outbox id={} was claimed by another worker instance. Skipping.", id);
                continue;
            }

            PaymentOutbox outbox = outboxRepository.findById(id).orElse(null);
            if (outbox == null || !"PROCESSING".equals(outbox.getStatus())) {
                continue;
            }

            try {
                JsonNode payloadNode = objectMapper.readTree(outbox.getPayload());
                String orderNumber = payloadNode.path("orderNumber").asText(outbox.getAggregateId());

                HttpHeaders headers = new HttpHeaders();
                headers.setContentType(MediaType.APPLICATION_JSON);
                if (internalServiceKey != null && !internalServiceKey.isBlank()) {
                    headers.set("X-Internal-Service-Key", internalServiceKey);
                }
                HttpEntity<String> request = new HttpEntity<>(outbox.getPayload(), headers);

                String targetUrl = orderServiceUrl + "/api/v1/orders/" + orderNumber + "/payment-callback";
                log.info("Dispatching payment outbox id={} for orderNumber={} to {}", outbox.getId(), orderNumber, targetUrl);

                // HTTP call strictly outside database transaction
                ResponseEntity<String> response = restTemplate.postForEntity(targetUrl, request, String.class);
                if (response.getStatusCode().is2xxSuccessful()) {
                    outbox.markPublished();
                    outboxRepository.save(outbox);
                    dispatchedCount++;
                    log.info("Successfully acknowledged payment outbox id={} for orderNumber={}", outbox.getId(), orderNumber);
                }
            } catch (HttpStatusCodeException e) {
                String responseBody = e.getResponseBodyAsString();
                if (e.getStatusCode().value() == 409 && isGenuineIdempotentConflict(responseBody)) {
                    log.info("Order service acknowledged genuine idempotent duplicate (409) for outbox id={}. Marking as SENT.", outbox.getId());
                    outbox.markPublished();
                    outboxRepository.save(outbox);
                    dispatchedCount++;
                } else {
                    int backoffSeconds = calculateBackoffSeconds(outbox.getRetryCount());
                    log.warn("HTTP {} notifying order service for outbox id={}: {}. Retrying in {}s",
                            e.getStatusCode(), outbox.getId(), responseBody, backoffSeconds);
                    outbox.recordFailure("HTTP " + e.getStatusCode() + ": " + responseBody, backoffSeconds);
                    outboxRepository.save(outbox);
                }
            } catch (Exception e) {
                int backoffSeconds = calculateBackoffSeconds(outbox.getRetryCount());
                log.warn("Error notifying order service for outbox id={}: {}. Retrying in {}s",
                        outbox.getId(), e.getMessage(), backoffSeconds);
                outbox.recordFailure(e.getMessage(), backoffSeconds);
                outboxRepository.save(outbox);
            }
        }
        return dispatchedCount;
    }

    @Transactional
    public boolean claimRecordSafely(Long id, LocalDateTime now, LocalDateTime processingDeadline) {
        try {
            int rowsUpdated = outboxRepository.claimRecord(id, now, processingDeadline);
            return rowsUpdated > 0;
        } catch (Exception ex) {
            log.warn("Error claiming payment outbox id={}: {}", id, ex.getMessage());
            return false;
        }
    }

    private boolean isGenuineIdempotentConflict(String responseBody) {
        if (responseBody == null || responseBody.isBlank()) {
            return false;
        }
        String lower = responseBody.toLowerCase();
        return lower.contains("idempotency")
                || lower.contains("idempotent")
                || lower.contains("already confirmed")
                || lower.contains("already processed")
                || lower.contains("already cancelled");
    }

    public static int calculateBackoffSeconds(int retryCount) {
        return Math.min(300, (int) Math.pow(2, Math.min(retryCount, 6)) * 5);
    }
}
