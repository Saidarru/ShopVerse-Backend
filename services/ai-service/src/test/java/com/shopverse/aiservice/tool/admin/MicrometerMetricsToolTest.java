package com.shopverse.aiservice.tool.admin;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class MicrometerMetricsToolTest {

    private MeterRegistry meterRegistry;
    private MicrometerMetricsTool tool;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        tool = new MicrometerMetricsTool(meterRegistry);
    }

    @Test
    @DisplayName("Should reject metrics not in the approved allowlist")
    void getMetric_unapprovedMetric_rejected() {
        String result = tool.getMetric("security.secret.tokens");

        assertThat(result).contains("Metric 'security.secret.tokens' is not in the approved allowlist.");
        assertThat(result).contains("Allowed metrics:");
    }

    @Test
    @DisplayName("Should reject blank metric name")
    void getMetric_blank_rejected() {
        String result = tool.getMetric("   ");
        assertThat(result).isEqualTo("Metric name must not be blank.");
    }

    @Test
    @DisplayName("Should return gauge metric value from allowlist")
    void getMetric_gauge_success() {
        AtomicInteger activeConns = new AtomicInteger(4);
        meterRegistry.gauge("hikaricp.connections.active", activeConns);

        String result = tool.getMetric("hikaricp.connections.active");

        assertThat(result).isEqualTo("Metric 'hikaricp.connections.active': 4.0000");
    }

    @Test
    @DisplayName("Should return counter metric value from allowlist")
    void getMetric_counter_success() {
        Counter counter = meterRegistry.counter("http.server.requests");
        counter.increment(42);

        String result = tool.getMetric("http.server.requests");

        assertThat(result).isEqualTo("Metric 'http.server.requests' (counter): 42");
    }

    @Test
    @DisplayName("Should return timer metric value from allowlist")
    void getMetric_timer_success() {
        Timer timer = meterRegistry.timer("jvm.memory.used");
        timer.record(150, TimeUnit.MILLISECONDS);

        String result = tool.getMetric("jvm.memory.used");

        assertThat(result).contains("Metric 'jvm.memory.used' (timer):");
        assertThat(result).contains("count=1");
    }

    @Test
    @DisplayName("Should distinguish metric with no recordings from zero")
    void getMetric_noRecordings_distinguishedFromZero() {
        String result = tool.getMetric("process.cpu.usage");

        assertThat(result).isEqualTo("Metric 'process.cpu.usage' is registered in allowlist but currently has no active recordings.");
    }
}
