package com.shopverse.aiservice.tool.admin;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.health.actuate.endpoint.HealthEndpoint;
import org.springframework.boot.health.actuate.endpoint.HealthTestHelper;
import org.springframework.boot.health.contributor.Status;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ActuatorHealthToolTest {

    @Mock
    private HealthEndpoint healthEndpoint;

    private ActuatorHealthTool tool;

    @BeforeEach
    void setUp() {
        tool = new ActuatorHealthTool(healthEndpoint);
    }

    @Test
    @DisplayName("Should return overall application health status")
    void checkHealth_overallHealth_UP() {
        when(healthEndpoint.health()).thenReturn(HealthTestHelper.upDescriptor());

        String result = tool.checkHealth(null);

        assertThat(result).isEqualTo("Application Health Status: UP");
    }

    @Test
    @DisplayName("Should return specific component health status")
    void checkHealth_specificComponent_db() {
        when(healthEndpoint.healthForPath("db")).thenReturn(HealthTestHelper.descriptorWithStatus(Status.UP));

        String result = tool.checkHealth("db");

        assertThat(result).isEqualTo("Component 'db' Status: UP");
    }

    @Test
    @DisplayName("Should handle missing component in registry")
    void checkHealth_missingComponent() {
        when(healthEndpoint.healthForPath("nonexistent")).thenReturn(null);

        String result = tool.checkHealth("nonexistent");

        assertThat(result).isEqualTo("Component 'nonexistent' not found in health registry.");
    }

    @Test
    @DisplayName("Should handle exceptions gracefully")
    void checkHealth_exceptionHandled() {
        when(healthEndpoint.health()).thenThrow(new RuntimeException("Actuator endpoint error"));

        String result = tool.checkHealth("");

        assertThat(result).contains("Unable to determine Actuator health status: Actuator endpoint error");
    }
}
