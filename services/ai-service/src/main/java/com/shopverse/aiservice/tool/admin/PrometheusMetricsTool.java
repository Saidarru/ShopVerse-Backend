package com.shopverse.aiservice.tool.admin;

import io.micrometer.core.instrument.MeterRegistry;

/**
 * @deprecated Renamed to {@link MicrometerMetricsTool} to accurately reflect local in-process Micrometer MeterRegistry queries.
 */
@Deprecated
public class PrometheusMetricsTool extends MicrometerMetricsTool {

    public PrometheusMetricsTool(MeterRegistry meterRegistry) {
        super(meterRegistry);
    }
}
