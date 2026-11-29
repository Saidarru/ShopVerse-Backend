package com.shopverse.aiservice.tool.admin;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class KafkaHealthMonitoringToolTest {

    @Test
    @DisplayName("Should report broker DOWN gracefully within timeout when broker is offline")
    void checkKafkaHealth_offlineBroker_returnsDownGracefully() {
        // Port 59999 is guaranteed unreachable locally
        KafkaHealthMonitoringTool tool = new KafkaHealthMonitoringTool("localhost:59999");

        String result = tool.checkKafkaHealth(null);

        assertThat(result).isNotNull();
        assertThat(result).contains("Kafka Broker [localhost:59999] Status: DOWN");
    }

    @Test
    @DisplayName("Should allow overriding target broker in method argument")
    void checkKafkaHealth_targetOverride_usesSpecifiedServer() {
        KafkaHealthMonitoringTool tool = new KafkaHealthMonitoringTool("localhost:9092");

        String result = tool.checkKafkaHealth("127.0.0.1:59998");

        assertThat(result).isNotNull();
        assertThat(result).contains("Kafka Broker [127.0.0.1:59998] Status: DOWN");
    }
}
