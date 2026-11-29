package com.shopverse.notificationservice.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.header.internals.RecordHeaders;
import org.apache.kafka.common.record.TimestampType;
import org.apache.kafka.common.serialization.Deserializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.listener.MessageListenerContainer;
import org.springframework.kafka.support.SendResult;
import org.springframework.mail.MailSendException;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class KafkaRetryAndDltTest {

    @Mock
    private KafkaOperations<Object, Object> kafkaOperations;

    @Mock
    private ObjectProvider<KafkaOperations<Object, Object>> kafkaOperationsProvider;

    @Mock
    private Consumer<?, ?> consumer;

    @Mock
    private MessageListenerContainer container;

    private DefaultErrorHandler errorHandler;

    private final ConsumerRecord<Object, Object> sampleRecord = new ConsumerRecord<>(
            "shopverse.user.registered",
            0,
            123L,
            1000L,
            TimestampType.CREATE_TIME,
            0,
            0,
            "100",
            "{\"eventId\":\"evt-dlt-1\",\"userId\":100}",
            new RecordHeaders(),
            Optional.empty()
    );

    @BeforeEach
    void setUp() {
        when(kafkaOperationsProvider.getIfAvailable()).thenReturn(kafkaOperations);
        KafkaConsumerConfig config = new KafkaConsumerConfig();
        errorHandler = config.defaultErrorHandler(kafkaOperationsProvider);
    }

    @Test
    @DisplayName("Non-recoverable validation errors (IllegalArgumentException) are not retried and route directly to DLT")
    void nonRetryableError_RoutesDirectlyToDltWithoutRetries() {
        when(kafkaOperations.send(any(ProducerRecord.class)))
                .thenReturn(CompletableFuture.completedFuture(mock(SendResult.class)));

        IllegalArgumentException nonRetryable = new IllegalArgumentException("Malformed payload");

        errorHandler.handleOne(nonRetryable, sampleRecord, consumer, container);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<ProducerRecord<Object, Object>> captor = ArgumentCaptor.forClass(ProducerRecord.class);
        verify(kafkaOperations, times(1)).send(captor.capture());

        ProducerRecord<Object, Object> dltRecord = captor.getValue();
        assertThat(dltRecord.topic()).isEqualTo("shopverse.user.registered.DLT");
        assertThat(dltRecord.key()).isEqualTo("100");
    }

    @Test
    @DisplayName("Transient exceptions (MailSendException) are retried 3 times before publishing to DLT")
    void transientError_RetriesBeforePublishingToDlt() {
        when(kafkaOperations.send(any(ProducerRecord.class)))
                .thenReturn(CompletableFuture.completedFuture(mock(SendResult.class)));

        MailSendException transientException = new MailSendException("SMTP server connection timeout");

        // Attempt 1 (Retry 1)
        errorHandler.handleOne(transientException, sampleRecord, consumer, container);
        verify(kafkaOperations, never()).send(any(ProducerRecord.class));

        // Attempt 2 (Retry 2)
        errorHandler.handleOne(transientException, sampleRecord, consumer, container);
        verify(kafkaOperations, never()).send(any(ProducerRecord.class));

        // Attempt 3 (Retry 3)
        errorHandler.handleOne(transientException, sampleRecord, consumer, container);
        verify(kafkaOperations, never()).send(any(ProducerRecord.class));

        // Attempt 4 (Exhausted -> Publishes to DLT)
        errorHandler.handleOne(transientException, sampleRecord, consumer, container);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<ProducerRecord<Object, Object>> captor = ArgumentCaptor.forClass(ProducerRecord.class);
        verify(kafkaOperations, times(1)).send(captor.capture());

        ProducerRecord<Object, Object> dltRecord = captor.getValue();
        assertThat(dltRecord.topic()).isEqualTo("shopverse.user.registered.DLT");
        assertThat(dltRecord.key()).isEqualTo("100");
    }

    @Test
    @DisplayName("DLT publishing failure is not silently discarded: throws exception so error remains visible and uncommitted")
    void dltPublishingFailure_ThrowsExceptionAndIsNotSilentlyDiscarded() {
        CompletableFuture<SendResult<Object, Object>> failedFuture = new CompletableFuture<>();
        failedFuture.completeExceptionally(new RuntimeException("DLT Kafka broker down"));
        when(kafkaOperations.send(any(ProducerRecord.class))).thenReturn(failedFuture);

        IllegalArgumentException nonRetryable = new IllegalArgumentException("Validation failed");

        assertThatThrownBy(() -> errorHandler.handleRemaining(nonRetryable, java.util.List.of(sampleRecord), consumer, container))
                .isNotNull();

        verify(kafkaOperations).send(any(ProducerRecord.class));
    }

    @Test
    @DisplayName("orderCreatedKafkaListenerContainerFactory strips conflicting spring.json.* properties before configuring ErrorHandlingDeserializer")
    void orderCreatedFactoryDoesNotFailOnSharedSpringJsonProperties() {
        Map<String, Object> baseProps = Map.of(
                "bootstrap.servers", "localhost:9092",
                "group.id", "shopverse-notification-group",
                "spring.json.trusted.packages", "*",
                "spring.json.use.type.headers", false,
                "spring.json.value.default.type", "com.shopverse.notificationservice.event.UserRegisteredEvent"
        );
        ConsumerFactory<Object, Object> sharedFactory = new DefaultKafkaConsumerFactory<>(baseProps);
        KafkaConsumerConfig config = new KafkaConsumerConfig();
        ConcurrentKafkaListenerContainerFactory<String, ?> factory = config.orderCreatedKafkaListenerContainerFactory(
                sharedFactory, errorHandler, new ObjectMapper(), true
        );

        ConsumerFactory<?, ?> cf = factory.getConsumerFactory();
        assertThat(cf.getConfigurationProperties().keySet())
                .noneMatch(k -> k.startsWith("spring.json.") || k.startsWith("spring.deserializer."));

        try (Deserializer<?> valueDeserializer = cf.getValueDeserializer()) {
            valueDeserializer.configure(cf.getConfigurationProperties(), false);
        }
    }
}

