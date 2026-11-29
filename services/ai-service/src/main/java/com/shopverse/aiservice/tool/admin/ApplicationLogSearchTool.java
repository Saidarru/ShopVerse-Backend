package com.shopverse.aiservice.tool.admin;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Admin SRE diagnostic tool that securely searches and inspects real microservice log files.
 * Enforces strict allowlist of services, path traversal prevention, line bounds, and secret redaction.
 * Protected by method-level ROLE_ADMIN authorization.
 */
@Component
@PreAuthorize("hasRole('ADMIN')")
public class ApplicationLogSearchTool {

    private static final Logger log = LoggerFactory.getLogger(ApplicationLogSearchTool.class);

    private static final Set<String> ALLOWED_SERVICES = new LinkedHashSet<>(List.of(
            "api-gateway",
            "user-service",
            "product-service",
            "notification-service",
            "order-service",
            "cart-service",
            "payment-service",
            "ai-service",
            "discovery-server"
    ));

    private static final Pattern SECRET_BEARER = Pattern.compile("Bearer\\s+[A-Za-z0-9._-]+");
    private static final Pattern SECRET_PASSWORD = Pattern.compile("(?i)(password|secret|api[_-]?key)\\s*[:=]\\s*[^\\s,;]+");

    private final Path logsDirectory;

    public ApplicationLogSearchTool(@Value("${shopverse.ai.logs.dir:logs}") String logsDir) {
        this.logsDirectory = Paths.get(logsDir).toAbsolutePath().normalize();
    }

    @Tool(description = "Search recent application logs and error logs for ShopVerse microservices. Allowed service names: 'api-gateway', 'user-service', 'product-service', 'notification-service', 'order-service', 'cart-service', 'payment-service', 'ai-service', 'discovery-server'. Can filter by log level ('ERROR', 'WARN', 'ALL'), max lines (default 50, max 200), and search keyword (e.g. 'Exception', 'Timeout', 'ConnectionRefused', '500', 'CircuitBreaker'). Redacts sensitive tokens and passwords.")
    @PreAuthorize("hasRole('ADMIN')")
    public String searchApplicationLogs(
            @ToolParam(description = "Target microservice name (e.g. 'order-service', 'cart-service', 'payment-service', 'api-gateway'). Required.")
            String serviceName,
            @ToolParam(description = "Log level filter: 'ERROR', 'WARN', or 'ALL' (default 'ERROR'). Optional.", required = false)
            String level,
            @ToolParam(description = "Max lines to return (default 50, max 200). Optional.", required = false)
            Integer maxLines,
            @ToolParam(description = "Search term to match (e.g. 'Exception', 'SQLException', 'Timeout', '500'). Optional.", required = false)
            String keyword) {

        log.info("Executing Admin application log search: service='{}', level='{}', keyword='{}'",
                serviceName, level, keyword);

        if (serviceName == null || serviceName.isBlank()) {
            return "Please specify a service name. Allowed services are: " + String.join(", ", ALLOWED_SERVICES);
        }

        final String inputService = serviceName.trim().toLowerCase();
        String matchedService = ALLOWED_SERVICES.stream()
                .filter(s -> s.equalsIgnoreCase(inputService))
                .findFirst()
                .orElse(null);

        if (matchedService == null) {
            return "Unknown or unapproved service '" + serviceName + "'. Allowed services are: " + String.join(", ", ALLOWED_SERVICES);
        }
        final String targetService = matchedService;

        String effectiveLevel = (level != null && !level.isBlank()) ? level.trim().toUpperCase() : "ERROR";
        int boundMaxLines = (maxLines != null && maxLines > 0) ? Math.min(maxLines, 200) : 50;

        Path targetFile = resolveLogFile(targetService, effectiveLevel);
        if (targetFile == null || !Files.exists(targetFile)) {
            return "No log file found for service '" + targetService + "' (expected at " +
                    (targetFile != null ? targetFile.getFileName() : "logs/" + targetService + ".log") +
                    "). The service may not have been started yet or has not generated output.";
        }

        try {
            List<String> allLines = Files.readAllLines(targetFile, StandardCharsets.UTF_8);
            if (allLines.isEmpty()) {
                return "Log file for service '" + targetService + "' is empty (0 lines).";
            }

            List<String> matchedLines = new ArrayList<>();
            String lowerKeyword = (keyword != null && !keyword.isBlank()) ? keyword.trim().toLowerCase() : null;

            // Scan in reverse (most recent entries first)
            for (int i = allLines.size() - 1; i >= 0 && matchedLines.size() < boundMaxLines; i--) {
                String line = allLines.get(i);
                if (matchesCriteria(line, effectiveLevel, lowerKeyword)) {
                    matchedLines.add(redactSecrets(line));
                }
            }

            if (matchedLines.isEmpty()) {
                return "No log entries found for service '" + targetService + "' matching level=" +
                        effectiveLevel + (lowerKeyword != null ? " and keyword='" + keyword + "'" : "") +
                        " in the last " + allLines.size() + " lines.";
            }

            StringBuilder sb = new StringBuilder();
            sb.append("=== Recent Logs for ").append(targetService).append(" (Level: ").append(effectiveLevel)
                    .append(", Matched: ").append(matchedLines.size()).append(" lines) ===\n");
            // Reverse back to chronological display
            for (int i = matchedLines.size() - 1; i >= 0; i--) {
                sb.append(matchedLines.get(i)).append("\n");
            }
            return sb.toString().trim();

        } catch (IOException ex) {
            log.error("Failed to read log file [{}]: {}", targetFile, ex.getMessage());
            return "Failed to read log file for service '" + targetService + "': " + ex.getMessage();
        }
    }

    private Path resolveLogFile(String serviceName, String level) {
        if (!Files.exists(logsDirectory)) {
            return null;
        }

        // Standard service name variations (lowercase and UPPERCASE)
        List<String> candidates = new ArrayList<>();
        if ("ERROR".equals(level)) {
            candidates.add(serviceName + "-error.log");
            candidates.add(serviceName.toUpperCase() + "-error.log");
        }
        candidates.add(serviceName + ".log");
        candidates.add(serviceName.toUpperCase() + ".log");

        for (String candidate : candidates) {
            Path file = logsDirectory.resolve(candidate).normalize();
            if (file.startsWith(logsDirectory) && Files.exists(file)) {
                return file;
            }
        }
        return logsDirectory.resolve(serviceName + ".log");
    }

    private boolean matchesCriteria(String line, String level, String lowerKeyword) {
        if ("ERROR".equals(level) && !line.contains("ERROR")) {
            return false;
        }
        if ("WARN".equals(level) && !line.contains("WARN") && !line.contains("ERROR")) {
            return false;
        }
        if (lowerKeyword != null && !line.toLowerCase().contains(lowerKeyword)) {
            return false;
        }
        return true;
    }

    private String redactSecrets(String line) {
        String redacted = SECRET_BEARER.matcher(line).replaceAll("Bearer [REDACTED]");
        redacted = SECRET_PASSWORD.matcher(redacted).replaceAll("$1=[REDACTED]");
        return redacted;
    }
}
