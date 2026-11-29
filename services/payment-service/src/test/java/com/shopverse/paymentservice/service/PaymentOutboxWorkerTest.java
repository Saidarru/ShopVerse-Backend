package com.shopverse.paymentservice.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.paymentservice.entity.PaymentOutbox;
import com.shopverse.paymentservice.repository.PaymentOutboxRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PaymentOutboxWorkerTest {

    @Mock
    private PaymentOutboxRepository outboxRepository;

    @Mock
    private RestTemplate restTemplate;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private PaymentOutboxWorker outboxWorker;

    @BeforeEach
    void setUp() {
        outboxWorker = new PaymentOutboxWorker(
                outboxRepository,
                restTemplate,
                objectMapper,
                "http://localhost:8084",
                ""
        );
    }

    @Test
    @DisplayName("Should return 0 when no pending outbox records exist")
    void shouldReturnZeroWhenNoPendingRecords() {
        when(outboxRepository.findReadyForDispatch(any(LocalDateTime.class), any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(List.of());

        int count = outboxWorker.processPendingBatch();

        assertThat(count).isEqualTo(0);
        verifyNoInteractions(restTemplate);
    }

    @Test
    @DisplayName("Should mark record published when Order Service returns 200 OK")
    void shouldMarkPublishedOnSuccess200() {
        String payload = "{\"orderNumber\":\"ORD-100\",\"paymentId\":\"PAY-1\",\"status\":\"SUCCESS\"}";
        PaymentOutbox outbox = PaymentOutbox.create("ORD-100", "PAYMENT_NOTIFICATION", payload);

        when(outboxRepository.findReadyForDispatch(any(LocalDateTime.class), any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(List.of(1L));
        when(outboxRepository.claimRecord(eq(1L), any(), any())).thenReturn(1);

        outbox.markProcessing();
        when(outboxRepository.findById(1L)).thenReturn(Optional.of(outbox));
        when(restTemplate.postForEntity(eq("http://localhost:8084/api/v1/orders/ORD-100/payment-callback"), any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.ok("OK"));

        int count = outboxWorker.processPendingBatch();

        assertThat(count).isEqualTo(1);
        assertThat(outbox.getStatus()).isEqualTo("SENT");
        assertThat(outbox.getPublishedAt()).isNotNull();
        verify(outboxRepository).save(outbox);
    }

    @Test
    @DisplayName("HTTP 409: Should mark record published when 409 represents a genuine idempotent replay")
    void shouldMarkPublishedOnGenuineIdempotent409Conflict() {
        String payload = "{\"orderNumber\":\"ORD-100\",\"paymentId\":\"PAY-1\",\"status\":\"SUCCESS\"}";
        PaymentOutbox outbox = PaymentOutbox.create("ORD-100", "PAYMENT_NOTIFICATION", payload);

        when(outboxRepository.findReadyForDispatch(any(LocalDateTime.class), any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(List.of(2L));
        when(outboxRepository.claimRecord(eq(2L), any(), any())).thenReturn(1);

        outbox.markProcessing();
        when(outboxRepository.findById(2L)).thenReturn(Optional.of(outbox));

        String idempotentResponseBody = "{\"type\":\"https://api.shopverse.com/errors/idempotency-conflict\",\"title\":\"Idempotency Key Conflict\"}";
        when(restTemplate.postForEntity(eq("http://localhost:8084/api/v1/orders/ORD-100/payment-callback"), any(HttpEntity.class), eq(String.class)))
                .thenThrow(HttpClientErrorException.create(HttpStatus.CONFLICT, "Conflict", HttpHeaders.EMPTY, idempotentResponseBody.getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8));

        int count = outboxWorker.processPendingBatch();

        assertThat(count).isEqualTo(1);
        assertThat(outbox.getStatus()).isEqualTo("SENT");
        assertThat(outbox.getPublishedAt()).isNotNull();
        verify(outboxRepository).save(outbox);
    }

    @Test
    @DisplayName("HTTP 409: Should NOT mark SENT when 409 represents non-idempotent business failure (e.g. inventory conflict)")
    void shouldNotMarkPublishedOnNonIdempotent409Conflict() {
        String payload = "{\"orderNumber\":\"ORD-100\",\"paymentId\":\"PAY-1\",\"status\":\"SUCCESS\"}";
        PaymentOutbox outbox = PaymentOutbox.create("ORD-100", "PAYMENT_NOTIFICATION", payload);

        when(outboxRepository.findReadyForDispatch(any(LocalDateTime.class), any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(List.of(3L));
        when(outboxRepository.claimRecord(eq(3L), any(), any())).thenReturn(1);

        outbox.markProcessing();
        when(outboxRepository.findById(3L)).thenReturn(Optional.of(outbox));

        String nonIdempotentBody = "{\"type\":\"https://api.shopverse.com/errors/insufficient-stock\",\"title\":\"Inventory Reservation Failed\"}";
        when(restTemplate.postForEntity(eq("http://localhost:8084/api/v1/orders/ORD-100/payment-callback"), any(HttpEntity.class), eq(String.class)))
                .thenThrow(HttpClientErrorException.create(HttpStatus.CONFLICT, "Conflict", HttpHeaders.EMPTY, nonIdempotentBody.getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8));

        int count = outboxWorker.processPendingBatch();

        // Must NOT mark SENT! It was a real failure.
        assertThat(count).isEqualTo(0);
        assertThat(outbox.getStatus()).isEqualTo("PENDING");
        assertThat(outbox.getRetryCount()).isEqualTo(1);
        assertThat(outbox.getLastError()).contains("Inventory Reservation Failed");
        verify(outboxRepository).save(outbox);
    }

    @Test
    @DisplayName("Concurrency: Two workers attempting to claim the same outbox record; second worker skips it")
    void shouldSkipRecordWhenAlreadyClaimedByAnotherWorkerInstance() {
        when(outboxRepository.findReadyForDispatch(any(LocalDateTime.class), any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(List.of(4L));

        // Atomic claim fails (0 rows updated) because another concurrent worker claimed it first
        when(outboxRepository.claimRecord(eq(4L), any(), any())).thenReturn(0);

        int count = outboxWorker.processPendingBatch();

        assertThat(count).isEqualTo(0);
        verify(outboxRepository, never()).findById(4L);
        verifyNoInteractions(restTemplate);
    }

    @Test
    @DisplayName("Should record failure and schedule retry on 500 Internal Server Error")
    void shouldRecordFailureOn500Error() {
        String payload = "{\"orderNumber\":\"ORD-100\",\"paymentId\":\"PAY-1\",\"status\":\"SUCCESS\"}";
        PaymentOutbox outbox = PaymentOutbox.create("ORD-100", "PAYMENT_NOTIFICATION", payload);

        when(outboxRepository.findReadyForDispatch(any(LocalDateTime.class), any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(List.of(5L));
        when(outboxRepository.claimRecord(eq(5L), any(), any())).thenReturn(1);

        outbox.markProcessing();
        when(outboxRepository.findById(5L)).thenReturn(Optional.of(outbox));
        when(restTemplate.postForEntity(eq("http://localhost:8084/api/v1/orders/ORD-100/payment-callback"), any(HttpEntity.class), eq(String.class)))
                .thenThrow(HttpServerErrorException.create(HttpStatus.INTERNAL_SERVER_ERROR, "Server Error", HttpHeaders.EMPTY, new byte[0], StandardCharsets.UTF_8));

        int count = outboxWorker.processPendingBatch();

        assertThat(count).isEqualTo(0);
        assertThat(outbox.getStatus()).isEqualTo("PENDING");
        assertThat(outbox.getRetryCount()).isEqualTo(1);
        assertThat(outbox.getLastError()).isNotNull();
        assertThat(outbox.getNextRetryAt()).isNotNull();
        verify(outboxRepository).save(outbox);
    }

    @Test
    @DisplayName("Should record failure on connection failure / ResourceAccessException")
    void shouldRecordFailureOnConnectionError() {
        String payload = "{\"orderNumber\":\"ORD-100\",\"paymentId\":\"PAY-1\",\"status\":\"SUCCESS\"}";
        PaymentOutbox outbox = PaymentOutbox.create("ORD-100", "PAYMENT_NOTIFICATION", payload);

        when(outboxRepository.findReadyForDispatch(any(LocalDateTime.class), any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(List.of(6L));
        when(outboxRepository.claimRecord(eq(6L), any(), any())).thenReturn(1);

        outbox.markProcessing();
        when(outboxRepository.findById(6L)).thenReturn(Optional.of(outbox));
        when(restTemplate.postForEntity(eq("http://localhost:8084/api/v1/orders/ORD-100/payment-callback"), any(HttpEntity.class), eq(String.class)))
                .thenThrow(new ResourceAccessException("I/O error on POST request: Connection refused"));

        int count = outboxWorker.processPendingBatch();

        assertThat(count).isEqualTo(0);
        assertThat(outbox.getStatus()).isEqualTo("PENDING");
        assertThat(outbox.getRetryCount()).isEqualTo(1);
        assertThat(outbox.getLastError()).contains("Connection refused");
        verify(outboxRepository).save(outbox);
    }

    @Test
    @DisplayName("Lease Recovery: An abandoned PROCESSING record with expired lease is successfully reclaimed and dispatched")
    void shouldRecoverAbandonedProcessingLeaseAndDispatchSuccessfully() {
        String payload = "{\"orderNumber\":\"ORD-ABANDONED\",\"paymentId\":\"PAY-ABANDONED\",\"status\":\"SUCCESS\"}";
        PaymentOutbox abandonedOutbox = PaymentOutbox.create("ORD-ABANDONED", "PAYMENT_NOTIFICATION", payload);
        abandonedOutbox.markProcessing(); // status = PROCESSING, lease was abandoned by dead worker

        when(outboxRepository.findReadyForDispatch(any(LocalDateTime.class), any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(List.of(7L));
        // Worker successfully reclaims the expired lease (1 row updated)
        when(outboxRepository.claimRecord(eq(7L), any(), any())).thenReturn(1);
        when(outboxRepository.findById(7L)).thenReturn(Optional.of(abandonedOutbox));
        when(restTemplate.postForEntity(eq("http://localhost:8084/api/v1/orders/ORD-ABANDONED/payment-callback"), any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.ok("OK"));

        int count = outboxWorker.processPendingBatch();

        assertThat(count).isEqualTo(1);
        assertThat(abandonedOutbox.getStatus()).isEqualTo("SENT");
        assertThat(abandonedOutbox.getPublishedAt()).isNotNull();
        verify(outboxRepository).save(abandonedOutbox);
    }

    @Test
    @DisplayName("Should forward X-Internal-Service-Key header when configured via constructor injection")
    void shouldForwardInternalServiceKeyHeaderWhenConfigured() {
        PaymentOutboxWorker workerWithKey = new PaymentOutboxWorker(
                outboxRepository,
                restTemplate,
                objectMapper,
                "http://localhost:8084",
                "internal-test-secret-key"
        );

        String payload = "{\"orderNumber\":\"ORD-KEY-1\",\"paymentId\":\"PAY-KEY-1\",\"status\":\"SUCCESS\"}";
        PaymentOutbox outbox = PaymentOutbox.create("ORD-KEY-1", "PAYMENT_NOTIFICATION", payload);

        when(outboxRepository.findReadyForDispatch(any(LocalDateTime.class), any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(List.of(8L));
        when(outboxRepository.claimRecord(eq(8L), any(), any())).thenReturn(1);
        outbox.markProcessing();
        when(outboxRepository.findById(8L)).thenReturn(Optional.of(outbox));

        org.mockito.ArgumentCaptor<HttpEntity<String>> entityCaptor = org.mockito.ArgumentCaptor.forClass(HttpEntity.class);
        when(restTemplate.postForEntity(eq("http://localhost:8084/api/v1/orders/ORD-KEY-1/payment-callback"), entityCaptor.capture(), eq(String.class)))
                .thenReturn(ResponseEntity.ok("OK"));

        int count = workerWithKey.processPendingBatch();

        assertThat(count).isEqualTo(1);
        assertThat(entityCaptor.getValue().getHeaders().getFirst("X-Internal-Service-Key"))
                .isEqualTo("internal-test-secret-key");
    }
}
