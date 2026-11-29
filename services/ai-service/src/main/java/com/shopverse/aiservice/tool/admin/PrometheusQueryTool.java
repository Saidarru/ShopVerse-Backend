package com.shopverse.aiservice.tool.admin;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.Set;

/**
 * Admin-only read-only tool for executing Prometheus PromQL queries via the Prometheus HTTP API (port 9090).
 * Strictly enforces an allowlist of approved metrics and expressions to prevent metric exfiltration
 * or excessive load on the Prometheus time series database.
 */
@Component
@PreAuthorize("hasRole('ADMIN')")
public class PrometheusQueryTool {

    private static final Logger log = LoggerFactory.getLogger(PrometheusQueryTool.class);

    public static final Set<String> ALLOWED_PROMQL_METRICS = Set.of(
            "up",
            "process_cpu_usage",
            "system_cpu_usage",
            "jvm_memory_used_bytes",
            "jvm_memory_max_bytes",
            "jvm_threads_live_threads",
            "hikaricp_connections_active",
            "hikaricp_connections_idle",
            "hikaricp_connections_pending",
            "http_server_requests_seconds_count",
            "http_server_requests_seconds_sum",
            "disk_free_bytes",
            "disk_total_bytes"
    );

    private final String prometheusUrl;
    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    @org.springframework.beans.factory.annotation.Autowired
    public PrometheusQueryTool(
            @Value("${shopverse.ai.prometheus.url:http://localhost:9090}") String prometheusUrl,
            ObjectMapper objectMapper) {
        this(prometheusUrl, createDefaultRestClient(prometheusUrl), objectMapper);
    }

    public PrometheusQueryTool(String prometheusUrl, RestClient restClient, ObjectMapper objectMapper) {
        this.prometheusUrl = prometheusUrl != null ? prometheusUrl.replaceAll("/+$", "") : "http://localhost:9090";
        this.restClient = restClient;
        this.objectMapper = objectMapper;
    }

    private static RestClient createDefaultRestClient(String baseUrl) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(3000));
        requestFactory.setReadTimeout(Duration.ofMillis(3000));

        return RestClient.builder()
                .baseUrl(baseUrl != null ? baseUrl.replaceAll("/+$", "") : "http://localhost:9090")
                .requestFactory(requestFactory)
                .build();
    }

    @Tool(description = "Execute a read-only PromQL query against the Prometheus metrics server. Allows querying uptime ('up'), CPU, memory, connection pools, and HTTP request metrics from the approved allowlist.")
    @PreAuthorize("hasRole('ADMIN')")
    public String query(
            @ToolParam(description = "The PromQL metric name or expression to evaluate (e.g. 'up', 'jvm_memory_used_bytes', 'hikaricp_connections_active').", required = true)
            String promql) {

        if (promql == null || promql.isBlank()) {
            return "PromQL query expression must not be blank.";
        }

        String query = promql.trim();
        if (!isQueryAllowed(query)) {
            log.warn("Admin query for unapproved PromQL expression rejected: [{}]", query);
            return String.format("PromQL query '%s' is not in the approved allowlist. Allowed metric roots: %s",
                    query, String.join(", ", ALLOWED_PROMQL_METRICS));
        }

        try {
            log.info("Executing Prometheus query: [{}]", query);
            String rawJson = restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/api/v1/query")
                            .queryParam("query", query)
                            .build())
                    .retrieve()
                    .body(String.class);

            if (rawJson == null || rawJson.isBlank()) {
                return "Prometheus returned an empty response for query: " + query;
            }

            return formatPrometheusResponse(rawJson, query);
        } catch (Exception ex) {
            log.error("Failed to query Prometheus server at [{}] for query [{}]: {}",
                    prometheusUrl, query, ex.getMessage());
            return String.format("Prometheus server at %s is currently unreachable or query failed: %s",
                    prometheusUrl, ex.getMessage());
        }
    }

    public boolean isQueryAllowed(String query) {
        String lower = query.toLowerCase();
        for (String metric : ALLOWED_PROMQL_METRICS) {
            if (lower.equals(metric) || lower.startsWith(metric + "{") || lower.startsWith("rate(" + metric)
                    || lower.startsWith("sum(" + metric) || lower.startsWith("avg(" + metric)) {
                return true;
            }
        }
        return false;
    }

    private String formatPrometheusResponse(String json, String query) {
        try {
            JsonNode root = objectMapper.readTree(json);
            String status = root.path("status").asText();
            if (!"success".equalsIgnoreCase(status)) {
                return "Prometheus query returned error status: " + root.path("error").asText();
            }

            JsonNode results = root.path("data").path("result");
            if (!results.isArray() || results.isEmpty()) {
                return String.format("Prometheus query '%s' executed successfully but returned 0 results.", query);
            }

            StringBuilder sb = new StringBuilder();
            sb.append(String.format("Prometheus Query Results for '%s' (%d series):\n", query, results.size()));

            int count = 0;
            for (JsonNode res : results) {
                if (count++ >= 10) {
                    sb.append(String.format("... and %d more series\n", results.size() - 10));
                    break;
                }
                JsonNode metric = res.path("metric");
                String app = metric.path("application").asText(metric.path("job").asText("unknown"));
                String instance = metric.path("instance").asText("");

                JsonNode valueArr = res.path("value");
                String value = valueArr.isArray() && valueArr.size() > 1 ? valueArr.get(1).asText() : "N/A";

                sb.append(String.format("- [%s%s]: %s\n", app, instance.isEmpty() ? "" : " @ " + instance, value));
            }

            return sb.toString().trim();
        } catch (Exception e) {
            return "Prometheus response received: " + json;
        }
    }
}
