package org.springframework.boot.health.actuate.endpoint;

import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.Status;

public class HealthTestHelper {

    public static HealthDescriptor upDescriptor() {
        return IndicatedHealthDescriptor.UP;
    }

    public static HealthDescriptor descriptorWithStatus(Status status) {
        return new IndicatedHealthDescriptor(Health.status(status).build());
    }
}
