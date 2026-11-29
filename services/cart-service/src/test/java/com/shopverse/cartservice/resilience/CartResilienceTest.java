package com.shopverse.cartservice.resilience;

import com.shopverse.cartservice.client.OrderClientImpl;
import com.shopverse.cartservice.client.ProductClientImpl;
import com.shopverse.cartservice.client.dto.BatchProductItemDto;
import com.shopverse.cartservice.client.dto.BatchProductRequestDto;
import com.shopverse.cartservice.client.dto.BatchProductResponseDto;
import com.shopverse.cartservice.client.dto.CreateOrderDto;
import com.shopverse.cartservice.client.dto.OrderResponseDto;
import com.shopverse.cartservice.client.dto.ProductDto;
import com.shopverse.cartservice.config.resilience.ResilienceConfig;
import com.shopverse.cartservice.exception.OrderServiceException;
import com.shopverse.cartservice.exception.ProductNotFoundException;
import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.bulkhead.BulkheadRegistry;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.net.ConnectException;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CartResilienceTest {

    @Mock
    private RestTemplate restTemplate;

    private CircuitBreakerRegistry circuitBreakerRegistry;
    private BulkheadRegistry bulkheadRegistry;
    private RetryRegistry retryRegistry;

    private ProductClientImpl productClient;
    private OrderClientImpl orderClient;

    private CircuitBreaker productCb;
    private Bulkhead productBh;
    private Retry productRetry;
    private CircuitBreaker orderCb;
    private Bulkhead orderBh;

    private ProductDto sampleProduct(Long id, String name) {
        return new ProductDto(
                id,
                name,
                "Description for " + name,
                "SKU-" + id,
                new BigDecimal("99.99"),
                50,
                "ELECTRONICS",
                "ACTIVE",
                "admin",
                LocalDateTime.now(),
                LocalDateTime.now()
        );
    }

    @BeforeEach
    void setUp() {
        ResilienceConfig config = new ResilienceConfig();
        circuitBreakerRegistry = config.circuitBreakerRegistry();
        bulkheadRegistry = config.bulkheadRegistry();
        retryRegistry = config.retryRegistry();

        productCb = circuitBreakerRegistry.circuitBreaker(ResilienceConfig.PRODUCT_SERVICE_CB);
        productBh = bulkheadRegistry.bulkhead(ResilienceConfig.PRODUCT_SERVICE_BH);
        productRetry = retryRegistry.retry(ResilienceConfig.PRODUCT_GET_RETRY);

        orderCb = circuitBreakerRegistry.circuitBreaker(ResilienceConfig.ORDER_SERVICE_CB);
        orderBh = bulkheadRegistry.bulkhead(ResilienceConfig.ORDER_SERVICE_BH);

        productClient = new ProductClientImpl(
                restTemplate,
                "http://localhost:8082",
                circuitBreakerRegistry,
                bulkheadRegistry,
                retryRegistry
        );

        orderClient = new OrderClientImpl(
                restTemplate,
                "http://localhost:8084",
                circuitBreakerRegistry,
                bulkheadRegistry
        );
    }

    @Test
    @DisplayName("Scenario 1: Normal successful call passes through circuit breaker and bulkhead transparently")
    void testNormalSuccessfulCallPassesTransparently() {
        ProductDto mockProduct = sampleProduct(1L, "Laptop");
        when(restTemplate.getForEntity(anyString(), eq(ProductDto.class)))
                .thenReturn(ResponseEntity.ok(mockProduct));

        ProductDto result = productClient.getProductById(1L);

        assertThat(result).isNotNull();
        assertThat(result.id()).isEqualTo(1L);
        assertThat(result.name()).isEqualTo("Laptop");
        assertThat(productCb.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
        assertThat(productCb.getMetrics().getNumberOfSuccessfulCalls()).isEqualTo(1);
    }

    @Test
    @DisplayName("Scenario 2: 5 consecutive downstream failures transition circuit breaker from CLOSED to OPEN")
    void testConsecutiveFailuresTripCircuitBreakerToOpen() {
        // 5 consecutive 500 server errors (500 is not retried by safe retry, recorded by circuit breaker)
        when(restTemplate.getForEntity(anyString(), eq(ProductDto.class)))
                .thenThrow(HttpServerErrorException.create(HttpStatus.INTERNAL_SERVER_ERROR, "Server Error", HttpHeaders.EMPTY, new byte[0], null));

        assertThat(productCb.getState()).isEqualTo(CircuitBreaker.State.CLOSED);

        // Minimum number of calls is 5
        for (int i = 1; i <= 5; i++) {
            assertThatThrownBy(() -> productClient.getProductById(1L))
                    .isInstanceOf(ResponseStatusException.class);
        }

        // After 5 failed logical calls, failure rate is 100% (> 50% threshold), circuit trips to OPEN
        assertThat(productCb.getState()).isEqualTo(CircuitBreaker.State.OPEN);
        assertThat(productCb.getMetrics().getNumberOfFailedCalls()).isEqualTo(5);
    }

    @Test
    @DisplayName("Scenario 3: OPEN circuit breaker rejects immediate calls with CallNotPermittedException without network call")
    void testOpenCircuitBreakerRejectsImmediatelyWithoutCallingDownstream() {
        // Manually transition to OPEN
        productCb.transitionToOpenState();
        assertThat(productCb.getState()).isEqualTo(CircuitBreaker.State.OPEN);

        // Immediate subsequent call should fail fast with 503 SERVICE_UNAVAILABLE
        assertThatThrownBy(() -> productClient.getProductById(1L))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> {
                    ResponseStatusException rse = (ResponseStatusException) ex;
                    assertThat(rse.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(rse.getReason()).contains("Product Service is currently unavailable");
                });

        // Downstream restTemplate should NEVER have been called while OPEN
        verify(restTemplate, times(0)).getForEntity(anyString(), eq(ProductDto.class));
        assertThat(productCb.getMetrics().getNumberOfNotPermittedCalls()).isEqualTo(1);
    }

    @Test
    @DisplayName("Scenario 4: Circuit breaker transitions to HALF_OPEN and recovers to CLOSED upon successful trial calls")
    void testCircuitBreakerHalfOpenRecoveryToClosed() {
        productCb.transitionToOpenState();
        assertThat(productCb.getState()).isEqualTo(CircuitBreaker.State.OPEN);

        // Transition to HALF_OPEN (simulating waitDurationInOpenState expiration)
        productCb.transitionToHalfOpenState();
        assertThat(productCb.getState()).isEqualTo(CircuitBreaker.State.HALF_OPEN);

        ProductDto mockProduct = sampleProduct(1L, "Laptop");
        when(restTemplate.getForEntity(anyString(), eq(ProductDto.class)))
                .thenReturn(ResponseEntity.ok(mockProduct));

        // permittedNumberOfCallsInHalfOpenState is 3
        for (int i = 1; i <= 3; i++) {
            ProductDto result = productClient.getProductById(1L);
            assertThat(result).isNotNull();
        }

        // All 3 trial calls succeeded -> CircuitBreaker transitions back to CLOSED
        assertThat(productCb.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
    }

    @Test
    @DisplayName("Scenario 5 & 6: Saturated bulkhead rejects 21st concurrent call and does not increment CB failure rate")
    void testSaturatedBulkheadRejectsAndDoesNotAffectCircuitBreaker() {
        // Saturated semaphore bulkhead (maxConcurrentCalls = 20)
        for (int i = 0; i < 20; i++) {
            boolean acquired = productBh.tryAcquirePermission();
            assertThat(acquired).isTrue();
        }

        assertThat(productBh.getMetrics().getAvailableConcurrentCalls()).isEqualTo(0);

        try {
            // 21st call cannot acquire permit within maxWaitDuration (250ms), rejected with 503
            assertThatThrownBy(() -> productClient.getProductById(1L))
                    .isInstanceOf(ResponseStatusException.class)
                    .satisfies(ex -> {
                        ResponseStatusException rse = (ResponseStatusException) ex;
                        assertThat(rse.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                        assertThat(rse.getReason()).contains("Product Service client capacity exceeded");
                    });

            // Circuit breaker failure count must NOT be incremented because BulkheadFullException is ignored
            assertThat(productCb.getMetrics().getNumberOfFailedCalls()).isEqualTo(0);
            assertThat(productCb.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
        } finally {
            // Release the 20 permits
            for (int i = 0; i < 20; i++) {
                productBh.releasePermission();
            }
        }

        assertThat(productBh.getMetrics().getAvailableConcurrentCalls()).isEqualTo(20);
    }

    @Test
    @DisplayName("Scenario 7: Safe GET retry succeeds on 2nd attempt after transient connection failure")
    void testSafeGetRetrySucceedsOnSecondAttempt() {
        ProductDto mockProduct = sampleProduct(5L, "Wireless Mouse");

        // 1st attempt throws transient network error, 2nd attempt returns 200 OK
        when(restTemplate.getForEntity(anyString(), eq(ProductDto.class)))
                .thenThrow(new ResourceAccessException("Connection reset", new ConnectException("Connection refused")))
                .thenReturn(ResponseEntity.ok(mockProduct));

        ProductDto result = productClient.getProductById(5L);

        assertThat(result).isNotNull();
        assertThat(result.id()).isEqualTo(5L);
        assertThat(result.name()).isEqualTo("Wireless Mouse");

        // Exactly 2 attempts made (1 initial + 1 retry)
        verify(restTemplate, times(2)).getForEntity(anyString(), eq(ProductDto.class));
        assertThat(productRetry.getMetrics().getNumberOfSuccessfulCallsWithRetryAttempt()).isEqualTo(1);
    }

    @Test
    @DisplayName("Scenario 8: 4xx business error (404 NOT FOUND) fails immediately with zero retries and does not trip CB")
    void testClientError404NotRetriedAndIgnoredByCircuitBreaker() {
        when(restTemplate.getForEntity(anyString(), eq(ProductDto.class)))
                .thenThrow(HttpClientErrorException.create(HttpStatus.NOT_FOUND, "Not Found", HttpHeaders.EMPTY, new byte[0], null));

        assertThatThrownBy(() -> productClient.getProductById(999L))
                .isInstanceOf(ProductNotFoundException.class)
                .hasMessageContaining("999");

        // Exactly 1 attempt made (NEVER retried)
        verify(restTemplate, times(1)).getForEntity(anyString(), eq(ProductDto.class));

        // Circuit breaker ignores 4xx business errors
        assertThat(productCb.getMetrics().getNumberOfFailedCalls()).isEqualTo(0);
        assertThat(productCb.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
    }

    @Test
    @DisplayName("Scenario 9: Unsafe call (order creation) is NEVER automatically retried on failure")
    void testUnsafeOrderCreationNeverRetriedOnFailure() {
        when(restTemplate.postForEntity(anyString(), any(), eq(OrderResponseDto.class)))
                .thenThrow(new ResourceAccessException("Read timed out"));

        CreateOrderDto request = new CreateOrderDto(
                List.of(), "123 Main St", "123 Main St"
        );

        assertThatThrownBy(() -> orderClient.createOrder(request, "IDEM-ORD-1", "Bearer test-jwt"))
                .isInstanceOf(OrderServiceException.class);

        // Exactly 1 attempt made: zero automatic retries for order creation!
        verify(restTemplate, times(1)).postForEntity(anyString(), any(), eq(OrderResponseDto.class));
    }

    @Test
    @DisplayName("Batch Resilience: Empty ID list returns empty response without remote HTTP call")
    void testGetProductsBatch_EmptyList_NoHttpCall() {
        BatchProductResponseDto result = productClient.getProductsBatch(List.of());
        assertThat(result).isNotNull();
        assertThat(result.products()).isEmpty();
        verify(restTemplate, never()).postForEntity(anyString(), any(), any());
    }

    @Test
    @DisplayName("Batch Resilience: Successful batch lookup returns 200 OK")
    void testGetProductsBatch_Success() {
        BatchProductItemDto item = new BatchProductItemDto(
                1L, "AVAILABLE", "Keyboard", "SKU-KEY", new BigDecimal("99.99"), 10, "Tech", "ACTIVE", null
        );
        BatchProductResponseDto response = new BatchProductResponseDto(List.of(item));

        when(restTemplate.postForEntity(anyString(), any(BatchProductRequestDto.class), eq(BatchProductResponseDto.class)))
                .thenReturn(ResponseEntity.ok(response));

        BatchProductResponseDto result = productClient.getProductsBatch(List.of(1L));

        assertThat(result.products()).hasSize(1);
        assertThat(result.products().get(0).id()).isEqualTo(1L);
        assertThat(result.products().get(0).isAvailable()).isTrue();
        verify(restTemplate, times(1)).postForEntity(anyString(), any(BatchProductRequestDto.class), eq(BatchProductResponseDto.class));
    }

    @Test
    @DisplayName("Batch Resilience: Transient connection failure triggers retry and succeeds on 2nd attempt")
    void testGetProductsBatch_TransientRetry() {
        BatchProductItemDto item = new BatchProductItemDto(
                1L, "AVAILABLE", "Keyboard", "SKU-KEY", new BigDecimal("99.99"), 10, "Tech", "ACTIVE", null
        );
        BatchProductResponseDto response = new BatchProductResponseDto(List.of(item));

        when(restTemplate.postForEntity(anyString(), any(BatchProductRequestDto.class), eq(BatchProductResponseDto.class)))
                .thenThrow(new ResourceAccessException("Connection reset", new ConnectException("Connection reset")))
                .thenReturn(ResponseEntity.ok(response));

        BatchProductResponseDto result = productClient.getProductsBatch(List.of(1L));

        assertThat(result.products()).hasSize(1);
        verify(restTemplate, times(2)).postForEntity(anyString(), any(BatchProductRequestDto.class), eq(BatchProductResponseDto.class));
    }

    @Test
    @DisplayName("Batch Resilience: Product Service 503 or unreachable maps to ResponseStatusException(503)")
    void testGetProductsBatch_ServiceUnavailable() {
        when(restTemplate.postForEntity(anyString(), any(BatchProductRequestDto.class), eq(BatchProductResponseDto.class)))
                .thenThrow(new ResourceAccessException("Connect timed out"));

        assertThatThrownBy(() -> productClient.getProductsBatch(List.of(1L)))
                .isInstanceOf(ResponseStatusException.class)
                .matches(e -> ((ResponseStatusException) e).getStatusCode() == HttpStatus.SERVICE_UNAVAILABLE)
                .hasMessageContaining("Product Service is temporarily unavailable");
    }

    @Test
    @DisplayName("Batch Resilience: Open circuit breaker immediately fast-fails with 503 SERVICE_UNAVAILABLE")
    void testGetProductsBatch_CircuitBreakerOpen() {
        productCb.transitionToOpenState();

        assertThatThrownBy(() -> productClient.getProductsBatch(List.of(1L)))
                .isInstanceOf(ResponseStatusException.class)
                .matches(e -> ((ResponseStatusException) e).getStatusCode() == HttpStatus.SERVICE_UNAVAILABLE)
                .hasMessageContaining("Product Service is currently unavailable");

        verify(restTemplate, never()).postForEntity(anyString(), any(), any());
    }

    @Test
    @DisplayName("Single Item Resilience: Product Service HTTP 503 maps to ResponseStatusException(503)")
    void testGetProductById_Downstream503MapsToServiceUnavailable() {
        when(restTemplate.getForEntity(anyString(), eq(ProductDto.class)))
                .thenThrow(HttpServerErrorException.create(HttpStatus.SERVICE_UNAVAILABLE, "Service Unavailable", HttpHeaders.EMPTY, new byte[0], null));

        assertThatThrownBy(() -> productClient.getProductById(1L))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> {
                    ResponseStatusException rse = (ResponseStatusException) ex;
                    assertThat(rse.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(rse.getReason()).contains("Product Service is currently unavailable");
                });
    }

    @Test
    @DisplayName("Single Item Resilience: Product Service timeout maps to ResponseStatusException(503)")
    void testGetProductById_TimeoutMapsToServiceUnavailable() {
        when(restTemplate.getForEntity(anyString(), eq(ProductDto.class)))
                .thenThrow(new ResourceAccessException("Read timed out"));

        assertThatThrownBy(() -> productClient.getProductById(1L))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> {
                    ResponseStatusException rse = (ResponseStatusException) ex;
                    assertThat(rse.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(rse.getReason()).contains("Product Service is temporarily unavailable");
                });
    }
}
