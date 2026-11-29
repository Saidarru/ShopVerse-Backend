package com.shopverse.aiservice.tool.admin;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.boot.health.actuate.endpoint.HealthDescriptor;
import org.springframework.boot.health.actuate.endpoint.HealthEndpoint;
import org.springframework.boot.health.contributor.Status;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;

/**
 * Admin-only read-only tool for inspecting application and component health via Actuator.
 * Enforces method-level ROLE_ADMIN authorization on tool execution.
 */
@Component
@PreAuthorize("hasRole('ADMIN')")
public class ActuatorHealthTool {

    private static final Logger log = LoggerFactory.getLogger(ActuatorHealthTool.class);
    private final HealthEndpoint healthEndpoint;

    public ActuatorHealthTool(HealthEndpoint healthEndpoint) {
        this.healthEndpoint = healthEndpoint;
    }

    @Tool(description = "Check application and component health status via Spring Boot Actuator. Returns overall status (UP, DOWN) and status of individual components (db, diskSpace, etc.).")
    @PreAuthorize("hasRole('ADMIN')")
    public String checkHealth(
            @ToolParam(description = "Optional specific component to check (e.g. 'db', 'diskSpace', 'ping'). If empty, returns overall system health.", required = false)
            String component) {
        try {
            if (component != null && !component.isBlank()) {
                HealthDescriptor compHealth = healthEndpoint.healthForPath(component.trim());
                if (compHealth == null) {
                    return "Component '" + component + "' not found in health registry.";
                }
                return String.format("Component '%s' Status: %s", component.trim(), compHealth.getStatus());
            }

            HealthDescriptor overallHealth = healthEndpoint.health();
            Status status = overallHealth.getStatus();
            return String.format("Application Health Status: %s", status);
        } catch (Exception ex) {
            log.error("Failed to query Actuator health: {}", ex.getMessage());
            return "Unable to determine Actuator health status: " + ex.getMessage();
        }
    }
}
