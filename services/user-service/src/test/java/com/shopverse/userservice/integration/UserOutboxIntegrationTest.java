package com.shopverse.userservice.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.userservice.dto.UserRegistrationRequest;
import com.shopverse.userservice.dto.UserResponse;
import com.shopverse.userservice.entity.UserOutbox;
import com.shopverse.userservice.repository.UserOutboxRepository;
import com.shopverse.userservice.repository.UserRepository;
import com.shopverse.userservice.service.UserOutboxPublisherWorker;
import com.shopverse.userservice.service.UserService;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@SpringBootTest
@ActiveProfiles("test")
class UserOutboxIntegrationTest {

    @Autowired
    private UserService userService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private UserOutboxRepository userOutboxRepository;

    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    @BeforeEach
    void setUp() {
        userOutboxRepository.deleteAll();
        userRepository.deleteAll();
    }

    @org.junit.jupiter.api.AfterEach
    void tearDown() {
        userOutboxRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    @DisplayName("User registration commits user and outbox record atomically; remains pending when Kafka is offline")
    void testRegistration_CommitsUserAndOutboxAtomically() {
        UserRegistrationRequest request = new UserRegistrationRequest(
                "Transactional Alice",
                "alice.trans@example.com",
                "+1-555-9001",
                "SecurePassword123!"
        );

        // Registration executes without live Kafka broker
        UserResponse response = userService.registerUser(request);

        assertThat(response).isNotNull();
        assertThat(response.id()).isNotNull();

        // Verify User committed in database
        assertThat(userRepository.findByEmail("alice.trans@example.com")).isPresent();

        // Verify UserOutbox record committed in database with PENDING status
        List<UserOutbox> outboxList = userOutboxRepository.findByStatusOrderByCreatedAtDesc(UserOutbox.STATUS_PENDING);
        assertThat(outboxList).hasSize(1);

        UserOutbox outbox = outboxList.get(0);
        assertThat(outbox.getAggregateId()).isEqualTo(String.valueOf(response.id()));
        assertThat(outbox.getStatus()).isEqualTo(UserOutbox.STATUS_PENDING);
        assertThat(outbox.getRetryCount()).isEqualTo(0);
        assertThat(outbox.getPayload()).contains("alice.trans@example.com");
    }

    @Test
    @DisplayName("Worker publishes pending outbox event upon Kafka restoration and marks SENT on ACK")
    void testWorker_PublishesPendingEventOnKafkaRestoration() {
        UserRegistrationRequest request = new UserRegistrationRequest(
                "Restored Bob",
                "bob.restored@example.com",
                "+1-555-9002",
                "SecurePassword123!"
        );
        UserResponse response = userService.registerUser(request);

        // Mock restored Kafka broker
        @SuppressWarnings("unchecked")
        KafkaTemplate<String, Object> mockKafkaTemplate = mock(KafkaTemplate.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<KafkaTemplate<String, Object>> mockProvider = mock(ObjectProvider.class);
        when(mockProvider.getIfAvailable()).thenReturn(mockKafkaTemplate);

        RecordMetadata metadata = new RecordMetadata(new TopicPartition("shopverse.user.registered", 0), 0, 0, 0, 0, 0);
        SendResult<String, Object> sendResult = new SendResult<>(null, metadata);
        when(mockKafkaTemplate.send(any(ProducerRecord.class))).thenReturn(CompletableFuture.completedFuture(sendResult));

        UserOutboxPublisherWorker worker = new UserOutboxPublisherWorker(
                userOutboxRepository,
                mockProvider,
                objectMapper,
                true,
                "shopverse.user.registered"
        );

        int processed = worker.processPendingBatch();
        assertThat(processed).isEqualTo(1);

        // Verify outbox status transitioned to SENT
        List<UserOutbox> sentList = userOutboxRepository.findByStatusOrderByCreatedAtDesc(UserOutbox.STATUS_SENT);
        assertThat(sentList).hasSize(1);
        UserOutbox sentOutbox = sentList.get(0);
        assertThat(sentOutbox.getAggregateId()).isEqualTo(String.valueOf(response.id()));
        assertThat(sentOutbox.getProcessedAt()).isNotNull();
    }

    @Test
    @DisplayName("Worker recovers stale PROCESSING records after simulated worker crash")
    void testWorker_RecoversStaleProcessingRecords() {
        UserRegistrationRequest request = new UserRegistrationRequest(
                "Crashed Worker Charlie",
                "charlie.crash@example.com",
                "+1-555-9003",
                "SecurePassword123!"
        );
        UserResponse response = userService.registerUser(request);

        UserOutbox outbox = userOutboxRepository.findAll().get(0);

        // Simulate crash: outbox record was claimed into PROCESSING but worker crashed 5 minutes ago
        userOutboxRepository.claimRecord(outbox.getId(), LocalDateTime.now(), LocalDateTime.now().minusMinutes(5));

        // Stale record should be reclaimed and published
        @SuppressWarnings("unchecked")
        KafkaTemplate<String, Object> mockKafkaTemplate = mock(KafkaTemplate.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<KafkaTemplate<String, Object>> mockProvider = mock(ObjectProvider.class);
        when(mockProvider.getIfAvailable()).thenReturn(mockKafkaTemplate);

        RecordMetadata metadata = new RecordMetadata(new TopicPartition("shopverse.user.registered", 0), 0, 0, 0, 0, 0);
        SendResult<String, Object> sendResult = new SendResult<>(null, metadata);
        when(mockKafkaTemplate.send(any(ProducerRecord.class))).thenReturn(CompletableFuture.completedFuture(sendResult));

        UserOutboxPublisherWorker worker = new UserOutboxPublisherWorker(
                userOutboxRepository,
                mockProvider,
                objectMapper,
                true,
                "shopverse.user.registered"
        );

        int processed = worker.processPendingBatch();
        assertThat(processed).isEqualTo(1);

        UserOutbox updated = userOutboxRepository.findById(outbox.getId()).orElseThrow();
        assertThat(updated.getStatus()).isEqualTo(UserOutbox.STATUS_SENT);
    }
}

