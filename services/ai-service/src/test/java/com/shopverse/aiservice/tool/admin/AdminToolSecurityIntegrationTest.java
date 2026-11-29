package com.shopverse.aiservice.tool.admin;

import com.shopverse.aiservice.config.TestAiConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestAiConfig.class)
class AdminToolSecurityIntegrationTest {

    @Autowired
    private ActuatorHealthTool actuatorHealthTool;

    @Autowired
    private MicrometerMetricsTool micrometerMetricsTool;

    @Autowired
    private DatabaseHealthTool databaseHealthTool;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("Anonymous caller should be denied access to all admin tools")
    void anonymous_deniedAccessToAdminTools() {
        SecurityContextHolder.clearContext();

        assertThatThrownBy(() -> actuatorHealthTool.checkHealth("db"))
                .isInstanceOfAny(AccessDeniedException.class, AuthenticationException.class);

        assertThatThrownBy(() -> micrometerMetricsTool.getMetric("http.server.requests"))
                .isInstanceOfAny(AccessDeniedException.class, AuthenticationException.class);

        assertThatThrownBy(() -> databaseHealthTool.checkDatabaseHealth())
                .isInstanceOfAny(AccessDeniedException.class, AuthenticationException.class);
    }

    @Test
    @WithMockUser(username = "customer42", roles = "CUSTOMER")
    @DisplayName("ROLE_CUSTOMER caller should be denied access with AccessDeniedException")
    void customerRole_deniedAccessToAdminTools() {
        assertThatThrownBy(() -> actuatorHealthTool.checkHealth("db"))
                .isInstanceOf(AccessDeniedException.class);

        assertThatThrownBy(() -> micrometerMetricsTool.getMetric("http.server.requests"))
                .isInstanceOf(AccessDeniedException.class);

        assertThatThrownBy(() -> databaseHealthTool.checkDatabaseHealth())
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @WithMockUser(username = "admin1", roles = "ADMIN")
    @DisplayName("ROLE_ADMIN caller should be permitted to execute all admin tools")
    void adminRole_permittedToExecuteAdminTools() {
        String healthResult = actuatorHealthTool.checkHealth(null);
        assertThat(healthResult).isNotNull();

        String metricResult = micrometerMetricsTool.getMetric("http.server.requests");
        assertThat(metricResult).isNotNull();

        String dbResult = databaseHealthTool.checkDatabaseHealth();
        assertThat(dbResult).isNotNull();
    }

    @Test
    @WithMockUser(username = "customer42", roles = "CUSTOMER")
    @DisplayName("Reflection-based method invocation (as used by Spring AI ToolCallback) should enforce method security for CUSTOMER")
    void reflectionInvocation_customerRole_enforcesMethodSecurity() throws NoSuchMethodException {
        Method toolMethod = ActuatorHealthTool.class.getMethod("checkHealth", String.class);

        assertThatThrownBy(() -> toolMethod.invoke(actuatorHealthTool, "db"))
                .isInstanceOf(InvocationTargetException.class)
                .hasCauseInstanceOf(AccessDeniedException.class);
    }

    @Test
    @WithMockUser(username = "admin1", roles = "ADMIN")
    @DisplayName("Reflection-based method invocation (as used by Spring AI ToolCallback) should succeed for ADMIN")
    void reflectionInvocation_adminRole_succeeds() throws Exception {
        Method toolMethod = ActuatorHealthTool.class.getMethod("checkHealth", String.class);

        Object result = toolMethod.invoke(actuatorHealthTool, (Object) null);
        assertThat(result).isNotNull();
    }
}
