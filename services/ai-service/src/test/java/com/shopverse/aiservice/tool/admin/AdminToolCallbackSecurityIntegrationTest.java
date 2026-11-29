package com.shopverse.aiservice.tool.admin;

import com.shopverse.aiservice.config.TestAiConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.execution.ToolExecutionException;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestAiConfig.class)
class AdminToolCallbackSecurityIntegrationTest {

    @Autowired
    private ActuatorHealthTool actuatorHealthTool;

    @Autowired
    private MicrometerMetricsTool micrometerMetricsTool;

    @Autowired
    private DatabaseHealthTool databaseHealthTool;

    @Autowired
    private PrometheusQueryTool prometheusQueryTool;

    @Autowired
    private KafkaHealthMonitoringTool kafkaHealthMonitoringTool;

    @Autowired
    private MicroserviceHealthProbeTool microserviceHealthProbeTool;

    @Autowired
    private ApplicationLogSearchTool applicationLogSearchTool;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private ToolCallback[] getAdminToolCallbacks() {
        return MethodToolCallbackProvider.builder()
                .toolObjects(
                        actuatorHealthTool,
                        micrometerMetricsTool,
                        databaseHealthTool,
                        prometheusQueryTool,
                        kafkaHealthMonitoringTool,
                        microserviceHealthProbeTool,
                        applicationLogSearchTool
                )
                .build()
                .getToolCallbacks();
    }

    @Test
    @DisplayName("Spring AI ToolCallback.call() invocation by anonymous caller must be denied with AuthenticationException wrapped in ToolExecutionException")
    void anonymous_toolCallbackCall_denied() {
        SecurityContextHolder.clearContext();

        ToolCallback[] callbacks = getAdminToolCallbacks();
        assertThat(callbacks).hasSize(7);

        for (ToolCallback callback : callbacks) {
            assertThatThrownBy(() -> callback.call("{}"))
                    .isInstanceOf(ToolExecutionException.class)
                    .hasCauseInstanceOf(AuthenticationException.class);
        }
    }

    @Test
    @WithMockUser(username = "customer-user", roles = "CUSTOMER")
    @DisplayName("Spring AI ToolCallback.call() invocation by ROLE_CUSTOMER must throw AccessDeniedException wrapped in ToolExecutionException")
    void customerRole_toolCallbackCall_throwsAccessDenied() {
        ToolCallback[] callbacks = getAdminToolCallbacks();
        assertThat(callbacks).hasSize(7);

        for (ToolCallback callback : callbacks) {
            assertThatThrownBy(() -> callback.call("{}"))
                    .isInstanceOf(ToolExecutionException.class)
                    .hasCauseInstanceOf(AccessDeniedException.class);
        }
    }

    @Test
    @WithMockUser(username = "admin-user", roles = "ADMIN")
    @DisplayName("Spring AI ToolCallback.call() invocation by ROLE_ADMIN must succeed without security exceptions")
    void adminRole_toolCallbackCall_succeeds() {
        ToolCallback[] callbacks = getAdminToolCallbacks();
        assertThat(callbacks).hasSize(7);

        for (ToolCallback callback : callbacks) {
            String result = callback.call("{}");
            assertThat(result).isNotNull();
        }
    }

    @Test
    @WithMockUser(username = "admin-user", roles = "ADMIN")
    @DisplayName("SecurityContextPropagatingToolCallback must preserve ROLE_ADMIN across asynchronous worker threads")
    void adminRole_propagatedCallback_succeedsOnWorkerThread() throws Exception {
        var adminContext = SecurityContextHolder.getContext();
        ToolCallback[] rawCallbacks = getAdminToolCallbacks();
        ToolCallback[] securedCallbacks = new ToolCallback[rawCallbacks.length];
        for (int i = 0; i < rawCallbacks.length; i++) {
            securedCallbacks[i] = new com.shopverse.aiservice.tool.SecurityContextPropagatingToolCallback(rawCallbacks[i], adminContext);
        }

        // Execute on a separate thread where SecurityContext is initially null
        java.util.concurrent.Callable<Boolean> task = () -> {
            assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
            for (ToolCallback callback : securedCallbacks) {
                String result = callback.call("{}");
                assertThat(result).isNotNull();
            }
            // Ensure context was restored to null after execution
            assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
            return true;
        };

        var executor = java.util.concurrent.Executors.newSingleThreadExecutor();
        try {
            boolean success = executor.submit(task).get(5, java.util.concurrent.TimeUnit.SECONDS);
            assertThat(success).isTrue();
        } finally {
            executor.shutdownNow();
        }
    }
}
