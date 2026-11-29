package com.shopverse.cartservice.client;

import com.shopverse.cartservice.client.dto.CreateOrderDto;
import com.shopverse.cartservice.client.dto.OrderResponseDto;
import com.shopverse.cartservice.config.resilience.ResilienceConfig;
import com.shopverse.cartservice.exception.OrderServiceException;
import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.bulkhead.BulkheadFullException;
import io.github.resilience4j.bulkhead.BulkheadRegistry;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import java.util.function.Supplier;

@Component
public class OrderClientImpl implements OrderClient {

    private static final Logger log = LoggerFactory.getLogger(OrderClientImpl.class);

    private final RestTemplate restTemplate;
    private final String orderServiceUrl;
    private final CircuitBreaker circuitBreaker;
    private final Bulkhead bulkhead;

    public OrderClientImpl(
            RestTemplate restTemplate,
            @Value("${app.services.order-service.url:http://localhost:8084}") String orderServiceUrl,
            CircuitBreakerRegistry circuitBreakerRegistry,
            BulkheadRegistry bulkheadRegistry) {
        this.restTemplate = restTemplate;
        this.orderServiceUrl = orderServiceUrl.endsWith("/")
                ? orderServiceUrl.substring(0, orderServiceUrl.length() - 1)
                : orderServiceUrl;
        this.circuitBreaker = circuitBreakerRegistry.circuitBreaker(ResilienceConfig.ORDER_SERVICE_CB);
        this.bulkhead = bulkheadRegistry.bulkhead(ResilienceConfig.ORDER_SERVICE_BH);
    }

    @Override
    public OrderResponseDto createOrder(CreateOrderDto request, String idempotencyKey, String jwtToken) {
        String url = orderServiceUrl + "/api/v1/orders";
        log.info("Forwarding checkout order creation to Order Service: url={}, idempotencyKey={}, itemsCount={}",
                url, idempotencyKey, request.items().size());

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            headers.set("Idempotency-Key", idempotencyKey);
        }
        if (jwtToken != null && !jwtToken.isBlank()) {
            String tokenValue = jwtToken.startsWith("Bearer ") ? jwtToken : "Bearer " + jwtToken;
            headers.set(HttpHeaders.AUTHORIZATION, tokenValue);
        }

        HttpEntity<CreateOrderDto> entity = new HttpEntity<>(request, headers);

        Supplier<OrderResponseDto> rawSupplier = () -> {
            ResponseEntity<OrderResponseDto> response = restTemplate.postForEntity(url, entity, OrderResponseDto.class);
            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                log.info("Order successfully created in Order Service: orderNumber={}", response.getBody().orderNumber());
                return response.getBody();
            }
            throw new OrderServiceException(response.getStatusCode(), "Order Service returned unexpected response");
        };

        // Composition order: CircuitBreaker(Bulkhead(Supplier)) - Order creation is NOT automatically retried.
        Supplier<OrderResponseDto> decoratedSupplier = CircuitBreaker.decorateSupplier(circuitBreaker,
                Bulkhead.decorateSupplier(bulkhead, rawSupplier));

        try {
            return decoratedSupplier.get();
        } catch (BulkheadFullException ex) {
            log.warn("Bulkhead rejected call to Order Service: {}", ex.getMessage());
            throw new OrderServiceException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Order Service client capacity exceeded. Please try again later.");
        } catch (CallNotPermittedException ex) {
            log.warn("CircuitBreaker open for Order Service, rejecting call: {}", ex.getMessage());
            throw new OrderServiceException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Order Service is currently unavailable. Please try again later.");
        } catch (HttpStatusCodeException ex) {
            log.warn("Order Service rejected order creation with status {}: {}",
                    ex.getStatusCode(), ex.getResponseBodyAsString());
            throw new OrderServiceException(ex.getStatusCode(), ex.getResponseBodyAsString());
        } catch (ResourceAccessException ex) {
            log.error("Order Service unreachable or timed out during order creation at {}: {}", url, ex.getMessage());
            throw new OrderServiceException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Order Service is temporarily unavailable or request timed out: " + ex.getMessage());
        } catch (OrderServiceException ex) {
            throw ex;
        } catch (Exception ex) {
            log.error("Unexpected error contacting Order Service at {}: {}", url, ex.getMessage(), ex);
            throw new OrderServiceException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unexpected error during checkout coordination: " + ex.getMessage());
        }
    }
}
