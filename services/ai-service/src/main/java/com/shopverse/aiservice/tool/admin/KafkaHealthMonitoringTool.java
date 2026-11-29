package com.shopverse.aiservice.tool.admin;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;

import java.net.InetSocketAddress;
import java.net.Socket;

/**
 * Admin-only read-only tool for inspecting Apache Kafka broker and cluster connectivity.
 * Verifies TCP broker reachability on configured bootstrap servers within a strict 3-second timeout.
 */
@Component
@PreAuthorize("hasRole('ADMIN')")
public class KafkaHealthMonitoringTool {

    private static final Logger log = LoggerFactory.getLogger(KafkaHealthMonitoringTool.class);

    private final String bootstrapServers;

    public KafkaHealthMonitoringTool(
            @Value("${spring.kafka.bootstrap-servers:localhost:9092}") String bootstrapServers) {
        this.bootstrapServers = bootstrapServers != null ? bootstrapServers.trim() : "localhost:9092";
    }

    @Tool(description = "Inspect Apache Kafka cluster health and broker availability. Checks reachability on configured bootstrap servers (default localhost:9092).")
    @PreAuthorize("hasRole('ADMIN')")
    public String checkKafkaHealth(
            @ToolParam(description = "Optional broker host and port (e.g. 'localhost:9092'). If empty, uses default configured bootstrap servers.", required = false)
            String targetServer) {

        String server = (targetServer != null && !targetServer.isBlank()) ? targetServer.trim() : bootstrapServers;
        log.info("Inspecting Kafka broker connectivity for [{}]", server);

        String[] parts = server.split(":");
        String host = parts[0];
        int port = parts.length > 1 ? Integer.parseInt(parts[1]) : 9092;

        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), 3000);
            return String.format("Kafka Broker [%s:%d] Status: UP. TCP handshake completed successfully.", host, port);
        } catch (Exception ex) {
            log.warn("Kafka broker [{}:{}] is unreachable: {}", host, port, ex.getMessage());
            return String.format("Kafka Broker [%s:%d] Status: DOWN. Connection failed: %s", host, port, ex.getMessage());
        }
    }
}
