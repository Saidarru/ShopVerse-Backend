package com.shopverse.notificationservice.consumer;

import com.shopverse.notificationservice.event.UserRegisteredEvent;
import com.shopverse.notificationservice.service.WelcomeEmailService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserRegisteredConsumerTest {

    @Mock
    private WelcomeEmailService welcomeEmailService;

    @Mock
    private DeduplicationService deduplicationService;

    @InjectMocks
    private UserRegisteredConsumer consumer;

    private final UserRegisteredEvent validEvent = new UserRegisteredEvent(
            "evt-valid-100",
            "USER_REGISTERED",
            Instant.now(),
            100L,
            "John Doe",
            "john.doe@example.com"
        );

    @Test
    @DisplayName("consume: valid new event is acquired, email is sent, and marked completed")
    void consume_ValidEvent_ProcessesSuccessfully() {
        when(deduplicationService.tryAcquire("evt-valid-100", "USER_REGISTERED")).thenReturn(true);

        consumer.consume(validEvent);

        verify(deduplicationService).tryAcquire("evt-valid-100", "USER_REGISTERED");
        verify(welcomeEmailService).sendWelcomeEmail(validEvent);
        verify(deduplicationService).markCompleted("evt-valid-100");
    }

    @Test
    @DisplayName("consume: duplicate or in-flight event is dropped without sending email")
    void consume_DuplicateEvent_Skipped() {
        when(deduplicationService.tryAcquire("evt-valid-100", "USER_REGISTERED")).thenReturn(false);

        consumer.consume(validEvent);

        verify(deduplicationService).tryAcquire("evt-valid-100", "USER_REGISTERED");
        verifyNoInteractions(welcomeEmailService);
        verify(deduplicationService, never()).markCompleted(any());
    }

    @Test
    @DisplayName("consume: email sending failure records failure in deduplication service and propagates for retry")
    void consume_EmailFailure_RecordsFailureAndThrows() {
        when(deduplicationService.tryAcquire("evt-valid-100", "USER_REGISTERED")).thenReturn(true);
        doThrow(new RuntimeException("Transient SMTP Error")).when(welcomeEmailService).sendWelcomeEmail(validEvent);

        assertThatThrownBy(() -> consumer.consume(validEvent))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("Transient SMTP Error");

        verify(deduplicationService).markFailed(eq("evt-valid-100"), contains("Transient SMTP Error"));
        verify(deduplicationService, never()).markCompleted(any());
    }

    @Test
    @DisplayName("consume: null event is discarded safely")
    void consume_NullEvent_Discarded() {
        consumer.consume(null);

        verifyNoInteractions(deduplicationService);
        verifyNoInteractions(welcomeEmailService);
    }

    @Test
    @DisplayName("consume: malformed event with blank email is discarded without sending email")
    void consume_MalformedEvent_BlankEmail_Discarded() {
        UserRegisteredEvent malformed = new UserRegisteredEvent(
                "evt-invalid-01",
                "USER_REGISTERED",
                Instant.now(),
                101L,
                "Bad User",
                "not-an-email"
        );

        consumer.consume(malformed);

        verifyNoInteractions(deduplicationService);
        verifyNoInteractions(welcomeEmailService);
    }

    @Test
    @DisplayName("consume: malformed event with zero or negative userId is discarded")
    void consume_MalformedEvent_NegativeUserId_Discarded() {
        UserRegisteredEvent malformed = new UserRegisteredEvent(
                "evt-invalid-02",
                "USER_REGISTERED",
                Instant.now(),
                -5L,
                "Bad User",
                "user@example.com"
        );

        consumer.consume(malformed);

        verifyNoInteractions(deduplicationService);
        verifyNoInteractions(welcomeEmailService);
    }
}
