package com.shopverse.orderservice.config.resilience;

import com.shopverse.orderservice.exception.InventoryAllocationException;
import com.shopverse.orderservice.exception.PaymentNetworkException;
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
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;

import java.io.IOException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.time.Duration;

/**
 * Programmatic Resilience4j configuration for Order Service inter-service HTTP communication.
 * Configures independent CircuitBreakers, semaphore Bulkheads, and safe Retries for Product Inventory
 * and Payment Service dependencies.
 */
@Configuration
public class ResilienceConfig {

    private static final Logger log = LoggerFactory.getLogger(ResilienceConfig.class);

    public static final String PRODUCT_INVENTORY_CB = "productInventory";
    public static final String PAYMENT_SERVICE_CB = "paymentService";

    public static final String PRODUCT_INVENTORY_BH = "productInventory";
    public static final String PAYMENT_SERVICE_BH = "paymentService";

    public static final String INVENTORY_CONFIRM_RETRY = "inventoryConfirm";
    public static final String INVENTORY_RELEASE_RETRY = "inventoryRelease";
    public static final String PAYMENT_GET_RETRY = "paymentGet";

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
                        PaymentNetworkException.class,
                        IOException.class,
                        ConnectException.class,
                        SocketTimeoutException.class
                )
                .ignoreExceptions(
                        BulkheadFullException.class,
                        CallNotPermittedException.class,
                        HttpClientErrorException.class,
                        IllegalArgumentException.class,
                        IllegalStateException.class
                )
                .build();

        CircuitBreakerRegistry registry = CircuitBreakerRegistry.of(defaultConfig);

        CircuitBreaker inventoryCb = registry.circuitBreaker(PRODUCT_INVENTORY_CB);
        attachCircuitBreakerLogging(inventoryCb);

        CircuitBreaker paymentCb = registry.circuitBreaker(PAYMENT_SERVICE_CB);
        attachCircuitBreakerLogging(paymentCb);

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

        Bulkhead inventoryBh = registry.bulkhead(PRODUCT_INVENTORY_BH);
        attachBulkheadLogging(inventoryBh);

        Bulkhead paymentBh = registry.bulkhead(PAYMENT_SERVICE_BH);
        attachBulkheadLogging(paymentBh);

        this.bulkheadRegistry = registry;
        return registry;
    }

    @Bean
    public RetryRegistry retryRegistry() {
        // Safe retry for idempotent inventory confirm: max 2 total attempts, 500ms backoff
        RetryConfig inventoryConfirmConfig = RetryConfig.custom()
                .maxAttempts(2)
                .waitDuration(Duration.ofMillis(500))
                .retryOnException(ResilienceConfig::isTransientConnectionFailure)
                .build();

        // Safe retry for idempotent inventory release: max 2 total attempts, 500ms backoff
        RetryConfig inventoryReleaseConfig = RetryConfig.custom()
                .maxAttempts(2)
                .waitDuration(Duration.ofMillis(500))
                .retryOnException(ResilienceConfig::isTransientConnectionFailure)
                .build();

        // Safe retry for read-only GET payment by order number: max 2 total attempts, 500ms backoff
        RetryConfig paymentGetConfig = RetryConfig.custom()
                .maxAttempts(2)
                .waitDuration(Duration.ofMillis(500))
                .retryOnException(ResilienceConfig::isPaymentGetRetryable)
                .build();

        RetryRegistry registry = RetryRegistry.ofDefaults();
        Retry confirmRetry = registry.retry(INVENTORY_CONFIRM_RETRY, inventoryConfirmConfig);
        attachRetryLogging(confirmRetry);

        Retry releaseRetry = registry.retry(INVENTORY_RELEASE_RETRY, inventoryReleaseConfig);
        attachRetryLogging(releaseRetry);

        Retry paymentGetRetry = registry.retry(PAYMENT_GET_RETRY, paymentGetConfig);
        attachRetryLogging(paymentGetRetry);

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
            log.info("Resilience4j metrics successfully registered with Micrometer MeterRegistry in Order Service");
        }
    }

    public static boolean isTransientConnectionFailure(Throwable throwable) {
        if (throwable == null) {
            return false;
        }
        if (throwable instanceof BulkheadFullException || throwable instanceof CallNotPermittedException) {
            return false;
        }
        if (throwable instanceof HttpClientErrorException) {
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

    public static boolean isPaymentGetRetryable(Throwable throwable) {
        if (throwable instanceof BulkheadFullException || throwable instanceof CallNotPermittedException) {
            return false;
        }
        if (throwable instanceof HttpClientErrorException) {
            return false;
        }
        if (isTransientConnectionFailure(throwable)) {
            return true;
        }
        if (throwable instanceof ResourceAccessException) {
            return true;
        }
        if (throwable instanceof PaymentNetworkException pne) {
            return isTransientConnectionFailure(pne.getCause());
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

