package com.shopverse.cartservice.config.resilience;

import com.shopverse.cartservice.exception.ProductNotFoundException;
import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.bulkhead.BulkheadConfig;
import io.github.resilience4j.bulkhead.BulkheadFullException;
import io.github.resilience4j.bulkhead.BulkheadRegistry;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.micrometer.tagged.TaggedBulkheadMetrics;
import io.github.resilience4j.micrometer.tagged.TaggedCircuitBreakerMetrics;
import io.github.resilience4j.micrometer.tagged.TaggedRetryMetrics;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import io.github.resilience4j.retry.RetryRegistry;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;

import java.io.IOException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.time.Duration;

/**
 * Programmatic Resilience4j configuration for Cart Service inter-service HTTP communication.
 * Configures independent CircuitBreakers, semaphore Bulkheads, and safe Retries.
 */
@Configuration
public class ResilienceConfig {

    private static final Logger log = LoggerFactory.getLogger(ResilienceConfig.class);

    public static final String PRODUCT_SERVICE_CB = "productService";
    public static final String ORDER_SERVICE_CB = "orderService";

    public static final String PRODUCT_SERVICE_BH = "productService";
    public static final String ORDER_SERVICE_BH = "orderService";

    public static final String PRODUCT_GET_RETRY = "productServiceGet";

    @Autowired(required = false)
    private MeterRegistry meterRegistry;

    private CircuitBreakerRegistry circuitBreakerRegistry;
    private BulkheadRegistry bulkheadRegistry;
    private RetryRegistry retryRegistry;

    @Bean
    public CircuitBreakerRegistry circuitBreakerRegistry() {
        CircuitBreakerConfig defaultConfig = CircuitBreakerConfig.custom()
                .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.COUNT_BASED)
                .slidingWindowSize(10)
                .minimumNumberOfCalls(5)
                .failureRateThreshold(50.0f)
                .slowCallRateThreshold(50.0f)
                .slowCallDurationThreshold(Duration.ofSeconds(3))
                .waitDurationInOpenState(Duration.ofSeconds(10))
                .permittedNumberOfCallsInHalfOpenState(3)
                .automaticTransitionFromOpenToHalfOpenEnabled(true)
                .recordExceptions(
                        ResourceAccessException.class,
                        HttpServerErrorException.class,
                        IOException.class,
                        ConnectException.class,
                        SocketTimeoutException.class
                )
                .ignoreExceptions(
                        BulkheadFullException.class,
                        CallNotPermittedException.class,
                        HttpClientErrorException.class,
                        ProductNotFoundException.class,
                        IllegalArgumentException.class,
                        IllegalStateException.class
                )
                .build();

        CircuitBreakerRegistry registry = CircuitBreakerRegistry.of(defaultConfig);

        CircuitBreaker productCb = registry.circuitBreaker(PRODUCT_SERVICE_CB);
        attachCircuitBreakerLogging(productCb);

        CircuitBreaker orderCb = registry.circuitBreaker(ORDER_SERVICE_CB);
        attachCircuitBreakerLogging(orderCb);

        this.circuitBreakerRegistry = registry;
        return registry;
    }

    @Bean
    public BulkheadRegistry bulkheadRegistry() {
        BulkheadConfig config = BulkheadConfig.custom()
                .maxConcurrentCalls(20)
                .maxWaitDuration(Duration.ofMillis(250))
                .build();

        BulkheadRegistry registry = BulkheadRegistry.of(config);

        Bulkhead productBh = registry.bulkhead(PRODUCT_SERVICE_BH);
        attachBulkheadLogging(productBh);

        Bulkhead orderBh = registry.bulkhead(ORDER_SERVICE_BH);
        attachBulkheadLogging(orderBh);

        this.bulkheadRegistry = registry;
        return registry;
    }

    @Bean
    public RetryRegistry retryRegistry() {
        // Safe retry for GET Product by ID: max 2 total attempts, 500ms backoff
        RetryConfig productGetConfig = RetryConfig.custom()
                .maxAttempts(2)
                .waitDuration(Duration.ofMillis(500))
                .retryOnException(ResilienceConfig::isProductGetRetryable)
                .build();

        RetryRegistry registry = RetryRegistry.ofDefaults();
        Retry productGetRetry = registry.retry(PRODUCT_GET_RETRY, productGetConfig);
        attachRetryLogging(productGetRetry);

        this.retryRegistry = registry;
        return registry;
    }

    @PostConstruct
    public void bindMetrics() {
        if (meterRegistry != null) {
            if (circuitBreakerRegistry != null) {
                TaggedCircuitBreakerMetrics.ofCircuitBreakerRegistry(circuitBreakerRegistry).bindTo(meterRegistry);
            }
            if (bulkheadRegistry != null) {
                TaggedBulkheadMetrics.ofBulkheadRegistry(bulkheadRegistry).bindTo(meterRegistry);
            }
            if (retryRegistry != null) {
                TaggedRetryMetrics.ofRetryRegistry(retryRegistry).bindTo(meterRegistry);
            }
            log.info("Resilience4j metrics successfully registered with Micrometer MeterRegistry");
        }
    }

    public static boolean isTransientConnectionFailure(Throwable throwable) {
        if (throwable == null) {
            return false;
        }
        if (throwable instanceof ResourceAccessException rae) {
            Throwable cause = rae.getCause();
            if (cause instanceof ConnectException || cause instanceof UnknownHostException || cause instanceof NoRouteToHostException) {
                return true;
            }
            if (cause instanceof SocketTimeoutException ste) {
                String msg = ste.getMessage() != null ? ste.getMessage().toLowerCase() : "";
                return msg.contains("connect");
            }
        }
        if (throwable instanceof ConnectException || throwable instanceof UnknownHostException || throwable instanceof NoRouteToHostException) {
            return true;
        }
        return false;
    }

    public static boolean isProductGetRetryable(Throwable throwable) {
        if (throwable instanceof BulkheadFullException || throwable instanceof CallNotPermittedException) {
            return false;
        }
        if (throwable instanceof HttpClientErrorException) {
            return false;
        }
        if (isTransientConnectionFailure(throwable)) {
            return true;
        }
        if (throwable instanceof HttpServerErrorException.ServiceUnavailable) {
            return true;
        }
        if (throwable instanceof HttpStatusCodeException hsce && hsce.getStatusCode() == HttpStatus.SERVICE_UNAVAILABLE) {
            return true;
        }
        if (throwable instanceof ResourceAccessException) {
            return true;
        }
        return false;
    }

    private void attachCircuitBreakerLogging(CircuitBreaker cb) {
        cb.getEventPublisher()
                .onStateTransition(event -> log.info("CircuitBreaker '{}' transitioned from {} to {}",
                        event.getCircuitBreakerName(), event.getStateTransition().getFromState(), event.getStateTransition().getToState()))
                .onCallNotPermitted(event -> log.warn("CircuitBreaker '{}' rejected call: Circuit is OPEN",
                        event.getCircuitBreakerName()))
                .onError(event -> log.warn("CircuitBreaker '{}' recorded downstream failure in {}ms: {}",
                        event.getCircuitBreakerName(), event.getElapsedDuration().toMillis(), event.getThrowable().getMessage()));
    }

    private void attachBulkheadLogging(Bulkhead bh) {
        bh.getEventPublisher()
                .onCallRejected(event -> log.warn("Bulkhead '{}' capacity exceeded (max 20 concurrent calls, 250ms max wait). Call rejected.",
                        event.getBulkheadName()));
    }

    private void attachRetryLogging(Retry retry) {
        retry.getEventPublisher()
                .onRetry(event -> log.warn("Retry '{}' triggering attempt #{} after transient failure: {}",
                        event.getName(), event.getNumberOfRetryAttempts(), event.getLastThrowable().getMessage()));
    }
}

