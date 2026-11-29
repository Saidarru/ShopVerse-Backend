package com.shopverse.aiservice.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.aiservice.tool.admin.ActuatorHealthTool;
import com.shopverse.aiservice.tool.admin.DatabaseHealthTool;
import com.shopverse.aiservice.tool.admin.KafkaHealthMonitoringTool;
import com.shopverse.aiservice.tool.admin.MicrometerMetricsTool;
import com.shopverse.aiservice.tool.admin.PrometheusQueryTool;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Collects live operational diagnostic evidence across the platform:
 * Actuator health, database connection pool, Kafka broker availability,
 * and Prometheus/Micrometer metrics.
 */
@Component
public class OperationalEvidenceCollector {

    private static final Logger log = LoggerFactory.getLogger(OperationalEvidenceCollector.class);

    private final ActuatorHealthTool actuatorHealthTool;
    private final DatabaseHealthTool databaseHealthTool;
    private final MicrometerMetricsTool micrometerMetricsTool;
    private final PrometheusQueryTool prometheusQueryTool;
    private final KafkaHealthMonitoringTool kafkaHealthMonitoringTool;
    private final ObjectMapper objectMapper;

    public OperationalEvidenceCollector(
            ActuatorHealthTool actuatorHealthTool,
            DatabaseHealthTool databaseHealthTool,
            MicrometerMetricsTool micrometerMetricsTool,
            PrometheusQueryTool prometheusQueryTool,
            KafkaHealthMonitoringTool kafkaHealthMonitoringTool,
            ObjectMapper objectMapper) {
        this.actuatorHealthTool = actuatorHealthTool;
        this.databaseHealthTool = databaseHealthTool;
        this.micrometerMetricsTool = micrometerMetricsTool;
        this.prometheusQueryTool = prometheusQueryTool;
        this.kafkaHealthMonitoringTool = kafkaHealthMonitoringTool;
        this.objectMapper = objectMapper;
    }

    public Map<String, Object> collectEvidence() {
        log.info("Starting automated operational evidence collection");
        Map<String, Object> evidence = new LinkedHashMap<>();
        evidence.put("collectedAt", Instant.now().toString());

        // 1. Actuator Health
        try {
            evidence.put("actuatorOverall", actuatorHealthTool.checkHealth(null));
            evidence.put("actuatorDb", actuatorHealthTool.checkHealth("db"));
            evidence.put("actuatorDisk", actuatorHealthTool.checkHealth("diskSpace"));
        } catch (Exception e) {
            log.warn("Failed collecting actuator evidence: {}", e.getMessage());
            evidence.put("actuatorError", e.getMessage());
        }

        // 2. Database Health
        try {
            evidence.put("databaseHealth", databaseHealthTool.checkDatabaseHealth());
        } catch (Exception e) {
            log.warn("Failed collecting database health evidence: {}", e.getMessage());
            evidence.put("databaseError", e.getMessage());
        }

        // 3. Micrometer In-Process Metrics
        try {
            evidence.put("jvmMemoryUsed", micrometerMetricsTool.getMetric("jvm.memory.used"));
            evidence.put("jvmMemoryMax", micrometerMetricsTool.getMetric("jvm.memory.max"));
            evidence.put("cpuUsage", micrometerMetricsTool.getMetric("process.cpu.usage"));
            evidence.put("hikaricpActive", micrometerMetricsTool.getMetric("hikaricp.connections.active"));
            evidence.put("hikaricpIdle", micrometerMetricsTool.getMetric("hikaricp.connections.idle"));
        } catch (Exception e) {
            log.warn("Failed collecting micrometer evidence: {}", e.getMessage());
            evidence.put("micrometerError", e.getMessage());
        }

        // 4. Kafka Cluster Health
        try {
            evidence.put("kafkaCluster", kafkaHealthMonitoringTool.checkKafkaHealth(null));
        } catch (Exception e) {
            log.warn("Failed collecting Kafka evidence: {}", e.getMessage());
            evidence.put("kafkaError", e.getMessage());
        }

        // 5. Prometheus Metrics
        try {
            evidence.put("prometheusUp", prometheusQueryTool.query("up"));
        } catch (Exception e) {
            log.warn("Failed collecting Prometheus evidence: {}", e.getMessage());
            evidence.put("prometheusError", e.getMessage());
        }

        return evidence;
    }

    public String toJson(Map<String, Object> evidence) {
        try {
            return objectMapper.writeValueAsString(evidence);
        } catch (Exception e) {
            return "{\"error\":\"Serialization failed: " + e.getMessage() + "\"}";
        }
    }
}
