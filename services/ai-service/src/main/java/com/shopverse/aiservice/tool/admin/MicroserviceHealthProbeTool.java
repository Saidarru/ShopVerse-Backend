package com.shopverse.aiservice.tool.admin;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Admin SRE diagnostic tool that performs real health probes and reachability checks
 * across all ShopVerse microservices.
 * Enforces method-level ROLE_ADMIN authorization on tool execution.
 */
@Component
@PreAuthorize("hasRole('ADMIN')")
public class MicroserviceHealthProbeTool {

    private static final Logger log = LoggerFactory.getLogger(MicroserviceHealthProbeTool.class);

    private static final Map<String, Integer> SERVICES = new LinkedHashMap<>();

    static {
        SERVICES.put("api-gateway", 8080);
        SERVICES.put("user-service", 8081);
        SERVICES.put("product-service", 8082);
        SERVICES.put("notification-service", 8083);
        SERVICES.put("order-service", 8084);
        SERVICES.put("cart-service", 8085);
        SERVICES.put("payment-service", 8086);
        SERVICES.put("ai-service", 8087);
        SERVICES.put("discovery-server", 8761);
    }

    private volatile HttpClient httpClient;

    public MicroserviceHealthProbeTool() {
        this(null);
    }

    public MicroserviceHealthProbeTool(HttpClient httpClient) {
        this.httpClient = httpClient;
    }

    private HttpClient getHttpClient() {
        if (this.httpClient == null) {
            synchronized (this) {
                if (this.httpClient == null) {
                    try {
                        this.httpClient = HttpClient.newBuilder()
                                .connectTimeout(Duration.ofMillis(2000))
                                .build();
                    } catch (Exception ex) {
                        log.warn("Failed to initialize HttpClient for microservice health probe: {}", ex.getMessage());
                    }
                }
            }
        }
        return this.httpClient;
    }

    @Tool(description = "Probes the real health, HTTP actuator status, and reachability of ShopVerse microservices. Supports querying a single service by name/port or all services (api-gateway, user-service, product-service, notification-service, order-service, cart-service, payment-service, ai-service, discovery-server).")
    @PreAuthorize("hasRole('ADMIN')")
    public String probeMicroservices(
            @ToolParam(description = "Optional specific service name to probe (e.g. 'cart-service', 'order-service', 'user-service', 'api-gateway', 'payment-service'). If omitted, blank, or 'all', probes all services in the cluster.", required = false)
            String serviceName) {

        log.info("Executing Admin microservice health probe for target: [{}]", serviceName);

        if (serviceName != null && !serviceName.isBlank() && !serviceName.equalsIgnoreCase("all")) {
            String target = serviceName.trim().toLowerCase();
            Integer port = findPortForService(target);
            if (port == null) {
                return "Unknown service '" + serviceName + "'. Known services are: " + String.join(", ", SERVICES.keySet());
            }
            return probeSingleService(target, port);
        }

        StringBuilder sb = new StringBuilder();
        sb.append("=== ShopVerse Microservices Health Probe Results ===\n");
        int upCount = 0;
        int totalCount = SERVICES.size();

        for (Map.Entry<String, Integer> entry : SERVICES.entrySet()) {
            String name = entry.getKey();
            int port = entry.getValue();
            String result = probeSingleService(name, port);
            sb.append(result).append("\n");
            if (result.contains("Status: UP")) {
                upCount++;
            }
        }

        sb.append("--------------------------------------------------\n");
        sb.append(String.format("Cluster Summary: %d/%d services UP and reachable.\n", upCount, totalCount));
        if (upCount < totalCount) {
            sb.append("Alert: Degraded services detected. Review unreachable endpoints above for troubleshooting.\n");
        }
        return sb.toString();
    }

    private Integer findPortForService(String serviceQuery) {
        for (Map.Entry<String, Integer> entry : SERVICES.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(serviceQuery) || entry.getKey().contains(serviceQuery)) {
                return entry.getValue();
            }
        }
        // Try parsing numeric port
        try {
            int port = Integer.parseInt(serviceQuery);
            for (Map.Entry<String, Integer> entry : SERVICES.entrySet()) {
                if (entry.getValue() == port) {
                    return entry.getValue();
                }
            }
            return port;
        } catch (NumberFormatException ignored) {
        }
        return null;
    }

    private String probeSingleService(String name, int port) {
        long startTime = System.currentTimeMillis();
        String url = (port == 8761) ? "http://127.0.0.1:" + port + "/eureka/apps" : "http://127.0.0.1:" + port + "/actuator/health";

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofMillis(2000))
                    .header("Accept", "application/json")
                    .GET()
                    .build();

            HttpClient client = getHttpClient();
            if (client == null) {
                throw new IOException("HttpClient unavailable in current environment");
            }
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            long duration = System.currentTimeMillis() - startTime;
            int statusCode = response.statusCode();

            if (statusCode >= 200 && statusCode < 300) {
                return String.format("[%s (Port %d)] Status: UP (HTTP %d, %dms)", name, port, statusCode, duration);
            } else if (statusCode == 503) {
                return String.format("[%s (Port %d)] Status: DOWN / DEGRADED (HTTP 503, %dms)", name, port, duration);
            } else {
                return String.format("[%s (Port %d)] Status: WARNING (HTTP %d, %dms)", name, port, statusCode, duration);
            }
        } catch (Exception ex) {
            long duration = System.currentTimeMillis() - startTime;
            // Check TCP socket connectivity to determine if process is completely down
            boolean tcpReachable = probeTcpSocket("127.0.0.1", port);
            if (tcpReachable) {
                return String.format("[%s (Port %d)] Status: DEGRADED (TCP connection succeeded, but HTTP health probe failed: %s, %dms)",
                        name, port, ex.getClass().getSimpleName(), duration);
            } else {
                return String.format("[%s (Port %d)] Status: DOWN / UNREACHABLE (Connection refused on port %d, %dms)",
                        name, port, port, duration);
            }
        }
    }

    private boolean probeTcpSocket(String host, int port) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), 500);
            return true;
        } catch (IOException ignored) {
            return false;
        }
    }
}
