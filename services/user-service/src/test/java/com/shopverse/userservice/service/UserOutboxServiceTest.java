package com.shopverse.userservice.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.userservice.config.CorrelationIdFilter;
import com.shopverse.userservice.entity.UserOutbox;
import com.shopverse.userservice.event.UserRegisteredEvent;
import com.shopverse.userservice.repository.UserOutboxRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserOutboxServiceTest {

    @Mock
    private UserOutboxRepository userOutboxRepository;

    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    private UserOutboxService userOutboxService;

    @BeforeEach
    void setUp() {
        userOutboxService = new UserOutboxService(userOutboxRepository, objectMapper);
        MDC.clear();
    }

    @AfterEach
    void tearDown() {
        MDC.clear();
    }

    @Test
    @DisplayName("scheduleUserRegistered: creates outbox record with payload, correlation headers, and PENDING status")
    void scheduleUserRegistered_Success() throws Exception {
        MDC.put(CorrelationIdFilter.MDC_CORRELATION_ID, "corr-test-123");
        MDC.put(CorrelationIdFilter.MDC_TRACE_ID, "trace-test-456");

        when(userOutboxRepository.existsByAggregateIdAndEventType("10", UserRegisteredEvent.EVENT_TYPE)).thenReturn(false);
        when(userOutboxRepository.save(any(UserOutbox.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UserOutbox result = userOutboxService.scheduleUserRegistered(10L, "Alice User", "alice@example.com");

        assertThat(result).isNotNull();
        assertThat(result.getAggregateId()).isEqualTo("10");
        assertThat(result.getEventType()).isEqualTo(UserRegisteredEvent.EVENT_TYPE);
        assertThat(result.getStatus()).isEqualTo(UserOutbox.STATUS_PENDING);
        assertThat(result.getRetryCount()).isEqualTo(0);
        assertThat(result.getCorrelationId()).isEqualTo("corr-test-123");
        assertThat(result.getTraceId()).isEqualTo("trace-test-456");
        assertThat(result.getEventId()).isNotBlank();

        // Verify deserialization of stored payload
        UserRegisteredEvent payload = objectMapper.readValue(result.getPayload(), UserRegisteredEvent.class);
        assertThat(payload.userId()).isEqualTo(10L);
        assertThat(payload.name()).isEqualTo("Alice User");
        assertThat(payload.email()).isEqualTo("alice@example.com");
        assertThat(payload.eventId()).isEqualTo(result.getEventId());

        ArgumentCaptor<UserOutbox> captor = ArgumentCaptor.forClass(UserOutbox.class);
        verify(userOutboxRepository).save(captor.capture());
        assertThat(captor.getValue().getAggregateId()).isEqualTo("10");
    }

    @Test
    @DisplayName("scheduleUserRegistered: duplicate call for existing registration does not create duplicate outbox record")
    void scheduleUserRegistered_DuplicateRegistration_NoDuplicateRecord() {
        when(userOutboxRepository.existsByAggregateIdAndEventType("10", UserRegisteredEvent.EVENT_TYPE)).thenReturn(true);
        UserOutbox existing = UserOutbox.create("evt-10", UserRegisteredEvent.EVENT_TYPE, "10", "{}", null, null);
        when(userOutboxRepository.findByEventId("10")).thenReturn(Optional.of(existing));

        UserOutbox result = userOutboxService.scheduleUserRegistered(10L, "Alice User", "alice@example.com");

        assertThat(result).isEqualTo(existing);
        verify(userOutboxRepository, never()).save(any(UserOutbox.class));
    }
}

