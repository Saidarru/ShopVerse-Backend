package com.shopverse.paymentservice.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.paymentservice.util.RazorpaySignatureUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

@Component
@ConditionalOnProperty(name = "app.payment.provider", havingValue = "razorpay")
public class RazorpayTestPaymentProvider implements PaymentProvider {

    private static final Logger log = LoggerFactory.getLogger(RazorpayTestPaymentProvider.class);

    private final String keyId;
    private final String keySecret;
    private final String webhookSecret;
    private final String baseUrl;
    private final RestTemplate restTemplate;

    public RazorpayTestPaymentProvider(
            @Value("${razorpay.key-id:rzp_test_placeholder}") String keyId,
            @Value("${razorpay.key-secret:test_secret_placeholder}") String keySecret,
            @Value("${razorpay.webhook-secret:test_webhook_secret_placeholder}") String webhookSecret,
            @Value("${razorpay.api.base-url:https://api.razorpay.com/v1}") String baseUrl,
            RestTemplate restTemplate) {
        this.keyId = keyId;
        this.keySecret = keySecret;
        this.webhookSecret = webhookSecret;
        this.baseUrl = baseUrl;
        this.restTemplate = restTemplate;
    }

    private HttpHeaders createAuthHeaders() {
        HttpHeaders headers = new HttpHeaders();
        headers.setBasicAuth(keyId, keySecret);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }

    public boolean isConfigured() {
        return keyId != null && !keyId.isBlank() && !"rzp_test_placeholder".equalsIgnoreCase(keyId)
                && keySecret != null && !keySecret.isBlank() && !"test_secret_placeholder".equalsIgnoreCase(keySecret);
    }

    @Override
    public PaymentSessionResult createSession(SessionCreateCommand command) {
        log.info("RazorpayTestPaymentProvider: creating order session for orderNumber={}, amount={} {}",
                command.orderNumber(), command.amount(), command.currency());

        if (!isConfigured()) {
            log.warn("RazorpayTestPaymentProvider: Razorpay credentials are not configured or using placeholders");
            return PaymentSessionResult.failure("Razorpay credentials are not configured on this instance. Set RAZORPAY_KEY_ID and RAZORPAY_KEY_SECRET.");
        }
        try {
            long amountInSubunits = command.amount().multiply(BigDecimal.valueOf(100)).longValue();
            Map<String, Object> body = new HashMap<>();
            body.put("amount", amountInSubunits);
            body.put("currency", command.currency() != null ? command.currency().toUpperCase() : "USD");
            body.put("receipt", command.orderNumber());

            Map<String, String> notes = new HashMap<>();
            notes.put("orderNumber", command.orderNumber());
            notes.put("idempotencyKey", command.idempotencyKey());
            if (command.userId() != null) {
                notes.put("userId", String.valueOf(command.userId()));
            }
            body.put("notes", notes);

            HttpEntity<Map<String, Object>> request = new HttpEntity<>(body, createAuthHeaders());
            ResponseEntity<JsonNode> response = restTemplate.postForEntity(baseUrl + "/orders", request, JsonNode.class);

            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                String gatewayOrderId = response.getBody().path("id").asText();
                LocalDateTime deadline = LocalDateTime.now().plusMinutes(5);
                log.info("Razorpay order created successfully: gatewayOrderId={}", gatewayOrderId);
                return PaymentSessionResult.success(gatewayOrderId, command.amount(), command.currency(), deadline);
            }
            return PaymentSessionResult.failure("Unexpected status from Razorpay: " + response.getStatusCode());
        } catch (Exception e) {
            log.error("Failed to create Razorpay order for orderNumber={}: {}", command.orderNumber(), e.getMessage());
            return PaymentSessionResult.failure(e.getMessage());
        }
    }

    @Override
    public boolean verifyPaymentSignature(String gatewayOrderId, String gatewayPaymentId, String signature) {
        return RazorpaySignatureUtil.verifyPaymentSignature(gatewayOrderId, gatewayPaymentId, signature, keySecret);
    }

    @Override
    public boolean verifyWebhookSignature(byte[] rawPayload, String signature) {
        return RazorpaySignatureUtil.verifyWebhookSignature(rawPayload, signature, webhookSecret);
    }

    @Override
    public PaymentStatusResult fetchPaymentStatus(String gatewayOrderId, String gatewayPaymentId) {
        try {
            if (gatewayPaymentId != null && !gatewayPaymentId.isBlank()) {
                HttpEntity<Void> request = new HttpEntity<>(createAuthHeaders());
                ResponseEntity<JsonNode> response = restTemplate.exchange(
                        baseUrl + "/payments/" + gatewayPaymentId,
                        HttpMethod.GET,
                        request,
                        JsonNode.class
                );
                if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                    JsonNode node = response.getBody();
                    String status = node.path("status").asText();
                    if ("captured".equalsIgnoreCase(status) || "authorized".equalsIgnoreCase(status)) {
                        return PaymentStatusResult.success(gatewayOrderId, gatewayPaymentId);
                    } else if ("failed".equalsIgnoreCase(status)) {
                        String errorDesc = node.path("error_description").asText("Payment failed on gateway");
                        return PaymentStatusResult.declined(gatewayOrderId, gatewayPaymentId, errorDesc);
                    } else if ("created".equalsIgnoreCase(status) || "pending".equalsIgnoreCase(status)) {
                        return PaymentStatusResult.pending(gatewayOrderId, gatewayPaymentId);
                    }
                    return PaymentStatusResult.unknown(gatewayOrderId, gatewayPaymentId, "Gateway status: " + status);
                }
            } else if (gatewayOrderId != null && !gatewayOrderId.isBlank()) {
                HttpEntity<Void> request = new HttpEntity<>(createAuthHeaders());
                ResponseEntity<JsonNode> response = restTemplate.exchange(
                        baseUrl + "/orders/" + gatewayOrderId + "/payments",
                        HttpMethod.GET,
                        request,
                        JsonNode.class
                );
                if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                    JsonNode items = response.getBody().path("items");
                    if (items.isArray() && !items.isEmpty()) {
                        for (JsonNode item : items) {
                            String itemStatus = item.path("status").asText();
                            String payId = item.path("id").asText();
                            if ("captured".equalsIgnoreCase(itemStatus) || "authorized".equalsIgnoreCase(itemStatus)) {
                                return PaymentStatusResult.success(gatewayOrderId, payId);
                            }
                        }
                    }
                    return PaymentStatusResult.pending(gatewayOrderId, null);
                }
            }
            return PaymentStatusResult.unknown(gatewayOrderId, gatewayPaymentId, "Unable to resolve status from gateway");
        } catch (Exception e) {
            log.error("Failed to fetch Razorpay payment status for orderId={}, payId={}: {}",
                    gatewayOrderId, gatewayPaymentId, e.getMessage());
            return PaymentStatusResult.unknown(gatewayOrderId, gatewayPaymentId, e.getMessage());
        }
    }

    @Override
    public PaymentProviderResult charge(ChargeCommand command) {
        log.warn("Direct charge called on RazorpayTestPaymentProvider: creating session instead for order {}", command.orderNumber());
        PaymentSessionResult session = createSession(new SessionCreateCommand(
                command.orderNumber(),
                command.amount(),
                command.currency(),
                null,
                null,
                command.orderNumber() + "-PAY"
        ));
        if (session.isSuccess()) {
            return PaymentProviderResult.unknown("Razorpay test session created with orderId=" + session.gatewayOrderId() + ". Awaiting customer payment.");
        }
        return PaymentProviderResult.declined("Failed to create Razorpay session: " + session.failureReason());
    }

    @Override
    public PaymentProviderResult refund(RefundCommand command) {
        log.info("RazorpayTestPaymentProvider: processing refund for paymentId={}, providerTxnId={}, amount={}",
                command.paymentId(), command.providerTransactionId(), command.amount());
        try {
            long amountInSubunits = command.amount().multiply(BigDecimal.valueOf(100)).longValue();
            Map<String, Object> body = new HashMap<>();
            body.put("amount", amountInSubunits);
            Map<String, String> notes = new HashMap<>();
            notes.put("reason", command.reason() != null ? command.reason() : "Customer refund request");
            notes.put("paymentId", command.paymentId());
            body.put("notes", notes);

            HttpEntity<Map<String, Object>> request = new HttpEntity<>(body, createAuthHeaders());
            String targetPayId = command.providerTransactionId();
            ResponseEntity<JsonNode> response = restTemplate.postForEntity(
                    baseUrl + "/payments/" + targetPayId + "/refund",
                    request,
                    JsonNode.class
            );
            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                String refundId = response.getBody().path("id").asText();
                return PaymentProviderResult.success(refundId);
            }
            return PaymentProviderResult.declined("Refund rejected by Razorpay: " + response.getStatusCode());
        } catch (Exception e) {
            log.error("Razorpay refund error for paymentId={}: {}", command.paymentId(), e.getMessage());
            return PaymentProviderResult.unknown("Razorpay refund error: " + e.getMessage());
        }
    }

    @Override
    public PaymentStatusResult fetchRefundStatus(String refundTransactionId, String gatewayPaymentId) {
        log.info("RazorpayTestPaymentProvider: fetching refund status for refundTxnId={}, gatewayPaymentId={}",
                refundTransactionId, gatewayPaymentId);
        try {
            if (refundTransactionId != null && !refundTransactionId.isBlank()) {
                HttpEntity<Void> request = new HttpEntity<>(createAuthHeaders());
                ResponseEntity<JsonNode> response = restTemplate.exchange(
                        baseUrl + "/refunds/" + refundTransactionId,
                        HttpMethod.GET,
                        request,
                        JsonNode.class
                );
                if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                    String status = response.getBody().path("status").asText();
                    if ("processed".equalsIgnoreCase(status)) {
                        return PaymentStatusResult.success(null, gatewayPaymentId);
                    } else if ("failed".equalsIgnoreCase(status)) {
                        String reason = response.getBody().path("error_description").asText("Refund failed on gateway");
                        return PaymentStatusResult.declined(null, gatewayPaymentId, reason);
                    } else {
                        return PaymentStatusResult.pending(null, gatewayPaymentId);
                    }
                }
            }
            if (gatewayPaymentId != null && !gatewayPaymentId.isBlank()) {
                HttpEntity<Void> request = new HttpEntity<>(createAuthHeaders());
                ResponseEntity<JsonNode> response = restTemplate.exchange(
                        baseUrl + "/payments/" + gatewayPaymentId,
                        HttpMethod.GET,
                        request,
                        JsonNode.class
                );
                if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                    String refundStatus = response.getBody().path("refund_status").asText(null);
                    long amountRefunded = response.getBody().path("amount_refunded").asLong(0);
                    if ("full".equalsIgnoreCase(refundStatus) || amountRefunded > 0) {
                        return PaymentStatusResult.success(null, gatewayPaymentId);
                    }
                }
            }
            return PaymentStatusResult.unknown(null, gatewayPaymentId, "Unable to resolve refund status from Razorpay");
        } catch (Exception e) {
            log.error("Failed to fetch Razorpay refund status for refundTxnId={}, payId={}: {}",
                    refundTransactionId, gatewayPaymentId, e.getMessage());
            return PaymentStatusResult.unknown(null, gatewayPaymentId, e.getMessage());
        }
    }
}

