package com.shopverse.aiservice.tool.admin;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.search.Search;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * Admin-only read-only tool for querying application operational metrics from the local Micrometer MeterRegistry.
 * Strictly enforces an allowlist of metrics and rejects arbitrary or untrusted metric queries.
 * Enforces method-level ROLE_ADMIN authorization on tool execution.
 * Note: Queries local in-process meters of the AI Service instance, not historical Prometheus PromQL time series.
 */
@Component
@PreAuthorize("hasRole('ADMIN')")
public class MicrometerMetricsTool {

    private static final Logger log = LoggerFactory.getLogger(MicrometerMetricsTool.class);

    public static final Set<String> ALLOWED_METRICS = Set.of(
            "jvm.memory.used",
            "jvm.memory.max",
            "jvm.threads.live",
            "http.server.requests",
            "process.cpu.usage",
            "system.cpu.usage",
            "hikaricp.connections.active",
            "hikaricp.connections.idle"
    );

    private final MeterRegistry meterRegistry;

    public MicrometerMetricsTool(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    @Tool(description = "Query specific application operational metrics from the local Micrometer meter registry. Metric names must be in the approved allowlist (e.g. 'jvm.memory.used', 'process.cpu.usage', 'http.server.requests', 'hikaricp.connections.active').")
    @PreAuthorize("hasRole('ADMIN')")
    public String getMetric(
            @ToolParam(description = "The exact metric name from the allowlist to query.", required = true)
            String metricName) {

        if (metricName == null || metricName.isBlank()) {
            return "Metric name must not be blank.";
        }

        String normalized = metricName.trim();
        if (!ALLOWED_METRICS.contains(normalized)) {
            log.warn("Admin query for unapproved metric name rejected: [{}]", normalized);
            return String.format("Metric '%s' is not in the approved allowlist. Allowed metrics: %s",
                    normalized, String.join(", ", ALLOWED_METRICS));
        }

        try {
            Search search = meterRegistry.find(normalized);
            var meters = search.meters();
            if (meters.isEmpty()) {
                return String.format("Metric '%s' is registered in allowlist but currently has no active recordings.", normalized);
            }

            var gauge = search.gauge();
            if (gauge != null) {
                return String.format("Metric '%s': %.4f", normalized, gauge.value());
            }

            var counter = search.counter();
            if (counter != null) {
                return String.format("Metric '%s' (counter): %.0f", normalized, counter.count());
            }

            var timer = search.timer();
            if (timer != null) {
                return String.format("Metric '%s' (timer): count=%d, totalTime=%.2f ms, max=%.2f ms",
                        normalized, timer.count(), timer.totalTime(java.util.concurrent.TimeUnit.MILLISECONDS),
                        timer.max(java.util.concurrent.TimeUnit.MILLISECONDS));
            }

            // Fallback: summarize all matching meters
            double total = 0.0;
            int count = 0;
            for (var m : meters) {
                for (var measurement : m.measure()) {
                    total += measurement.getValue();
                    count++;
                }
            }
            return String.format("Metric '%s': value=%.4f (across %d measurement points)", normalized, total, count);
        } catch (Exception ex) {
            log.error("Failed to query metric [{}]: {}", normalized, ex.getMessage());
            return "Failed to query metric: " + ex.getMessage();
        }
    }
}
