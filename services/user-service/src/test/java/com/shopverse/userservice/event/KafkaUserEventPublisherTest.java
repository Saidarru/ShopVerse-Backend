package com.shopverse.userservice.event;

import com.shopverse.userservice.config.CorrelationIdFilter;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class KafkaUserEventPublisherTest {

    @Mock
    private ObjectProvider<KafkaTemplate<String, Object>> kafkaTemplateProvider;

    @Mock
    private KafkaTemplate<String, Object> kafkaTemplate;

    @AfterEach
    void tearDown() {
        MDC.clear();
    }

    @Test
    @DisplayName("publishUserRegistered: when kafka is disabled, does not interact with KafkaTemplate")
    void publishUserRegistered_WhenKafkaDisabled_DoesNothing() {
        KafkaUserEventPublisher publisher = new KafkaUserEventPublisher(
                kafkaTemplateProvider,
                false,
                "shopverse.user.registered"
        );

        UserRegisteredInternalEvent event = new UserRegisteredInternalEvent(42L, "Alice", "alice@example.com");
        assertThatCode(() -> publisher.publishUserRegistered(event)).doesNotThrowAnyException();

        verifyNoInteractions(kafkaTemplateProvider);
    }

    @Test
    @DisplayName("publishUserRegistered: when kafka is enabled, publishes event with correct payload and correlation headers")
    void publishUserRegistered_WhenKafkaEnabled_PublishesPayload() {
        when(kafkaTemplateProvider.getIfAvailable()).thenReturn(kafkaTemplate);

        RecordMetadata metadata = new RecordMetadata(new TopicPartition("shopverse.user.registered", 0), 0, 0, 0, 0, 0);
        SendResult<String, Object> sendResult = new SendResult<>(null, metadata);
        CompletableFuture<SendResult<String, Object>> future = CompletableFuture.completedFuture(sendResult);

        when(kafkaTemplate.send(any(ProducerRecord.class))).thenReturn(future);

        MDC.put(CorrelationIdFilter.MDC_CORRELATION_ID, "test-corr-12345");
        MDC.put(CorrelationIdFilter.MDC_TRACE_ID, "4bf92f3577b34da6a3ce929d0e0e4736");

        KafkaUserEventPublisher publisher = new KafkaUserEventPublisher(
                kafkaTemplateProvider,
                true,
                "shopverse.user.registered"
        );

        UserRegisteredInternalEvent event = new UserRegisteredInternalEvent(42L, "Alice", "alice@example.com");
        publisher.publishUserRegistered(event);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<ProducerRecord<String, Object>> recordCaptor = ArgumentCaptor.forClass(ProducerRecord.class);
        verify(kafkaTemplate).send(recordCaptor.capture());

        ProducerRecord<String, Object> sentRecord = recordCaptor.getValue();
        assertThat(sentRecord.topic()).isEqualTo("shopverse.user.registered");
        assertThat(sentRecord.key()).isEqualTo("42");

        UserRegisteredEvent payload = (UserRegisteredEvent) sentRecord.value();
        assertThat(payload.userId()).isEqualTo(42L);
        assertThat(payload.name()).isEqualTo("Alice");
        assertThat(payload.email()).isEqualTo("alice@example.com");
        assertThat(payload.eventType()).isEqualTo("USER_REGISTERED");
        assertThat(payload.eventId()).isNotBlank();
        assertThat(payload.occurredAt()).isNotNull();

        // Verify Correlation ID and traceparent headers
        byte[] corrHeader = sentRecord.headers().lastHeader(CorrelationIdFilter.CORRELATION_ID_HEADER).value();
        assertThat(new String(corrHeader, StandardCharsets.UTF_8)).isEqualTo("test-corr-12345");

        byte[] traceHeader = sentRecord.headers().lastHeader(CorrelationIdFilter.TRACEPARENT_HEADER).value();
        assertThat(new String(traceHeader, StandardCharsets.UTF_8)).startsWith("00-4bf92f3577b34da6a3ce929d0e0e4736-");
    }

    @Test
    @DisplayName("publishUserRegistered: when kafka send fails asynchronously, logs error without throwing exception")
    void publishUserRegistered_WhenKafkaSendFails_DoesNotThrow() {
        when(kafkaTemplateProvider.getIfAvailable()).thenReturn(kafkaTemplate);

        CompletableFuture<SendResult<String, Object>> future = new CompletableFuture<>();
        future.completeExceptionally(new RuntimeException("Kafka broker unreachable"));

        when(kafkaTemplate.send(any(ProducerRecord.class))).thenReturn(future);

        KafkaUserEventPublisher publisher = new KafkaUserEventPublisher(
                kafkaTemplateProvider,
                true,
                "shopverse.user.registered"
        );

        UserRegisteredInternalEvent event = new UserRegisteredInternalEvent(99L, "Bob", "bob@example.com");
        assertThatCode(() -> publisher.publishUserRegistered(event)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("publishUserRegistered: when KafkaTemplate bean is null, handles safely without throwing")
    void publishUserRegistered_WhenTemplateBeanNull_HandlesSafely() {
        when(kafkaTemplateProvider.getIfAvailable()).thenReturn(null);

        KafkaUserEventPublisher publisher = new KafkaUserEventPublisher(
                kafkaTemplateProvider,
                true,
                "shopverse.user.registered"
        );

        UserRegisteredInternalEvent event = new UserRegisteredInternalEvent(100L, "Charlie", "charlie@example.com");
        assertThatCode(() -> publisher.publishUserRegistered(event)).doesNotThrowAnyException();
    }
}
