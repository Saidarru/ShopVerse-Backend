package com.shopverse.notificationservice.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.notificationservice.event.OrderCancelledEvent;
import com.shopverse.notificationservice.event.OrderCreatedEvent;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.listener.ConsumerRecordRecoverer;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.serializer.DeserializationException;
import org.springframework.kafka.support.serializer.ErrorHandlingDeserializer;
import org.springframework.kafka.support.serializer.JsonDeserializer;
import org.springframework.kafka.support.serializer.JsonSerializer;
import org.springframework.util.backoff.FixedBackOff;

import java.util.HashMap;
import java.util.Map;

/**
 * Kafka consumer error handling, container factories, producer configuration, and bounded retry configuration.
 * Configures 3 bounded retries with 1-second intervals for transient failures,
 * followed by Dead Letter Topic publication with fail-if-error guarantee.
 */
@Configuration
public class KafkaConsumerConfig {

    private static final Logger log = LoggerFactory.getLogger(KafkaConsumerConfig.class);

    @Bean
    @ConditionalOnMissingBean(ProducerFactory.class)
    public ProducerFactory<Object, Object> kafkaProducerFactory(
            @Value("${spring.kafka.producer.bootstrap-servers:${spring.kafka.bootstrap-servers:localhost:9092}}") String bootstrapServers) {
        Map<String, Object> props = new HashMap<>();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, JsonSerializer.class);
        props.put(ProducerConfig.ACKS_CONFIG, "all");
        return new DefaultKafkaProducerFactory<>(props);
    }

    @Bean
    @ConditionalOnMissingBean(KafkaTemplate.class)
    public KafkaTemplate<Object, Object> kafkaTemplate(ProducerFactory<Object, Object> producerFactory) {
        return new KafkaTemplate<>(producerFactory);
    }

    @Bean
    public DefaultErrorHandler defaultErrorHandler(ObjectProvider<KafkaOperations<Object, Object>> kafkaOperationsProvider) {
        KafkaOperations<Object, Object> operations = kafkaOperationsProvider.getIfAvailable();

        ConsumerRecordRecoverer recoverer;
        if (operations != null) {
            log.info("Configuring DeadLetterPublishingRecoverer to route exhausted messages to DLT topic.");
            DeadLetterPublishingRecoverer dltRecoverer = new DeadLetterPublishingRecoverer(
                    operations,
                    (record, ex) -> new TopicPartition(record.topic() + ".DLT", record.partition())
            );
            // Ensure DLT publishing errors are never silently discarded
            dltRecoverer.setFailIfSendResultIsError(true);
            recoverer = dltRecoverer;
        } else {
            log.info("KafkaOperations unavailable for DLT. Using logging consumer record recoverer.");
            recoverer = (record, exception) -> log.error(
                    "Exhausted retries for message on topic={}, partition={}, offset={}, key={}: {}",
                    record.topic(), record.partition(), record.offset(), record.key(), exception.getMessage());
        }

        // Bounded retry: 3 attempts with 1000ms delay between attempts
        FixedBackOff backOff = new FixedBackOff(1000L, 3L);
        DefaultErrorHandler errorHandler = new DefaultErrorHandler(recoverer, backOff);

        // Do not retry on non-recoverable, validation, or malformed payload errors
        errorHandler.addNotRetryableExceptions(IllegalArgumentException.class);
        errorHandler.addNotRetryableExceptions(IllegalStateException.class);
        errorHandler.addNotRetryableExceptions(DeserializationException.class);

        return errorHandler;
    }

    /**
     * Dedicated container factory for {@link OrderCreatedEvent} messages.
     * Uses {@link ErrorHandlingDeserializer} wrapping {@link JsonDeserializer}
     * so malformed JSON payloads are gracefully delegated to the {@link DefaultErrorHandler}
     * rather than terminating the Kafka listener container.
     */
    @Bean(name = "orderCreatedKafkaListenerContainerFactory")
    public ConcurrentKafkaListenerContainerFactory<String, OrderCreatedEvent> orderCreatedKafkaListenerContainerFactory(
            ConsumerFactory<Object, Object> consumerFactory,
            DefaultErrorHandler defaultErrorHandler,
            ObjectMapper objectMapper,
            @Value("${spring.kafka.listener.auto-startup:true}") boolean autoStartup) {
        ConcurrentKafkaListenerContainerFactory<String, OrderCreatedEvent> factory =
                new ConcurrentKafkaListenerContainerFactory<>();
        factory.setAutoStartup(autoStartup);

        JsonDeserializer<OrderCreatedEvent> jsonDeserializer = new JsonDeserializer<>(OrderCreatedEvent.class, objectMapper);
        jsonDeserializer.addTrustedPackages("*");
        jsonDeserializer.setUseTypeHeaders(false);

        ErrorHandlingDeserializer<OrderCreatedEvent> errorHandlingDeserializer =
                new ErrorHandlingDeserializer<>(jsonDeserializer);

        Map<String, Object> props = new HashMap<>(consumerFactory.getConfigurationProperties());
        // JsonDeserializer above is configured via setters; clear spring.json.* properties copied from the shared
        // ConsumerFactory so Spring Kafka does not reject setter+property dual configuration when starting the listener.
        props.keySet().removeIf(key -> key.startsWith("spring.json.") || key.startsWith("spring.deserializer."));

        DefaultKafkaConsumerFactory<String, OrderCreatedEvent> cf =
                new DefaultKafkaConsumerFactory<>(
                        props,
                        new StringDeserializer(),
                        errorHandlingDeserializer
                );

        factory.setConsumerFactory(cf);
        factory.setCommonErrorHandler(defaultErrorHandler);
        return factory;
    }

    /**
     * Dedicated container factory for {@link OrderCancelledEvent} messages.
     */
    @Bean(name = "orderCancelledKafkaListenerContainerFactory")
    public ConcurrentKafkaListenerContainerFactory<String, OrderCancelledEvent> orderCancelledKafkaListenerContainerFactory(
            ConsumerFactory<Object, Object> consumerFactory,
            DefaultErrorHandler defaultErrorHandler,
            ObjectMapper objectMapper,
            @Value("${spring.kafka.listener.auto-startup:true}") boolean autoStartup) {
        ConcurrentKafkaListenerContainerFactory<String, OrderCancelledEvent> factory =
                new ConcurrentKafkaListenerContainerFactory<>();
        factory.setAutoStartup(autoStartup);

        JsonDeserializer<OrderCancelledEvent> jsonDeserializer = new JsonDeserializer<>(OrderCancelledEvent.class, objectMapper);
        jsonDeserializer.addTrustedPackages("*");
        jsonDeserializer.setUseTypeHeaders(false);

        ErrorHandlingDeserializer<OrderCancelledEvent> errorHandlingDeserializer =
                new ErrorHandlingDeserializer<>(jsonDeserializer);

        Map<String, Object> props = new HashMap<>(consumerFactory.getConfigurationProperties());
        props.keySet().removeIf(key -> key.startsWith("spring.json.") || key.startsWith("spring.deserializer."));

        DefaultKafkaConsumerFactory<String, OrderCancelledEvent> cf =
                new DefaultKafkaConsumerFactory<>(
                        props,
                        new StringDeserializer(),
                        errorHandlingDeserializer
                );

        factory.setConsumerFactory(cf);
        factory.setCommonErrorHandler(defaultErrorHandler);
        return factory;
    }
}
