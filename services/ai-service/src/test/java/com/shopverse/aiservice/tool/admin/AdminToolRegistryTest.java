package com.shopverse.aiservice.tool.admin;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(MockitoExtension.class)
class AdminToolRegistryTest {

    @Mock
    private ActuatorHealthTool actuatorHealthTool;

    @Mock
    private MicrometerMetricsTool micrometerMetricsTool;

    @Mock
    private DatabaseHealthTool databaseHealthTool;

    @Mock
    private PrometheusQueryTool prometheusQueryTool;

    @Mock
    private KafkaHealthMonitoringTool kafkaHealthMonitoringTool;

    @Mock
    private MicroserviceHealthProbeTool microserviceHealthProbeTool;

    @Mock
    private ApplicationLogSearchTool applicationLogSearchTool;

    @Mock
    private AdminBusinessOrderTool adminBusinessOrderTool;

    @Mock
    private AdminBusinessProductTool adminBusinessProductTool;

    @Mock
    private AdminBusinessPaymentTool adminBusinessPaymentTool;

    @Test
    @DisplayName("AdminToolRegistry backward compatibility with diagnostic tools only")
    void adminRegistry_providesDiagnosticTools() {
        AdminToolRegistry registry = new AdminToolRegistry(
                actuatorHealthTool,
                micrometerMetricsTool,
                databaseHealthTool,
                prometheusQueryTool,
                kafkaHealthMonitoringTool,
                microserviceHealthProbeTool,
                applicationLogSearchTool
        );

        List<Object> tools = registry.getTools();

        assertThat(tools).hasSize(7);
        assertThat(tools).containsExactly(
                actuatorHealthTool,
                micrometerMetricsTool,
                databaseHealthTool,
                prometheusQueryTool,
                kafkaHealthMonitoringTool,
                microserviceHealthProbeTool,
                applicationLogSearchTool
        );
    }

    @Test
    @DisplayName("Package D: AdminToolRegistry provides all 10 diagnostic and operational business tools")
    void adminRegistry_providesAllTenTools() {
        AdminToolRegistry registry = new AdminToolRegistry(
                actuatorHealthTool,
                micrometerMetricsTool,
                databaseHealthTool,
                prometheusQueryTool,
                kafkaHealthMonitoringTool,
                microserviceHealthProbeTool,
                applicationLogSearchTool,
                adminBusinessOrderTool,
                adminBusinessProductTool,
                adminBusinessPaymentTool
        );

        List<Object> tools = registry.getTools();

        assertThat(tools).hasSize(10);
        assertThat(tools).contains(
                adminBusinessOrderTool,
                adminBusinessProductTool,
                adminBusinessPaymentTool
        );
    }
}
