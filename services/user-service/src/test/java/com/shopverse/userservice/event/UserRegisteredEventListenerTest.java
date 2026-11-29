package com.shopverse.userservice.event;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatCode;

@ExtendWith(MockitoExtension.class)
class UserRegisteredEventListenerTest {

    @InjectMocks
    private UserRegisteredEventListener listener;

    @Test
    @DisplayName("onUserRegistered: consumes internal event safely without throwing")
    void onUserRegistered_ConsumesSafely() {
        UserRegisteredInternalEvent event = new UserRegisteredInternalEvent(55L, "Dave", "dave@example.com");

        assertThatCode(() -> listener.onUserRegistered(event)).doesNotThrowAnyException();
    }
}
