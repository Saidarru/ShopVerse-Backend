package com.shopverse.userservice.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.userservice.config.CorrelationIdFilter;
import com.shopverse.userservice.entity.UserOutbox;
import com.shopverse.userservice.event.UserRegisteredEvent;
import com.shopverse.userservice.repository.UserOutboxRepository;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Pageable;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserOutboxPublisherWorkerTest {

    @Mock
    private UserOutboxRepository userOutboxRepository;

    @Mock
    private ObjectProvider<KafkaTemplate<String, Object>> kafkaTemplateProvider;

    @Mock
    private KafkaTemplate<String, Object> kafkaTemplate;

    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    private UserOutboxPublisherWorker worker;

    @BeforeEach
    void setUp() {
        worker = new UserOutboxPublisherWorker(
                userOutboxRepository,
                kafkaTemplateProvider,
                objectMapper,
                true,
                "shopverse.user.registered"
        );
    }

    @Test
    @DisplayName("processPendingBatch: claims lease, publishes to Kafka, receives ACK, marks SENT")
    void processPendingBatch_Success() throws Exception {
        when(kafkaTemplateProvider.getIfAvailable()).thenReturn(kafkaTemplate);

        UserRegisteredEvent domainEvent = new UserRegisteredEvent(
                "evt-worker-1",
                UserRegisteredEvent.EVENT_TYPE,
                Instant.now(),
                101L,
                "Bob Smith",
                "bob@example.com"
        );
        String payload = objectMapper.writeValueAsString(domainEvent);

        UserOutbox outbox = UserOutbox.create(
                "evt-worker-1",
                UserRegisteredEvent.EVENT_TYPE,
                "101",
                payload,
                "corr-worker-999",
                "trace-worker-888"
        );

        when(userOutboxRepository.findReadyForDispatch(any(LocalDateTime.class), any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(List.of(outbox));
        when(userOutboxRepository.claimRecord(any(), any(), any())).thenReturn(1);

        // Manually simulate PROCESSING state after claim
        UserOutbox processingOutbox = UserOutbox.create("evt-worker-1", UserRegisteredEvent.EVENT_TYPE, "101", payload, "corr-worker-999", "trace-worker-888");
        // Update status to PROCESSING as claimRecord would do
        var statusField = UserOutbox.class.getDeclaredField("status");
        statusField.setAccessible(true);
        statusField.set(processingOutbox, UserOutbox.STATUS_PROCESSING);

        when(userOutboxRepository.findById(any())).thenReturn(Optional.of(processingOutbox));

        RecordMetadata metadata = new RecordMetadata(new TopicPartition("shopverse.user.registered", 0), 0, 0, 0, 0, 0);
        SendResult<String, Object> sendResult = new SendResult<>(null, metadata);
        when(kafkaTemplate.send(any(ProducerRecord.class))).thenReturn(CompletableFuture.completedFuture(sendResult));

        int processed = worker.processPendingBatch();

        assertThat(processed).isEqualTo(1);
        assertThat(processingOutbox.getStatus()).isEqualTo(UserOutbox.STATUS_SENT);
        assertThat(processingOutbox.getProcessedAt()).isNotNull();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<ProducerRecord<String, Object>> recordCaptor = ArgumentCaptor.forClass(ProducerRecord.class);
        verify(kafkaTemplate).send(recordCaptor.capture());

        ProducerRecord<String, Object> sentRecord = recordCaptor.getValue();
        assertThat(sentRecord.topic()).isEqualTo("shopverse.user.registered");
        assertThat(sentRecord.key()).isEqualTo("101");
        assertThat(sentRecord.value()).isInstanceOf(UserRegisteredEvent.class);

        byte[] corrHeader = sentRecord.headers().lastHeader(CorrelationIdFilter.CORRELATION_ID_HEADER).value();
        assertThat(new String(corrHeader, StandardCharsets.UTF_8)).isEqualTo("corr-worker-999");
    }

    @Test
    @DisplayName("processPendingBatch: skips record if claimRecord returns 0 (claimed concurrently)")
    void processPendingBatch_ConcurrentClaim_SkipsRecord() {
        when(kafkaTemplateProvider.getIfAvailable()).thenReturn(kafkaTemplate);

        UserOutbox outbox = UserOutbox.create("evt-2", UserRegisteredEvent.EVENT_TYPE, "102", "{}", null, null);
        when(userOutboxRepository.findReadyForDispatch(any(), any(), any())).thenReturn(List.of(outbox));
        when(userOutboxRepository.claimRecord(any(), any(), any())).thenReturn(0);

        int processed = worker.processPendingBatch();

        assertThat(processed).isEqualTo(0);
        verify(kafkaTemplate, never()).send(any(ProducerRecord.class));
    }

    @Test
    @DisplayName("processPendingBatch: on Kafka failure, increments retry count, sets backoff, and keeps eventId/payload intact")
    void processPendingBatch_KafkaSendFailure_RecordsBackoff() throws Exception {
        when(kafkaTemplateProvider.getIfAvailable()).thenReturn(kafkaTemplate);

        UserRegisteredEvent domainEvent = new UserRegisteredEvent("evt-3", UserRegisteredEvent.EVENT_TYPE, Instant.now(), 103L, "Carol", "carol@example.com");
        String payload = objectMapper.writeValueAsString(domainEvent);

        UserOutbox processingOutbox = UserOutbox.create("evt-3", UserRegisteredEvent.EVENT_TYPE, "103", payload, null, null);
        var statusField = UserOutbox.class.getDeclaredField("status");
        statusField.setAccessible(true);
        statusField.set(processingOutbox, UserOutbox.STATUS_PROCESSING);

        when(userOutboxRepository.findReadyForDispatch(any(), any(), any())).thenReturn(List.of(processingOutbox));
        when(userOutboxRepository.claimRecord(any(), any(), any())).thenReturn(1);
        when(userOutboxRepository.findById(any())).thenReturn(Optional.of(processingOutbox));

        CompletableFuture<SendResult<String, Object>> failedFuture = new CompletableFuture<>();
        failedFuture.completeExceptionally(new RuntimeException("Kafka Broker Unavailable"));
        when(kafkaTemplate.send(any(ProducerRecord.class))).thenReturn(failedFuture);

        int processed = worker.processPendingBatch();

        assertThat(processed).isEqualTo(0);
        assertThat(processingOutbox.getStatus()).isEqualTo(UserOutbox.STATUS_PENDING);
        assertThat(processingOutbox.getRetryCount()).isEqualTo(1);
        assertThat(processingOutbox.getLastError()).contains("Kafka Broker Unavailable");
        assertThat(processingOutbox.getEventId()).isEqualTo("evt-3");
        assertThat(processingOutbox.getPayload()).isEqualTo(payload);

        verify(userOutboxRepository).save(processingOutbox);
    }

    @Test
    @DisplayName("processPendingBatch: when retry count reaches 10, marks record FAILED")
    void processPendingBatch_MaxRetriesExceeded_MarksFailed() throws Exception {
        when(kafkaTemplateProvider.getIfAvailable()).thenReturn(kafkaTemplate);

        UserRegisteredEvent domainEvent = new UserRegisteredEvent("evt-4", UserRegisteredEvent.EVENT_TYPE, Instant.now(), 104L, "Dan", "dan@example.com");
        String payload = objectMapper.writeValueAsString(domainEvent);

        UserOutbox processingOutbox = UserOutbox.create("evt-4", UserRegisteredEvent.EVENT_TYPE, "104", payload, null, null);
        var statusField = UserOutbox.class.getDeclaredField("status");
        statusField.setAccessible(true);
        statusField.set(processingOutbox, UserOutbox.STATUS_PROCESSING);
        var retryField = UserOutbox.class.getDeclaredField("retryCount");
        retryField.setAccessible(true);
        retryField.set(processingOutbox, 9); // 9th attempt failing -> 10th attempt = FAILED

        when(userOutboxRepository.findReadyForDispatch(any(), any(), any())).thenReturn(List.of(processingOutbox));
        when(userOutboxRepository.claimRecord(any(), any(), any())).thenReturn(1);
        when(userOutboxRepository.findById(any())).thenReturn(Optional.of(processingOutbox));

        CompletableFuture<SendResult<String, Object>> failedFuture = new CompletableFuture<>();
        failedFuture.completeExceptionally(new RuntimeException("Permanent Broker Connection Refused"));
        when(kafkaTemplate.send(any(ProducerRecord.class))).thenReturn(failedFuture);

        worker.processPendingBatch();

        assertThat(processingOutbox.getStatus()).isEqualTo(UserOutbox.STATUS_FAILED);
        assertThat(processingOutbox.getRetryCount()).isEqualTo(10);
    }

    @Test
    @DisplayName("processPendingBatch: when kafka is disabled, skips sweep immediately")
    void processPendingBatch_WhenKafkaDisabled_Skips() {
        UserOutboxPublisherWorker disabledWorker = new UserOutboxPublisherWorker(
                userOutboxRepository,
                kafkaTemplateProvider,
                objectMapper,
                false,
                "shopverse.user.registered"
        );

        int processed = disabledWorker.processPendingBatch();

        assertThat(processed).isEqualTo(0);
        verifyNoInteractions(userOutboxRepository);
    }
}

