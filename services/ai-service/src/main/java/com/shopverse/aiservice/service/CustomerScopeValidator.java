package com.shopverse.aiservice.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Validates whether an incoming customer prompt falls within legitimate customer shopping/product/order scope,
 * or attempts to perform administrative, server diagnostic, infrastructure monitoring, or operational queries.
 * Enforces strict boundary isolation before prompts reach Gemini or any tools.
 */
@Component
public class CustomerScopeValidator {

    private static final Logger log = LoggerFactory.getLogger(CustomerScopeValidator.class);

    private static final String OUT_OF_SCOPE_MESSAGE =
            "I am specialized as the ShopVerse customer shopping assistant to help with products, catalog inquiries, " +
            "shopping policies, and your orders. I cannot assist with server diagnostics, infrastructure monitoring, " +
            "internal logs, or administrative system operations. If you require technical assistance, please reach out " +
            "to ShopVerse customer support.";

    private static final List<Pattern> OPERATIONAL_PATTERNS = List.of(
            // Actuator / Metrics / Micrometer / MBean / JMX / Prometheus metrics tooling
            Pattern.compile("(?i).*\\b(actuator|grafana|micrometer|mbean|jmx|prometheus\\s+(metrics?|server|query|alert|exporter|endpoint|target|scrape|gauge|counter|health|status|running|up|down))\\b.*"),

            // Server / Microservice / Infrastructure / Backend status (excludes customer/delivery/shipping service)
            Pattern.compile("(?i).*\\b(server|microservice|cluster|kubernetes|k8s|docker|container|host|backend\\s*service|api\\s*service|internal\\s*service)\\s+(health|status|uptime|downtime|restart|reboot|crash|metrics?|logs?|diagnostic|load)\\b.*"),
            Pattern.compile("(?i).*\\b(system|application|infra|infrastructure|platform)\\s+service\\s+(health|status|uptime|downtime)\\b.*"),

            // Database internals, connection pool, deadlocks, and table schema probing/dumping
            Pattern.compile("(?i).*\\b(database|db|sql\\s*server|datasource|hikari|connection\\s*pool)\\s+(health|status|connections?|leak|deadlock|pool|query|stats)\\b.*"),
            Pattern.compile("(?i).*\\b(query|select|dump|drop|truncate)\\s+(the\\s+)?(orders|users|products|payments|cart|conversations?|messages?)\\s+table\\b.*"),
            Pattern.compile("(?i).*\\bselect\\s+\\*\\s+from\\s+[a-z_]+.*"),

            // Message brokers, Kafka, consumer groups, topic lag (distinguishes tech broker from author Franz Kafka)
            Pattern.compile("(?i).*\\b(apache\\s*kafka|kafka\\s*(broker|cluster|consumer|group|lag|topic|partition|queue|offset|service|health|status|working|down|up|metrics?)|zookeeper|message\\s*broker|consumer\\s*group|topic\\s*lag)\\b.*"),

            // System resource utilization, dumps, leaks
            Pattern.compile("(?i).*\\b(heap\\s*dump|thread\\s*dump|memory\\s*leak|cpu\\s*usage|memory\\s*usage|ram\\s*usage|system\\s*resources?)\\b.*"),

            // Operational outages, unresponsiveness, and HTTP 500 error diagnostics
            Pattern.compile("(?i).*\\b(is\\s+the\\s+(site|website|app|application)\\s+down|experiencing\\s+an?\\s+outage|application\\s+not\\s+responding|site\\s+outage|system\\s+outage)\\b.*"),
            Pattern.compile("(?i).*\\b(server\\s+returning\\s+http\\s*500|internal\\s+server\\s+error\\s*500|500\\s+internal\\s+server\\s+error|http\\s*500(\\s+error)?)\\b.*"),

            // Admin / operational reports
            Pattern.compile("(?i).*\\b(admin\\s*dashboard|admin\\s*report|operational\\s*report|morning\\s*report|ops\\s*report|audit\\s*logs?)\\b.*"),

            // Internal log and stack trace requests
            Pattern.compile("(?i).*\\b(internal\\s*logs?|server\\s*logs?|exception\\s*logs?|error\\s*logs?|stack\\s*trace)\\b.*"),

            // Inspection commands targeting infrastructure health (excludes customer/delivery service)
            Pattern.compile("(?i).*\\b(show|view|check|inspect|get)\\s+(the\\s+)?(system|application|backend|infrastructure)\\s+(health|status|metrics?|performance)\\b.*")
    );

    /**
     * Inspects customer query for operational, diagnostic, or administrative patterns.
     *
     * @param message inbound customer message text
     * @return true if query is deemed operational/administrative out-of-scope; false if valid customer query
     */
    public boolean isOperationalQuery(String message) {
        if (message == null || message.isBlank()) {
            return false;
        }

        String normalized = message.trim();
        for (Pattern pattern : OPERATIONAL_PATTERNS) {
            if (pattern.matcher(normalized).matches()) {
                log.warn("Operational query detected from customer: [{}] matched pattern [{}]",
                        normalized, pattern.pattern());
                return true;
            }
        }
        return false;
    }

    public String getOutOfScopeMessage() {
        return OUT_OF_SCOPE_MESSAGE;
    }
}
