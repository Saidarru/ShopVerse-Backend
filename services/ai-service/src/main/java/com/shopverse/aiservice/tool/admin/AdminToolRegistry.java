package com.shopverse.aiservice.tool.admin;

import com.shopverse.aiservice.tool.BoundedExecutionToolCallback;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Registry providing the isolated list of administrative diagnostics tools.
 * Protected by ROLE_ADMIN access control.
 * Strictly isolated from customer assistant sessions.
 * Bounded with maximum execution steps and payload bounds (Phase 7.1).
 */
@Component
public class AdminToolRegistry {

    private final ActuatorHealthTool actuatorHealthTool;
    private final MicrometerMetricsTool micrometerMetricsTool;
    private final DatabaseHealthTool databaseHealthTool;
    private final PrometheusQueryTool prometheusQueryTool;
    private final KafkaHealthMonitoringTool kafkaHealthMonitoringTool;
    private final MicroserviceHealthProbeTool microserviceHealthProbeTool;
    private final ApplicationLogSearchTool applicationLogSearchTool;
    private final AdminBusinessOrderTool adminBusinessOrderTool;
    private final AdminBusinessProductTool adminBusinessProductTool;
    private final AdminBusinessPaymentTool adminBusinessPaymentTool;
    private final int maxExecutionSteps;
    private final int maxInputChars;
    private final int maxOutputChars;

    @org.springframework.beans.factory.annotation.Autowired
    public AdminToolRegistry(
            ActuatorHealthTool actuatorHealthTool,
            MicrometerMetricsTool micrometerMetricsTool,
            DatabaseHealthTool databaseHealthTool,
            PrometheusQueryTool prometheusQueryTool,
            KafkaHealthMonitoringTool kafkaHealthMonitoringTool,
            MicroserviceHealthProbeTool microserviceHealthProbeTool,
            ApplicationLogSearchTool applicationLogSearchTool,
            @org.springframework.beans.factory.annotation.Autowired(required = false)
            AdminBusinessOrderTool adminBusinessOrderTool,
            @org.springframework.beans.factory.annotation.Autowired(required = false)
            AdminBusinessProductTool adminBusinessProductTool,
            @org.springframework.beans.factory.annotation.Autowired(required = false)
            AdminBusinessPaymentTool adminBusinessPaymentTool,
            @Value("${shopverse.ai.tools.max-execution-steps:5}") int maxExecutionSteps,
            @Value("${shopverse.ai.tools.max-input-chars:2000}") int maxInputChars,
            @Value("${shopverse.ai.tools.max-output-chars:5000}") int maxOutputChars) {
        this.actuatorHealthTool = actuatorHealthTool;
        this.micrometerMetricsTool = micrometerMetricsTool;
        this.databaseHealthTool = databaseHealthTool;
        this.prometheusQueryTool = prometheusQueryTool;
        this.kafkaHealthMonitoringTool = kafkaHealthMonitoringTool;
        this.microserviceHealthProbeTool = microserviceHealthProbeTool;
        this.applicationLogSearchTool = applicationLogSearchTool;
        this.adminBusinessOrderTool = adminBusinessOrderTool;
        this.adminBusinessProductTool = adminBusinessProductTool;
        this.adminBusinessPaymentTool = adminBusinessPaymentTool;
        this.maxExecutionSteps = Math.max(1, maxExecutionSteps);
        this.maxInputChars = Math.max(10, maxInputChars);
        this.maxOutputChars = Math.max(20, maxOutputChars);
    }

    public AdminToolRegistry(
            ActuatorHealthTool actuatorHealthTool,
            MicrometerMetricsTool micrometerMetricsTool,
            DatabaseHealthTool databaseHealthTool,
            PrometheusQueryTool prometheusQueryTool,
            KafkaHealthMonitoringTool kafkaHealthMonitoringTool,
            MicroserviceHealthProbeTool microserviceHealthProbeTool,
            ApplicationLogSearchTool applicationLogSearchTool) {
        this(actuatorHealthTool, micrometerMetricsTool, databaseHealthTool,
                prometheusQueryTool, kafkaHealthMonitoringTool, microserviceHealthProbeTool,
                applicationLogSearchTool, null, null, null, 5, 2000, 5000);
    }

    public AdminToolRegistry(
            ActuatorHealthTool actuatorHealthTool,
            MicrometerMetricsTool micrometerMetricsTool,
            DatabaseHealthTool databaseHealthTool,
            PrometheusQueryTool prometheusQueryTool,
            KafkaHealthMonitoringTool kafkaHealthMonitoringTool,
            MicroserviceHealthProbeTool microserviceHealthProbeTool,
            ApplicationLogSearchTool applicationLogSearchTool,
            AdminBusinessOrderTool adminBusinessOrderTool,
            AdminBusinessProductTool adminBusinessProductTool,
            AdminBusinessPaymentTool adminBusinessPaymentTool) {
        this(actuatorHealthTool, micrometerMetricsTool, databaseHealthTool,
                prometheusQueryTool, kafkaHealthMonitoringTool, microserviceHealthProbeTool,
                applicationLogSearchTool, adminBusinessOrderTool, adminBusinessProductTool,
                adminBusinessPaymentTool, 5, 2000, 5000);
    }

    private List<Object> collectConfiguredTools() {
        List<Object> tools = new java.util.ArrayList<>(List.of(
                actuatorHealthTool,
                micrometerMetricsTool,
                databaseHealthTool,
                prometheusQueryTool,
                kafkaHealthMonitoringTool,
                microserviceHealthProbeTool,
                applicationLogSearchTool
        ));
        if (adminBusinessOrderTool != null) {
            tools.add(adminBusinessOrderTool);
        }
        if (adminBusinessProductTool != null) {
            tools.add(adminBusinessProductTool);
        }
        if (adminBusinessPaymentTool != null) {
            tools.add(adminBusinessPaymentTool);
        }
        return tools;
    }

    @PreAuthorize("hasRole('ADMIN')")
    public List<Object> getTools() {
        return collectConfiguredTools();
    }

    /**
     * Resolves admin diagnostic tools into Spring AI ToolCallbacks wrapped with caller's SecurityContext
     * and bounded with per-request step counting and payload truncation.
     */
    @PreAuthorize("hasRole('ADMIN')")
    public ToolCallback[] getSecuredToolCallbacks(SecurityContext securityContext, AtomicInteger stepCounter) {
        ToolCallback[] rawCallbacks = MethodToolCallbackProvider.builder()
                .toolObjects(collectConfiguredTools().toArray())
                .build()
                .getToolCallbacks();

        ToolCallback[] securedCallbacks = new ToolCallback[rawCallbacks.length];
        for (int i = 0; i < rawCallbacks.length; i++) {
            securedCallbacks[i] = new BoundedExecutionToolCallback(
                    rawCallbacks[i], securityContext, stepCounter, maxExecutionSteps, maxInputChars, maxOutputChars);
        }
        return securedCallbacks;
    }

    @PreAuthorize("hasRole('ADMIN')")
    public ToolCallback[] getSecuredToolCallbacks(SecurityContext securityContext) {
        return getSecuredToolCallbacks(securityContext, new AtomicInteger(0));
    }

    /**
     * Resolves raw admin diagnostic tool callbacks for server registration at application startup.
     */
    public ToolCallback[] getToolCallbacksForRegistration() {
        return MethodToolCallbackProvider.builder()
                .toolObjects(collectConfiguredTools().toArray())
                .build()
                .getToolCallbacks();
    }
}
