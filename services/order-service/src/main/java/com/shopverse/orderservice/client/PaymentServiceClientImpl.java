package com.shopverse.orderservice.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.orderservice.client.dto.InternalRefundRequestDto;
import com.shopverse.orderservice.client.dto.PaymentRequestDto;
import com.shopverse.orderservice.client.dto.PaymentResponseDto;
import com.shopverse.orderservice.config.resilience.ResilienceConfig;
import com.shopverse.orderservice.exception.PaymentNetworkException;
import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.bulkhead.BulkheadFullException;
import io.github.resilience4j.bulkhead.BulkheadRegistry;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import java.util.Optional;
import java.util.function.Supplier;

@Component
public class PaymentServiceClientImpl implements PaymentServiceClient {

    private static final Logger log = LoggerFactory.getLogger(PaymentServiceClientImpl.class);

    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;
    private final String paymentServiceUrl;
    private final String internalServiceKey;
    private final CircuitBreaker circuitBreaker;
    private final Bulkhead bulkhead;
    private final Retry paymentGetRetry;

    public PaymentServiceClientImpl(
            RestTemplate restTemplate,
            ObjectMapper objectMapper,
            String paymentServiceUrl,
            CircuitBreakerRegistry circuitBreakerRegistry,
            BulkheadRegistry bulkheadRegistry,
            RetryRegistry retryRegistry) {
        this(restTemplate, objectMapper, paymentServiceUrl, "",
                circuitBreakerRegistry, bulkheadRegistry, retryRegistry);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public PaymentServiceClientImpl(
            RestTemplate restTemplate,
            ObjectMapper objectMapper,
            @Value("${app.services.payment-service.url:http://localhost:8086}") String paymentServiceUrl,
            @Value("${app.service.internal-key:}") String internalServiceKey,
            CircuitBreakerRegistry circuitBreakerRegistry,
            BulkheadRegistry bulkheadRegistry,
            RetryRegistry retryRegistry) {

        this.restTemplate = restTemplate;
        this.objectMapper = objectMapper;
        this.paymentServiceUrl = paymentServiceUrl.endsWith("/")
                ? paymentServiceUrl.substring(0, paymentServiceUrl.length() - 1)
                : paymentServiceUrl;
        this.internalServiceKey = internalServiceKey;
        this.circuitBreaker = circuitBreakerRegistry.circuitBreaker(ResilienceConfig.PAYMENT_SERVICE_CB);

        this.bulkhead = bulkheadRegistry.bulkhead(ResilienceConfig.PAYMENT_SERVICE_BH);
        this.paymentGetRetry = retryRegistry.retry(ResilienceConfig.PAYMENT_GET_RETRY);
    }

    @Override
    public PaymentResponseDto processPayment(String idempotencyKey, PaymentRequestDto request, String bearerToken) {
        String url = paymentServiceUrl + "/api/v1/payments";
        log.info("Calling Payment Service: orderNumber={}, amount={} {}, idempotencyKey={}",
                request.orderNumber(), request.amount(), request.currency(), idempotencyKey);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("Idempotency-Key", idempotencyKey);

        String token = bearerToken;
        if ((token == null || token.isBlank())) {
            org.springframework.security.core.Authentication auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
            if (auth instanceof org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken jwtAuth) {
                token = jwtAuth.getToken().getTokenValue();
            }
        }
        if (token != null && !token.isBlank()) {
            headers.setBearerAuth(token.startsWith("Bearer ") ? token.substring(7) : token);
        }

        HttpEntity<PaymentRequestDto> entity = new HttpEntity<>(request, headers);

        Supplier<PaymentResponseDto> rawSupplier = () -> {
            ResponseEntity<PaymentResponseDto> response = restTemplate.postForEntity(url, entity, PaymentResponseDto.class);
            return response.getBody();
        };

        // Composition: CircuitBreaker(Bulkhead(Supplier)) - Payment capture is NEVER automatically retried!
        Supplier<PaymentResponseDto> decoratedSupplier = CircuitBreaker.decorateSupplier(circuitBreaker,
                Bulkhead.decorateSupplier(bulkhead, rawSupplier));

        try {
            return decoratedSupplier.get();
        } catch (BulkheadFullException ex) {
            log.warn("Bulkhead capacity exceeded for Payment Service, cannot process payment for order {}: {}",
                    request.orderNumber(), ex.getMessage());
            // Circuit-breaker-open and bulkhead-rejection MUST NOT mark payment as DECLINED! Status remains UNKNOWN.
            return new PaymentResponseDto(
                    null, request.orderNumber(), request.userId(), request.amount(),
                    request.currency(), "UNKNOWN", request.paymentMethod(), null,
                    "Payment Service client capacity exceeded (bulkhead full). Payment status is UNKNOWN."
            );
        } catch (CallNotPermittedException ex) {
            log.warn("CircuitBreaker open for Payment Service, rejecting payment call for order {}: {}",
                    request.orderNumber(), ex.getMessage());
            // Circuit-breaker-open and bulkhead-rejection MUST NOT mark payment as DECLINED! Status remains UNKNOWN.
            return new PaymentResponseDto(
                    null, request.orderNumber(), request.userId(), request.amount(),
                    request.currency(), "UNKNOWN", request.paymentMethod(), null,
                    "Payment Service is currently unavailable (circuit open). Payment status is UNKNOWN."
            );
        } catch (HttpClientErrorException ex) {
            if (ex.getStatusCode() == HttpStatus.PAYMENT_REQUIRED) {
                log.warn("Payment declined for order {}: {}", request.orderNumber(), ex.getResponseBodyAsString());
                try {
                    return objectMapper.readValue(ex.getResponseBodyAsString(), PaymentResponseDto.class);
                } catch (Exception parseEx) {
                    return new PaymentResponseDto(
                            null, request.orderNumber(), request.userId(), request.amount(),
                            request.currency(), "DECLINED", request.paymentMethod(), null, "Payment declined by provider"
                    );
                }
            } else if (ex.getStatusCode() == HttpStatus.CONFLICT) {
                log.warn("Payment conflict for key {} / order {}: {}", idempotencyKey, request.orderNumber(), ex.getMessage());
                return getPaymentByOrderNumber(request.orderNumber(), bearerToken)
                        .orElseGet(() -> new PaymentResponseDto(
                                null, request.orderNumber(), request.userId(), request.amount(),
                                request.currency(), "UNKNOWN", request.paymentMethod(), null, "Conflict: " + ex.getMessage()
                        ));
            } else {
                log.error("Payment Service returned client error {} for order {}: {}", ex.getStatusCode(), request.orderNumber(), ex.getMessage());
                return new PaymentResponseDto(
                        null, request.orderNumber(), request.userId(), request.amount(),
                        request.currency(), "UNKNOWN", request.paymentMethod(), null, "Client error: " + ex.getMessage()
                );
            }
        } catch (ResourceAccessException ex) {
            log.error("Network timeout or connection refused from Payment Service at {}: {}", url, ex.getMessage());
            // Do NOT treat timeout as definitive decline! Return UNKNOWN.
            return new PaymentResponseDto(
                    null, request.orderNumber(), request.userId(), request.amount(),
                    request.currency(), "UNKNOWN", request.paymentMethod(), null,
                    "Payment Service network timeout or connection refused: " + ex.getMessage()
            );
        } catch (HttpServerErrorException ex) {
            log.error("Payment Service returned 5xx server error for order {}: {}", request.orderNumber(), ex.getMessage());
            return new PaymentResponseDto(
                    null, request.orderNumber(), request.userId(), request.amount(),
                    request.currency(), "UNKNOWN", request.paymentMethod(), null,
                    "Payment Service 5xx error: " + ex.getMessage()
            );
        } catch (Exception ex) {
            log.error("Unexpected error contacting Payment Service for order {}: {}", request.orderNumber(), ex.getMessage(), ex);
            return new PaymentResponseDto(
                    null, request.orderNumber(), request.userId(), request.amount(),
                    request.currency(), "UNKNOWN", request.paymentMethod(), null,
                    "Unexpected payment error: " + ex.getMessage()
            );
        }
    }

    @Override
    public Optional<PaymentResponseDto> getPaymentByOrderNumber(String orderNumber, String bearerToken) {
        String url = paymentServiceUrl + "/api/v1/payments/order/" + orderNumber;
        log.info("Querying Payment Service for orderNumber={}", orderNumber);

        HttpHeaders headers = new HttpHeaders();
        String token = bearerToken;
        if ((token == null || token.isBlank())) {
            org.springframework.security.core.Authentication auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
            if (auth instanceof org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken jwtAuth) {
                token = jwtAuth.getToken().getTokenValue();
            }
        }
        if (token != null && !token.isBlank()) {
            headers.setBearerAuth(token.startsWith("Bearer ") ? token.substring(7) : token);
        }
        HttpEntity<Void> entity = new HttpEntity<>(headers);

        Supplier<Optional<PaymentResponseDto>> rawSupplier = () -> {
            ResponseEntity<PaymentResponseDto> response = restTemplate.exchange(url, HttpMethod.GET, entity, PaymentResponseDto.class);
            return Optional.ofNullable(response.getBody());
        };

        // Composition: Retry(CircuitBreaker(Bulkhead(Supplier))) - Read-only GET safely retries transient connection errors
        Supplier<Optional<PaymentResponseDto>> decoratedSupplier = Retry.decorateSupplier(paymentGetRetry,
                CircuitBreaker.decorateSupplier(circuitBreaker,
                        Bulkhead.decorateSupplier(bulkhead, rawSupplier)));

        try {
            return decoratedSupplier.get();
        } catch (HttpClientErrorException.NotFound ex) {
            log.info("Payment record for order {} not found in Payment Service", orderNumber);
            return Optional.empty();
        } catch (BulkheadFullException | CallNotPermittedException ex) {
            log.warn("Resilience rejected payment query for order {}: {}", orderNumber, ex.getMessage());
            throw new PaymentNetworkException("Payment Service unavailable: " + ex.getMessage(), ex);
        } catch (ResourceAccessException | HttpServerErrorException ex) {
            log.warn("Payment Service unavailable during lookup for order {}: {}", orderNumber, ex.getMessage());
            throw new PaymentNetworkException("Payment Service is unavailable: " + ex.getMessage(), ex);
        } catch (Exception ex) {
            log.error("Unexpected error querying payment for order {}: {}", orderNumber, ex.getMessage(), ex);
            throw new PaymentNetworkException("Error contacting Payment Service: " + ex.getMessage(), ex);
        }
    }

    @Override
    public PaymentResponseDto refundPayment(String paymentId, java.math.BigDecimal amount, String reason, String bearerToken) {
        String token = bearerToken;
        if (token == null || token.isBlank()) {
            org.springframework.security.core.Authentication auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
            if (auth instanceof org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken jwtAuth) {
                token = jwtAuth.getToken().getTokenValue();
            }
        }

        // If bearer token is present, use the administrative refund endpoint
        if (token != null && !token.isBlank()) {
            String url = paymentServiceUrl + "/api/v1/payments/" + paymentId + "/refund";
            log.info("Requesting administrative refund for paymentId={}, amount={}", paymentId, amount);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.set("Idempotency-Key", "REFUND-CLIENT-" + paymentId);
            headers.setBearerAuth(token.startsWith("Bearer ") ? token.substring(7) : token);

            java.util.Map<String, Object> body = new java.util.HashMap<>();
            body.put("amount", amount);
            body.put("reason", reason != null ? reason : "Order cancelled or expired");
            HttpEntity<java.util.Map<String, Object>> entity = new HttpEntity<>(body, headers);

            Supplier<PaymentResponseDto> rawSupplier = () -> {
                ResponseEntity<PaymentResponseDto> response = restTemplate.postForEntity(url, entity, PaymentResponseDto.class);
                return response.getBody();
            };

            Supplier<PaymentResponseDto> decoratedSupplier = CircuitBreaker.decorateSupplier(circuitBreaker,
                    Bulkhead.decorateSupplier(bulkhead, rawSupplier));

            try {
                return decoratedSupplier.get();
            } catch (Exception ex) {
                log.error("Failed to execute admin refund for paymentId {}: {}", paymentId, ex.getMessage(), ex);
                return new PaymentResponseDto(paymentId, null, null, amount, "USD", "REFUND_FAILED", null, null, ex.getMessage());
            }
        }

        // Without bearer token, route securely to internal refund endpoint
        String fallbackKey = "REFUND-FALLBACK-" + paymentId;
        return executeInternalRefund(paymentId, fallbackKey, "", amount, "USD", reason);
    }

    @Override
    public PaymentResponseDto executeInternalRefund(
            String paymentId,
            String refundIdempotencyKey,
            String orderNumber,
            java.math.BigDecimal amount,
            String currency,
            String reason) {

        String url = paymentServiceUrl + "/api/v1/internal/payments/" + paymentId + "/refund";
        log.info("Calling internal refund: paymentId={}, orderNumber={}, amount={}, idempotencyKey={}",
                paymentId, orderNumber, amount, refundIdempotencyKey);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-Internal-Service-Key", internalServiceKey);
        headers.set("Idempotency-Key", refundIdempotencyKey);

        InternalRefundRequestDto body = new InternalRefundRequestDto(
                orderNumber,
                amount,
                currency != null ? currency : "USD",
                reason != null ? reason : "Internal refund request"
        );
        HttpEntity<InternalRefundRequestDto> entity = new HttpEntity<>(body, headers);

        Supplier<PaymentResponseDto> rawSupplier = () -> {
            ResponseEntity<PaymentResponseDto> response = restTemplate.postForEntity(url, entity, PaymentResponseDto.class);
            return response.getBody();
        };

        // Resilience composition: CircuitBreaker(Bulkhead(Supplier)) - retries are handled durably by the RefundOutboxWorker
        Supplier<PaymentResponseDto> decoratedSupplier = CircuitBreaker.decorateSupplier(circuitBreaker,
                Bulkhead.decorateSupplier(bulkhead, rawSupplier));

        try {
            return decoratedSupplier.get();
        } catch (BulkheadFullException | CallNotPermittedException ex) {
            log.warn("Resilience rejected internal refund for payment {}: {}", paymentId, ex.getMessage());
            return new PaymentResponseDto(
                    paymentId, orderNumber, null, amount, currency != null ? currency : "USD",
                    "UNKNOWN", null, null, "Resilience rejected: " + ex.getMessage()
            );
        } catch (HttpClientErrorException ex) {
            log.error("Payment Service returned client error {} during refund for payment {}: {}",
                    ex.getStatusCode(), paymentId, ex.getResponseBodyAsString());
            return new PaymentResponseDto(
                    paymentId, orderNumber, null, amount, currency != null ? currency : "USD",
                    "REFUND_FAILED", null, null, ex.getMessage()
            );
        } catch (ResourceAccessException | HttpServerErrorException ex) {
            log.error("Network or server error during refund for payment {}: {}", paymentId, ex.getMessage());
            return new PaymentResponseDto(
                    paymentId, orderNumber, null, amount, currency != null ? currency : "USD",
                    "UNKNOWN", null, null, "Payment Service unavailable: " + ex.getMessage()
            );
        } catch (Exception ex) {
            log.error("Unexpected error during refund for payment {}: {}", paymentId, ex.getMessage(), ex);
            return new PaymentResponseDto(
                    paymentId, orderNumber, null, amount, currency != null ? currency : "USD",
                    "UNKNOWN", null, null, ex.getMessage()
            );
        }
    }
}
