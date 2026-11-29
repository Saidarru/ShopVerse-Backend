package com.shopverse.orderservice.service;

import com.shopverse.orderservice.config.CorrelationIdFilter;
import com.shopverse.orderservice.entity.OrderOutbox;
import com.shopverse.orderservice.entity.OutboxStatus;
import com.shopverse.orderservice.repository.OrderOutboxRepository;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Pageable;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderOutboxWorkerTest {

    @Mock
    private OrderOutboxRepository outboxRepository;

    @Mock
    private ObjectProvider<KafkaTemplate<String, String>> kafkaTemplateProvider;

    @Mock
    private KafkaTemplate<String, String> kafkaTemplate;

    private OrderOutboxPublisherWorker worker;

    @BeforeEach
    void setUp() {
        when(kafkaTemplateProvider.getIfAvailable()).thenReturn(kafkaTemplate);
        worker = new OrderOutboxPublisherWorker(
                outboxRepository,
                kafkaTemplateProvider,
                true,
                "shopverse.order.created",
                "shopverse.order.cancelled"
        );
    }

    @AfterEach
    void tearDown() {
        MDC.clear();
    }

    @Test
    @DisplayName("Outbox Worker: Successfully publishes pending event and marks status SENT with correlation headers")
    void testProcessOutbox_Success() {
        OrderOutbox outbox = OrderOutbox.create(
                "evt-123",
                "ORDER_CREATED",
                "ORD-999",
                "{\"orderNumber\":\"ORD-999\"}"
        );

        when(outboxRepository.findPendingEvents(eq(OutboxStatus.PENDING), any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(List.of(outbox));

        CompletableFuture<SendResult<String, String>> future = CompletableFuture.completedFuture(mock(SendResult.class));
        when(kafkaTemplate.send(any(ProducerRecord.class)))
                .thenReturn(future);

        MDC.put(CorrelationIdFilter.MDC_CORRELATION_ID, "corr-order-999");
        MDC.put(CorrelationIdFilter.MDC_TRACE_ID, "0af7651916cd43dd8448eb211c80319c");

        worker.processOutbox();

        assertThat(outbox.getStatus()).isEqualTo(OutboxStatus.SENT);
        assertThat(outbox.getProcessedAt()).isNotNull();
        verify(outboxRepository, times(1)).save(outbox);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<ProducerRecord<String, String>> recordCaptor = ArgumentCaptor.forClass(ProducerRecord.class);
        verify(kafkaTemplate).send(recordCaptor.capture());

        ProducerRecord<String, String> record = recordCaptor.getValue();
        assertThat(record.topic()).isEqualTo("shopverse.order.created");
        assertThat(record.key()).isEqualTo("ORD-999");
        assertThat(record.value()).isEqualTo("{\"orderNumber\":\"ORD-999\"}");

        byte[] corrHeader = record.headers().lastHeader(CorrelationIdFilter.CORRELATION_ID_HEADER).value();
        assertThat(new String(corrHeader, StandardCharsets.UTF_8)).isEqualTo("corr-order-999");

        byte[] traceHeader = record.headers().lastHeader(CorrelationIdFilter.TRACEPARENT_HEADER).value();
        assertThat(new String(traceHeader, StandardCharsets.UTF_8)).startsWith("00-0af7651916cd43dd8448eb211c80319c-");
    }

    @Test
    @DisplayName("Outbox Worker: Kafka delivery failure triggers retry backoff and retains PENDING status")
    void testProcessOutbox_KafkaFailure_RetryBackoff() {
        OrderOutbox outbox = OrderOutbox.create(
                "evt-456",
                "ORDER_CREATED",
                "ORD-888",
                "{\"orderNumber\":\"ORD-888\"}"
        );

        when(outboxRepository.findPendingEvents(eq(OutboxStatus.PENDING), any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(List.of(outbox));

        CompletableFuture<SendResult<String, String>> failedFuture = new CompletableFuture<>();
        failedFuture.completeExceptionally(new RuntimeException("Kafka broker unavailable"));

        when(kafkaTemplate.send(any(ProducerRecord.class)))
                .thenReturn(failedFuture);

        worker.processOutbox();

        assertThat(outbox.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(outbox.getRetryCount()).isEqualTo(1);
        assertThat(outbox.getLastError()).contains("Kafka broker unavailable");
        assertThat(outbox.getNextAttemptAt()).isAfter(LocalDateTime.now());
        verify(outboxRepository, times(1)).save(outbox);
    }

    @Test
    @DisplayName("Outbox Worker: ORDER_CANCELLED event routes to order-cancelled topic")
    void testProcessOutbox_OrderCancelled_RoutesToOrderCancelledTopic() {
        OrderOutbox outbox = OrderOutbox.create(
                "evt-789",
                "ORDER_CANCELLED",
                "ORD-777",
                "{\"orderNumber\":\"ORD-777\",\"cancelReason\":\"Customer cancelled\"}"
        );

        when(outboxRepository.findPendingEvents(eq(OutboxStatus.PENDING), any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(List.of(outbox));

        CompletableFuture<SendResult<String, String>> future = CompletableFuture.completedFuture(mock(SendResult.class));
        when(kafkaTemplate.send(any(ProducerRecord.class))).thenReturn(future);

        worker.processOutbox();

        assertThat(outbox.getStatus()).isEqualTo(OutboxStatus.SENT);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<ProducerRecord<String, String>> recordCaptor = ArgumentCaptor.forClass(ProducerRecord.class);
        verify(kafkaTemplate).send(recordCaptor.capture());

        ProducerRecord<String, String> record = recordCaptor.getValue();
        assertThat(record.topic()).isEqualTo("shopverse.order.cancelled");
        assertThat(record.key()).isEqualTo("ORD-777");
    }
}
