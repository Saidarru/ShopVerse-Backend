package com.shopverse.orderservice.client;

import com.shopverse.orderservice.client.dto.ReservationReleaseRequest;
import com.shopverse.orderservice.client.dto.ReservationRequest;
import com.shopverse.orderservice.client.dto.ReservationResponse;
import com.shopverse.orderservice.config.resilience.ResilienceConfig;
import com.shopverse.orderservice.exception.InventoryAllocationException;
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
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import java.util.Optional;
import java.util.function.Supplier;

@Component
public class ProductInventoryClientImpl implements ProductInventoryClient {

    private static final Logger log = LoggerFactory.getLogger(ProductInventoryClientImpl.class);

    private final RestTemplate restTemplate;
    private final String productServiceUrl;
    private final String internalServiceKey;
    private final CircuitBreaker circuitBreaker;
    private final Bulkhead bulkhead;
    private final Retry confirmRetry;
    private final Retry releaseRetry;

    public ProductInventoryClientImpl(
            RestTemplate restTemplate,
            @Value("${app.services.product-service.url:http://localhost:8082}") String productServiceUrl,
            CircuitBreakerRegistry circuitBreakerRegistry,
            BulkheadRegistry bulkheadRegistry,
            RetryRegistry retryRegistry) {
        this(restTemplate, productServiceUrl, "", circuitBreakerRegistry, bulkheadRegistry, retryRegistry);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public ProductInventoryClientImpl(
            RestTemplate restTemplate,
            @Value("${app.services.product-service.url:http://localhost:8082}") String productServiceUrl,
            @Value("${app.service.internal-key:}") String internalServiceKey,
            CircuitBreakerRegistry circuitBreakerRegistry,
            BulkheadRegistry bulkheadRegistry,
            RetryRegistry retryRegistry) {
        this.restTemplate = restTemplate;
        this.productServiceUrl = productServiceUrl.endsWith("/")
                ? productServiceUrl.substring(0, productServiceUrl.length() - 1)
                : productServiceUrl;
        this.internalServiceKey = internalServiceKey;
        this.circuitBreaker = circuitBreakerRegistry.circuitBreaker(ResilienceConfig.PRODUCT_INVENTORY_CB);
        this.bulkhead = bulkheadRegistry.bulkhead(ResilienceConfig.PRODUCT_INVENTORY_BH);
        this.confirmRetry = retryRegistry.retry(ResilienceConfig.INVENTORY_CONFIRM_RETRY);
        this.releaseRetry = retryRegistry.retry(ResilienceConfig.INVENTORY_RELEASE_RETRY);
    }

    @Override
    public ReservationResponse reserve(ReservationRequest request) {
        String url = productServiceUrl + "/api/v1/inventory/reserve";
        log.info("Requesting inventory reservation: reservationId={}, productId={}, quantity={}",
                request.reservationId(), request.productId(), request.quantity());

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (internalServiceKey != null && !internalServiceKey.isBlank()) {
            headers.set("X-Internal-Service-Key", internalServiceKey);
        }
        HttpEntity<ReservationRequest> entity = new HttpEntity<>(request, headers);

        Supplier<ReservationResponse> rawSupplier = () -> {
            ResponseEntity<ReservationResponse> response = restTemplate.postForEntity(url, entity, ReservationResponse.class);
            return response.getBody();
        };

        // Composition: CircuitBreaker(Bulkhead(Supplier)) - Inventory reserve is NEVER automatically retried!
        Supplier<ReservationResponse> decoratedSupplier = CircuitBreaker.decorateSupplier(circuitBreaker,
                Bulkhead.decorateSupplier(bulkhead, rawSupplier));

        try {
            return decoratedSupplier.get();
        } catch (BulkheadFullException ex) {
            log.warn("Bulkhead rejected inventory reservation for productId {}: {}", request.productId(), ex.getMessage());
            throw new InventoryAllocationException(request.productId(),
                    "Product inventory service capacity exceeded. Please try again later.");
        } catch (CallNotPermittedException ex) {
            log.warn("CircuitBreaker open for product inventory, rejecting reservation for productId {}: {}", request.productId(), ex.getMessage());
            throw new InventoryAllocationException(request.productId(),
                    "Product inventory service is currently unavailable (circuit open). Please try again later.");
        } catch (HttpStatusCodeException ex) {
            log.warn("Inventory reservation failed with status {}: {}", ex.getStatusCode(), ex.getResponseBodyAsString());
            if (ex.getStatusCode() == HttpStatus.CONFLICT || ex.getStatusCode() == HttpStatus.BAD_REQUEST || ex.getStatusCode() == HttpStatus.NOT_FOUND) {
                // Retired: throw new InventoryAllocationException(request.productId(), ex.getResponseBodyAsString()); which leaked raw JSON body
                // Replacement below: parse RFC 7807 problem detail and extract clean message, availableStock, and requestedQuantity
                String body = ex.getResponseBodyAsString();
                String cleanDetail = null;
                Integer availableStock = null;
                Integer requestedQuantity = null;
                try {
                    com.fasterxml.jackson.databind.JsonNode node = new com.fasterxml.jackson.databind.ObjectMapper().readTree(body);
                    if (node.hasNonNull("detail")) {
                        cleanDetail = node.get("detail").asText();
                    }
                    if (node.hasNonNull("availableStock")) {
                        availableStock = node.get("availableStock").asInt();
                    }
                    if (node.hasNonNull("requestedQuantity")) {
                        requestedQuantity = node.get("requestedQuantity").asInt();
                    }
                } catch (Exception parseEx) {
                    cleanDetail = body;
                }
                if (cleanDetail == null || cleanDetail.isBlank()) {
                    cleanDetail = "Insufficient stock available for product ID " + request.productId() + ". Please update your cart.";
                }
                throw new InventoryAllocationException(request.productId(), body, cleanDetail, availableStock, requestedQuantity);
            }
            throw new InventoryAllocationException(request.productId(), "Product Service error: " + ex.getMessage());
        } catch (ResourceAccessException ex) {
            log.error("Network or timeout error contacting Product Service at {}: {}", url, ex.getMessage());
            throw new InventoryAllocationException(request.productId(), "Product Service unreachable or timed out: " + ex.getMessage());
        } catch (InventoryAllocationException ex) {
            throw ex;
        } catch (Exception ex) {
            log.error("Unexpected error contacting Product Service: {}", ex.getMessage(), ex);
            throw new InventoryAllocationException(request.productId(), "Unexpected inventory error: " + ex.getMessage());
        }
    }

    @Override
    public ReservationResponse confirm(String reservationId) {
        String url = productServiceUrl + "/api/v1/inventory/" + reservationId + "/confirm";
        log.info("Confirming inventory reservation: reservationId={}", reservationId);

        HttpHeaders headers = new HttpHeaders();
        if (internalServiceKey != null && !internalServiceKey.isBlank()) {
            headers.set("X-Internal-Service-Key", internalServiceKey);
        }
        HttpEntity<Void> entity = new HttpEntity<>(headers);

        Supplier<ReservationResponse> rawSupplier = () -> {
            ResponseEntity<ReservationResponse> response = restTemplate.postForEntity(url, entity, ReservationResponse.class);
            return response.getBody();
        };

        // Composition: Retry(CircuitBreaker(Bulkhead(Supplier))) - Idempotent confirm safely retries transient connection errors
        Supplier<ReservationResponse> decoratedSupplier = Retry.decorateSupplier(confirmRetry,
                CircuitBreaker.decorateSupplier(circuitBreaker,
                        Bulkhead.decorateSupplier(bulkhead, rawSupplier)));

        try {
            return decoratedSupplier.get();
        } catch (BulkheadFullException ex) {
            log.warn("Bulkhead rejected reservation confirmation for {}: {}", reservationId, ex.getMessage());
            throw new InventoryAllocationException("Failed to confirm reservation " + reservationId + ": Bulkhead capacity exceeded");
        } catch (CallNotPermittedException ex) {
            log.warn("CircuitBreaker open, rejecting reservation confirmation for {}: {}", reservationId, ex.getMessage());
            throw new InventoryAllocationException("Failed to confirm reservation " + reservationId + ": Circuit breaker open");
        } catch (HttpStatusCodeException ex) {
            log.error("Failed to confirm reservation {}: status={}, body={}", reservationId, ex.getStatusCode(), ex.getResponseBodyAsString());
            throw new InventoryAllocationException("Failed to confirm reservation " + reservationId + ": " + ex.getMessage());
        } catch (Exception ex) {
            log.error("Failed to confirm reservation {}: {}", reservationId, ex.getMessage(), ex);
            throw new InventoryAllocationException("Failed to confirm reservation " + reservationId + ": " + ex.getMessage());
        }
    }

    @Override
    public ReservationResponse release(String reservationId, String reason) {
        String url = productServiceUrl + "/api/v1/inventory/" + reservationId + "/release";
        log.info("Releasing inventory reservation: reservationId={}, reason={}", reservationId, reason);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (internalServiceKey != null && !internalServiceKey.isBlank()) {
            headers.set("X-Internal-Service-Key", internalServiceKey);
        }
        HttpEntity<ReservationReleaseRequest> entity = new HttpEntity<>(new ReservationReleaseRequest(reason), headers);

        Supplier<ReservationResponse> rawSupplier = () -> {
            ResponseEntity<ReservationResponse> response = restTemplate.postForEntity(url, entity, ReservationResponse.class);
            return response.getBody();
        };

        // Composition: Retry(CircuitBreaker(Bulkhead(Supplier))) - Idempotent release safely retries transient connection errors
        Supplier<ReservationResponse> decoratedSupplier = Retry.decorateSupplier(releaseRetry,
                CircuitBreaker.decorateSupplier(circuitBreaker,
                        Bulkhead.decorateSupplier(bulkhead, rawSupplier)));

        try {
            return decoratedSupplier.get();
        } catch (BulkheadFullException | CallNotPermittedException ex) {
            log.warn("Resilience rejected reservation release for {}: {}", reservationId, ex.getMessage());
            return null;
        } catch (HttpStatusCodeException ex) {
            log.error("Failed to release reservation {}: status={}, body={}", reservationId, ex.getStatusCode(), ex.getResponseBodyAsString());
            return null;
        } catch (Exception ex) {
            log.error("Failed to release reservation {}: {}", reservationId, ex.getMessage(), ex);
            return null;
        }
    }

    @Override
    public Optional<ReservationResponse> getReservation(String reservationId) {
        String url = productServiceUrl + "/api/v1/inventory/" + reservationId;

        HttpHeaders headers = new HttpHeaders();
        if (internalServiceKey != null && !internalServiceKey.isBlank()) {
            headers.set("X-Internal-Service-Key", internalServiceKey);
        }
        HttpEntity<Void> entity = new HttpEntity<>(headers);

        Supplier<ReservationResponse> rawSupplier = () -> {
            ResponseEntity<ReservationResponse> response = restTemplate.exchange(url, org.springframework.http.HttpMethod.GET, entity, ReservationResponse.class);
            return response.getBody();
        };

        Supplier<ReservationResponse> decoratedSupplier = CircuitBreaker.decorateSupplier(circuitBreaker,
                Bulkhead.decorateSupplier(bulkhead, rawSupplier));

        try {
            return Optional.ofNullable(decoratedSupplier.get());
        } catch (HttpClientErrorException.NotFound ex) {
            return Optional.empty();
        } catch (Exception ex) {
            log.warn("Error fetching reservation {}: {}", reservationId, ex.getMessage());
            return Optional.empty();
        }
    }
}
