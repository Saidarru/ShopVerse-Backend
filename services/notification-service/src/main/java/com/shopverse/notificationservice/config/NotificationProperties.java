package com.shopverse.notificationservice.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Configuration properties for notification delivery and email formatting.
 */
@Configuration
@ConfigurationProperties(prefix = "app.notifications.email")
public class NotificationProperties {

    /**
     * Whether email delivery is active. Default is false (OFF).
     */
    private boolean deliveryEnabled = false;

    /**
     * Sender email address.
     */
    private String from = "noreply@shopverse.com";

    /**
     * Sender display name.
     */
    private String fromName = "ShopVerse";

    /**
     * Frontend web application base URL for welcome email call-to-action link.
     */
    private String frontendUrl = "http://localhost:3000";

    public boolean isDeliveryEnabled() {
        return deliveryEnabled;
    }

    public void setDeliveryEnabled(boolean deliveryEnabled) {
        this.deliveryEnabled = deliveryEnabled;
    }

    public String getFrom() {
        // If from strictly remains the unauthenticated default noreply@shopverse.com, fall back to MAIL_USERNAME to align SPF/DMARC
        if ("noreply@shopverse.com".equalsIgnoreCase(from)) {
            String envUser = System.getenv("MAIL_USERNAME");
            if (envUser != null && !envUser.isBlank() && envUser.contains("@")) {
                return envUser.trim();
            }
        }
        return from;
    }

    public void setFrom(String from) {
        this.from = from;
    }

    public String getFromName() {
        return fromName;
    }

    public void setFromName(String fromName) {
        this.fromName = fromName;
    }

    public String getFrontendUrl() {
        return frontendUrl;
    }

    public void setFrontendUrl(String frontendUrl) {
        this.frontendUrl = frontendUrl;
    }
}

