package com.shopverse.orderservice.client;

import com.shopverse.orderservice.client.dto.InternalUserAddressDto;
import com.shopverse.orderservice.exception.AddressNotFoundException;
import com.shopverse.orderservice.exception.UserServiceUnavailableException;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import java.util.function.Supplier;

/**
 * Resilience4j-protected internal HTTP client for resolving saved addresses from User Service.
 * Keeps HTTP 404 out of circuit-breaker failure metrics while protecting against downstream hangs or outages.
 */
@Component
public class UserAddressClientImpl implements UserAddressClient {

    private static final Logger log = LoggerFactory.getLogger(UserAddressClientImpl.class);

    private static final String CB_NAME = "userAddressClientCB";
    private static final String BH_NAME = "userAddressClientBH";
    private static final String RETRY_NAME = "userAddressClientRetry";

    private final RestTemplate restTemplate;
    private final String userServiceUrl;
    private final String internalServiceKey;
    private final CircuitBreaker circuitBreaker;
    private final Bulkhead bulkhead;
    private final Retry retry;

    @Autowired
    public UserAddressClientImpl(
            RestTemplate restTemplate,
            @Value("${app.services.user-service.url:http://localhost:8081}") String userServiceUrl,
            @Value("${app.service.internal-key:}") String internalServiceKey,
            CircuitBreakerRegistry circuitBreakerRegistry,
            BulkheadRegistry bulkheadRegistry,
            RetryRegistry retryRegistry) {
        this.restTemplate = restTemplate;
        this.userServiceUrl = userServiceUrl.endsWith("/")
                ? userServiceUrl.substring(0, userServiceUrl.length() - 1)
                : userServiceUrl;
        this.internalServiceKey = internalServiceKey != null ? internalServiceKey : "";
        this.circuitBreaker = circuitBreakerRegistry.circuitBreaker(CB_NAME);
        this.bulkhead = bulkheadRegistry.bulkhead(BH_NAME);
        this.retry = retryRegistry.retry(RETRY_NAME);
    }

    @Override
    public InternalUserAddressDto resolveUserAddress(Long userId, Long addressId) {
        if (userId == null || addressId == null) {
            throw new IllegalArgumentException("User ID and address ID are required for address lookup");
        }

        String url = userServiceUrl + "/api/v1/internal/users/" + userId + "/addresses/" + addressId;
        HttpHeaders headers = new HttpHeaders();
        headers.setAccept(java.util.List.of(MediaType.APPLICATION_JSON));
        if (!internalServiceKey.isBlank()) {
            headers.set("X-Internal-Service-Key", internalServiceKey);
        }
        HttpEntity<Void> entity = new HttpEntity<>(headers);

        Supplier<FetchOutcome> rawSupplier = () -> {
            try {
                ResponseEntity<InternalUserAddressDto> response = restTemplate.exchange(
                        url, HttpMethod.GET, entity, InternalUserAddressDto.class);
                return new FetchOutcome(response.getBody(), false, null);
            } catch (HttpClientErrorException.NotFound notFound) {
                return new FetchOutcome(null, true, 404);
            } catch (HttpClientErrorException clientError) {
                return new FetchOutcome(null, false, clientError.getStatusCode().value());
            }
        };

        Supplier<FetchOutcome> decorated = Bulkhead.decorateSupplier(
                bulkhead,
                Retry.decorateSupplier(
                        retry,
                        CircuitBreaker.decorateSupplier(circuitBreaker, rawSupplier)
                )
        );

        FetchOutcome outcome;
        try {
            outcome = decorated.get();
        } catch (CallNotPermittedException | BulkheadFullException | ResourceAccessException | HttpServerErrorException ex) {
            log.error("User Service address lookup failed cleanly for userId={}, addressId={}: {}",
                    userId, addressId, ex.getMessage());
            throw new UserServiceUnavailableException("Unable to verify saved customer address with User Service right now", ex);
        }

        if (outcome.notFound()) {
            log.warn("Saved address not found or not owned: userId={}, addressId={}", userId, addressId);
            throw new AddressNotFoundException(addressId, "Saved address not found with ID: " + addressId);
        }
        if (outcome.clientStatus() != null) {
            log.error("Internal address lookup rejected with HTTP {} for userId={}, addressId={}",
                    outcome.clientStatus(), userId, addressId);
            throw new UserServiceUnavailableException("Internal address lookup failed with HTTP " + outcome.clientStatus());
        }

        InternalUserAddressDto dto = outcome.address();
        if (dto == null
                || !addressId.equals(dto.id())
                || !userId.equals(dto.userId())
                || dto.formattedAddress() == null
                || dto.formattedAddress().isBlank()) {
            log.error("Received invalid address resolution payload from User Service for userId={}, addressId={}",
                    userId, addressId);
            throw new UserServiceUnavailableException("Received invalid address resolution response from User Service");
        }

        log.debug("Resolved saved address cleanly: userId={}, addressId={}", userId, addressId);
        return dto;
    }

    private record FetchOutcome(InternalUserAddressDto address, boolean notFound, Integer clientStatus) {
    }
}
