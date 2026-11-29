package com.shopverse.orderservice.resilience;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.orderservice.client.PaymentServiceClientImpl;
import com.shopverse.orderservice.client.ProductInventoryClientImpl;
import com.shopverse.orderservice.client.dto.PaymentRequestDto;
import com.shopverse.orderservice.client.dto.PaymentResponseDto;
import com.shopverse.orderservice.client.dto.ReservationRequest;
import com.shopverse.orderservice.client.dto.ReservationResponse;
import com.shopverse.orderservice.config.resilience.ResilienceConfig;
import com.shopverse.orderservice.exception.InventoryAllocationException;
import com.shopverse.orderservice.exception.PaymentNetworkException;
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
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import java.math.BigDecimal;
import java.net.ConnectException;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderResilienceTest {

    @Mock
    private RestTemplate restTemplate;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private CircuitBreakerRegistry circuitBreakerRegistry;
    private BulkheadRegistry bulkheadRegistry;
    private RetryRegistry retryRegistry;

    private ProductInventoryClientImpl inventoryClient;
    private PaymentServiceClientImpl paymentClient;

    private CircuitBreaker inventoryCb;
    private Bulkhead inventoryBh;
    private Retry confirmRetry;
    private Retry releaseRetry;

    private CircuitBreaker paymentCb;
    private Bulkhead paymentBh;
    private Retry paymentGetRetry;

    @BeforeEach
    void setUp() {
        ResilienceConfig config = new ResilienceConfig();
        circuitBreakerRegistry = config.circuitBreakerRegistry();
        bulkheadRegistry = config.bulkheadRegistry();
        retryRegistry = config.retryRegistry();

        inventoryCb = circuitBreakerRegistry.circuitBreaker(ResilienceConfig.PRODUCT_INVENTORY_CB);
        inventoryBh = bulkheadRegistry.bulkhead(ResilienceConfig.PRODUCT_INVENTORY_BH);
        confirmRetry = retryRegistry.retry(ResilienceConfig.INVENTORY_CONFIRM_RETRY);
        releaseRetry = retryRegistry.retry(ResilienceConfig.INVENTORY_RELEASE_RETRY);

        paymentCb = circuitBreakerRegistry.circuitBreaker(ResilienceConfig.PAYMENT_SERVICE_CB);
        paymentBh = bulkheadRegistry.bulkhead(ResilienceConfig.PAYMENT_SERVICE_BH);
        paymentGetRetry = retryRegistry.retry(ResilienceConfig.PAYMENT_GET_RETRY);

        inventoryClient = new ProductInventoryClientImpl(
                restTemplate,
                "http://localhost:8082",
                circuitBreakerRegistry,
                bulkheadRegistry,
                retryRegistry
        );

        paymentClient = new PaymentServiceClientImpl(
                restTemplate,
                objectMapper,
                "http://localhost:8086",
                circuitBreakerRegistry,
                bulkheadRegistry,
                retryRegistry
        );
    }

    @Test
    @DisplayName("Scenario 10: Inventory confirm safe retry succeeds on 2nd attempt and preserves reservation ID")
    void testInventoryConfirmSafeRetrySucceedsOnSecondAttempt() {
        String reservationId = "RES-CONFIRM-99";
        ReservationResponse successResponse = new ReservationResponse(
                reservationId, "ORD-20261101-1", 10L, "Sample Item", "SKU-10",
                new BigDecimal("49.99"), 2, "CONFIRMED", null, LocalDateTime.now(), null, null
        );

        // 1st attempt: transient network error, 2nd attempt: 200 OK
        when(restTemplate.postForEntity(anyString(), any(), eq(ReservationResponse.class)))
                .thenThrow(new ResourceAccessException("Connection reset", new ConnectException("Connection refused")))
                .thenReturn(ResponseEntity.ok(successResponse));

        ReservationResponse result = inventoryClient.confirm(reservationId);

        assertThat(result).isNotNull();
        assertThat(result.reservationId()).isEqualTo(reservationId);
        assertThat(result.status()).isEqualTo("CONFIRMED");

        // Exactly 2 attempts made (1 initial + 1 safe retry)
        verify(restTemplate, times(2)).postForEntity(anyString(), any(), eq(ReservationResponse.class));
        assertThat(confirmRetry.getMetrics().getNumberOfSuccessfulCallsWithRetryAttempt()).isEqualTo(1);
    }

    @Test
    @DisplayName("Scenario 11: Inventory release safe retry succeeds on 2nd attempt and preserves reservation ID")
    void testInventoryReleaseSafeRetrySucceedsOnSecondAttempt() {
        String reservationId = "RES-RELEASE-88";
        ReservationResponse successResponse = new ReservationResponse(
                reservationId, "ORD-20261101-2", 20L, "Another Item", "SKU-20",
                new BigDecimal("19.99"), 1, "RELEASED", null, null, LocalDateTime.now(), "Order Cancelled"
        );

        // 1st attempt: transient network error, 2nd attempt: 200 OK
        when(restTemplate.postForEntity(anyString(), any(), eq(ReservationResponse.class)))
                .thenThrow(new ResourceAccessException("Connection reset", new ConnectException("Connection refused")))
                .thenReturn(ResponseEntity.ok(successResponse));

        ReservationResponse result = inventoryClient.release(reservationId, "Order Cancelled");

        assertThat(result).isNotNull();
        assertThat(result.reservationId()).isEqualTo(reservationId);
        assertThat(result.status()).isEqualTo("RELEASED");

        // Exactly 2 attempts made (1 initial + 1 safe retry)
        verify(restTemplate, times(2)).postForEntity(anyString(), any(), eq(ReservationResponse.class));
        assertThat(releaseRetry.getMetrics().getNumberOfSuccessfulCallsWithRetryAttempt()).isEqualTo(1);
    }

    @Test
    @DisplayName("Scenario 12: Unsafe call (inventory reserve) fails immediately with zero retries")
    void testInventoryReserveFailsImmediatelyWithZeroRetries() {
        when(restTemplate.postForEntity(anyString(), any(), eq(ReservationResponse.class)))
                .thenThrow(new ResourceAccessException("Read timed out"));

        ReservationRequest request = new ReservationRequest("RES-NEW-1", "ORD-1", 10L, 2, 15);

        assertThatThrownBy(() -> inventoryClient.reserve(request))
                .isInstanceOf(InventoryAllocationException.class);

        // Inventory reserve is non-idempotent: exactly 1 attempt made, NEVER retried
        verify(restTemplate, times(1)).postForEntity(anyString(), any(), eq(ReservationResponse.class));
    }

    @Test
    @DisplayName("Scenario 13: Payment capture timeout returns UNKNOWN status with zero retries")
    void testPaymentCaptureTimeoutReturnsUnknownWithZeroRetries() {
        when(restTemplate.postForEntity(anyString(), any(), eq(PaymentResponseDto.class)))
                .thenThrow(new ResourceAccessException("Read timed out"));

        PaymentRequestDto request = new PaymentRequestDto(
                "ORD-TIMEOUT-1", 100L, new BigDecimal("150.00"), "USD", "CREDIT_CARD"
        );

        PaymentResponseDto response = paymentClient.processPayment("ORD-TIMEOUT-1-PAY", request, "Bearer test-token");

        assertThat(response).isNotNull();
        assertThat(response.isUnknown()).isTrue();
        assertThat(response.status()).isEqualTo("UNKNOWN");
        assertThat(response.failureReason()).contains("timeout or connection refused");

        // Payment capture is non-idempotent on wire: exactly 1 attempt, ZERO retries
        verify(restTemplate, times(1)).postForEntity(anyString(), any(), eq(PaymentResponseDto.class));
    }

    @Test
    @DisplayName("Scenario 14: Payment capture when CircuitBreaker is OPEN returns UNKNOWN without calling downstream")
    void testPaymentCaptureCircuitBreakerOpenReturnsUnknownWithoutCallingDownstream() {
        paymentCb.transitionToOpenState();
        assertThat(paymentCb.getState()).isEqualTo(CircuitBreaker.State.OPEN);

        PaymentRequestDto request = new PaymentRequestDto(
                "ORD-CB-OPEN-1", 100L, new BigDecimal("200.00"), "USD", "CREDIT_CARD"
        );

        PaymentResponseDto response = paymentClient.processPayment("ORD-CB-OPEN-1-PAY", request, "Bearer test-token");

        assertThat(response).isNotNull();
        assertThat(response.isUnknown()).isTrue();
        assertThat(response.status()).isEqualTo("UNKNOWN");
        assertThat(response.failureReason()).contains("circuit open");

        // Downstream payment-service must NEVER be contacted while circuit is OPEN
        verify(restTemplate, times(0)).postForEntity(anyString(), any(), eq(PaymentResponseDto.class));
    }

    @Test
    @DisplayName("Scenario 15: Payment capture when Bulkhead is saturated returns UNKNOWN without calling downstream")
    void testPaymentCaptureBulkheadSaturatedReturnsUnknownWithoutCallingDownstream() {
        // Saturate all 20 semaphore permits
        for (int i = 0; i < 20; i++) {
            boolean acquired = paymentBh.tryAcquirePermission();
            assertThat(acquired).isTrue();
        }

        try {
            PaymentRequestDto request = new PaymentRequestDto(
                    "ORD-BH-FULL-1", 100L, new BigDecimal("75.00"), "USD", "CREDIT_CARD"
            );

            PaymentResponseDto response = paymentClient.processPayment("ORD-BH-FULL-1-PAY", request, "Bearer test-token");

            assertThat(response).isNotNull();
            assertThat(response.isUnknown()).isTrue();
            assertThat(response.status()).isEqualTo("UNKNOWN");
            assertThat(response.failureReason()).contains("bulkhead full");

            // Bulkhead rejection must NOT call downstream
            verify(restTemplate, times(0)).postForEntity(anyString(), any(), eq(PaymentResponseDto.class));

            // Bulkhead rejection must NOT increment CircuitBreaker failure count
            assertThat(paymentCb.getMetrics().getNumberOfFailedCalls()).isEqualTo(0);
        } finally {
            for (int i = 0; i < 20; i++) {
                paymentBh.releasePermission();
            }
        }
    }

    @Test
    @DisplayName("Scenario 16: Payment capture 500 server error returns UNKNOWN status with zero retries")
    void testPaymentCaptureServerErrorReturnsUnknownWithZeroRetries() {
        when(restTemplate.postForEntity(anyString(), any(), eq(PaymentResponseDto.class)))
                .thenThrow(HttpServerErrorException.create(HttpStatus.INTERNAL_SERVER_ERROR, "Payment Engine 500", HttpHeaders.EMPTY, new byte[0], null));

        PaymentRequestDto request = new PaymentRequestDto(
                "ORD-500-1", 100L, new BigDecimal("300.00"), "USD", "CREDIT_CARD"
        );

        PaymentResponseDto response = paymentClient.processPayment("ORD-500-1-PAY", request, "Bearer test-token");

        assertThat(response).isNotNull();
        assertThat(response.isUnknown()).isTrue();
        assertThat(response.status()).isEqualTo("UNKNOWN");

        // Exactly 1 attempt made: zero automatic retries
        verify(restTemplate, times(1)).postForEntity(anyString(), any(), eq(PaymentResponseDto.class));
    }

    @Test
    @DisplayName("Scenario 17: Payment capture 402 PAYMENT_REQUIRED returns DECLINED status")
    void testPaymentCaptureDeclined402ReturnsDeclinedStatus() {
        when(restTemplate.postForEntity(anyString(), any(), eq(PaymentResponseDto.class)))
                .thenThrow(HttpClientErrorException.create(HttpStatus.PAYMENT_REQUIRED, "Payment Required", HttpHeaders.EMPTY, new byte[0], null));

        PaymentRequestDto request = new PaymentRequestDto(
                "ORD-DECLINED-1", 100L, new BigDecimal("50.00"), "USD", "CREDIT_CARD"
        );

        PaymentResponseDto response = paymentClient.processPayment("ORD-DECLINED-1-PAY", request, "Bearer test-token");

        assertThat(response).isNotNull();
        assertThat(response.isDeclined()).isTrue();
        assertThat(response.status()).isEqualTo("DECLINED");

        verify(restTemplate, times(1)).postForEntity(anyString(), any(), eq(PaymentResponseDto.class));
    }

    @Test
    @DisplayName("Scenario 18: Safe GET payment by order number retries on transient connection error and succeeds on 2nd attempt")
    void testPaymentGetSafeRetrySucceedsOnSecondAttempt() {
        PaymentResponseDto successPayment = new PaymentResponseDto(
                "PAY-99", "ORD-RECOVER-1", 100L, new BigDecimal("120.00"), "USD",
                "SUCCESS", "CREDIT_CARD", "TXN-RECOVER-1", null
        );

        // 1st attempt fails with connection error, 2nd attempt succeeds with 200 OK
        when(restTemplate.exchange(anyString(), eq(HttpMethod.GET), any(), eq(PaymentResponseDto.class)))
                .thenThrow(new ResourceAccessException("Connection reset", new ConnectException("Connection refused")))
                .thenReturn(ResponseEntity.ok(successPayment));

        Optional<PaymentResponseDto> result = paymentClient.getPaymentByOrderNumber("ORD-RECOVER-1", "Bearer test-token");

        assertThat(result).isPresent();
        assertThat(result.get().paymentId()).isEqualTo("PAY-99");
        assertThat(result.get().status()).isEqualTo("SUCCESS");

        // Exactly 2 attempts made
        verify(restTemplate, times(2)).exchange(anyString(), eq(HttpMethod.GET), any(), eq(PaymentResponseDto.class));
        assertThat(paymentGetRetry.getMetrics().getNumberOfSuccessfulCallsWithRetryAttempt()).isEqualTo(1);
    }
}

