package com.shopverse.notificationservice.service;

import com.shopverse.notificationservice.event.OrderCancelledEvent;
import com.shopverse.notificationservice.event.OrderCreatedEvent;
import com.shopverse.notificationservice.event.OrderCreatedItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Service;
import org.springframework.util.StreamUtils;
import org.springframework.web.util.HtmlUtils;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Service for rendering personalized welcome and order confirmation email templates.
 * Escapes user input to protect against HTML and script injection in email clients.
 */
@Service
public class TemplateRenderer {

    private static final Logger log = LoggerFactory.getLogger(TemplateRenderer.class);
    private static final DateTimeFormatter DATE_FORMATTER =
            DateTimeFormatter.ofPattern("MMM dd, yyyy HH:mm 'UTC'").withZone(ZoneOffset.UTC);

    private final String welcomeHtmlTemplate;
    private final String welcomeTextTemplate;
    private final String orderConfirmationHtmlTemplate;
    private final String orderConfirmationTextTemplate;
    private final String orderCancellationHtmlTemplate;
    private final String orderCancellationTextTemplate;

    public TemplateRenderer(ResourceLoader resourceLoader) {
        this.welcomeHtmlTemplate = loadTemplate(resourceLoader, "classpath:templates/welcome-email.html");
        this.welcomeTextTemplate = loadTemplate(resourceLoader, "classpath:templates/welcome-email.txt");
        this.orderConfirmationHtmlTemplate = loadTemplate(resourceLoader, "classpath:templates/order-confirmation-email.html");
        this.orderConfirmationTextTemplate = loadTemplate(resourceLoader, "classpath:templates/order-confirmation-email.txt");
        this.orderCancellationHtmlTemplate = loadTemplate(resourceLoader, "classpath:templates/order-cancellation-email.html");
        this.orderCancellationTextTemplate = loadTemplate(resourceLoader, "classpath:templates/order-cancellation-email.txt");
    }

    private String loadTemplate(ResourceLoader resourceLoader, String location) {
        try {
            Resource resource = resourceLoader.getResource(location);
            return StreamUtils.copyToString(resource.getInputStream(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            log.error("Failed to load email template from {}: {}", location, e.getMessage(), e);
            throw new IllegalStateException("Required email template not found at " + location, e);
        }
    }

    /**
     * Renders HTML welcome email body with HTML-escaped user name and configured frontend URL.
     */
    public String renderHtml(String name, String frontendUrl) {
        String safeName = (name != null && !name.isBlank()) ? HtmlUtils.htmlEscape(name.trim()) : "Valued Customer";
        String safeUrl = (frontendUrl != null && !frontendUrl.isBlank()) ? frontendUrl.trim() : "http://localhost:3000";

        return welcomeHtmlTemplate
                .replace("{{name}}", safeName)
                .replace("{{frontendUrl}}", safeUrl);
    }

    /**
     * Renders plain-text welcome email body with raw user name and configured frontend URL.
     */
    public String renderPlainText(String name, String frontendUrl) {
        String cleanName = (name != null && !name.isBlank()) ? name.trim() : "Valued Customer";
        String cleanUrl = (frontendUrl != null && !frontendUrl.isBlank()) ? frontendUrl.trim() : "http://localhost:3000";

        return welcomeTextTemplate
                .replace("{{name}}", cleanName)
                .replace("{{frontendUrl}}", cleanUrl);
    }

    /**
     * Renders HTML order confirmation email with safe escaping and itemized breakdown.
     */
    public String renderOrderConfirmationHtml(OrderCreatedEvent event, String customerName, String frontendUrl) {
        String safeName = (customerName != null && !customerName.isBlank())
                ? HtmlUtils.htmlEscape(customerName.trim())
                : "Valued Customer";
        String safeUrl = (frontendUrl != null && !frontendUrl.isBlank())
                ? frontendUrl.trim()
                : "http://localhost:3000";
        String currency = (event.currency() != null && !event.currency().isBlank()) ? event.currency() : "USD";
        String dateStr = event.occurredAt() != null ? DATE_FORMATTER.format(event.occurredAt()) : "N/A";
        String safeAddress = (event.shippingAddress() != null && !event.shippingAddress().isBlank())
                ? HtmlUtils.htmlEscape(event.shippingAddress().trim())
                : "Not provided";

        StringBuilder rowsHtml = new StringBuilder();
        if (event.items() != null) {
            for (OrderCreatedItem item : event.items()) {
                String safeItemName = HtmlUtils.htmlEscape(item.productName() != null ? item.productName() : "Product");
                String safeSku = HtmlUtils.htmlEscape(item.sku() != null ? item.sku() : "N/A");
                String unitPriceStr = formatCurrency(item.unitPrice(), currency);
                String lineTotalStr = formatCurrency(item.lineTotal(), currency);
                int qty = item.quantity() != null ? item.quantity() : 1;

                rowsHtml.append("<tr>\n")
                        .append("  <td><strong>").append(safeItemName).append("</strong><br>")
                        .append("  <span style=\"color: #64748b; font-size: 12px;\">SKU: ").append(safeSku).append("</span></td>\n")
                        .append("  <td style=\"text-align: center;\">").append(qty).append("</td>\n")
                        .append("  <td style=\"text-align: right;\">").append(unitPriceStr).append("</td>\n")
                        .append("  <td style=\"text-align: right; font-weight: 600;\">").append(lineTotalStr).append("</td>\n")
                        .append("</tr>\n");
            }
        }

        return orderConfirmationHtmlTemplate
                .replace("{{customerName}}", safeName)
                .replace("{{orderNumber}}", HtmlUtils.htmlEscape(event.orderNumber()))
                .replace("{{orderDate}}", dateStr)
                .replace("{{orderStatus}}", "CONFIRMED")
                .replace("{{totalAmountFormatted}}", formatCurrency(event.totalAmount(), currency))
                .replace("{{shippingAddress}}", safeAddress)
                .replace("{{frontendUrl}}", safeUrl)
                .replace("{{itemsTableRows}}", rowsHtml.toString());
    }

    /**
     * Renders plain-text order confirmation email.
     */
    public String renderOrderConfirmationPlainText(OrderCreatedEvent event, String customerName, String frontendUrl) {
        String cleanName = (customerName != null && !customerName.isBlank()) ? customerName.trim() : "Valued Customer";
        String cleanUrl = (frontendUrl != null && !frontendUrl.isBlank()) ? frontendUrl.trim() : "http://localhost:3000";
        String currency = (event.currency() != null && !event.currency().isBlank()) ? event.currency() : "USD";
        String dateStr = event.occurredAt() != null ? DATE_FORMATTER.format(event.occurredAt()) : "N/A";
        String address = (event.shippingAddress() != null && !event.shippingAddress().isBlank()) ? event.shippingAddress().trim() : "Not provided";

        StringBuilder itemsText = new StringBuilder();
        if (event.items() != null) {
            for (OrderCreatedItem item : event.items()) {
                String name = item.productName() != null ? item.productName() : "Product";
                String sku = item.sku() != null ? item.sku() : "N/A";
                int qty = item.quantity() != null ? item.quantity() : 1;
                itemsText.append("- ").append(name)
                        .append(" (SKU: ").append(sku).append(")")
                        .append(" x ").append(qty)
                        .append(" @ ").append(formatCurrency(item.unitPrice(), currency))
                        .append(" = ").append(formatCurrency(item.lineTotal(), currency))
                        .append("\n");
            }
        }

        return orderConfirmationTextTemplate
                .replace("{{customerName}}", cleanName)
                .replace("{{orderNumber}}", event.orderNumber())
                .replace("{{orderDate}}", dateStr)
                .replace("{{orderStatus}}", "CONFIRMED")
                .replace("{{totalAmountFormatted}}", formatCurrency(event.totalAmount(), currency))
                .replace("{{shippingAddress}}", address)
                .replace("{{frontendUrl}}", cleanUrl)
                .replace("{{itemsPlainText}}", itemsText.toString().trim());
    }

    /**
     * Renders HTML order cancellation email body.
     */
    public String renderOrderCancellationHtml(OrderCancelledEvent event, String customerName, String frontendUrl) {
        String safeName = (customerName != null && !customerName.isBlank())
                ? HtmlUtils.htmlEscape(customerName.trim())
                : "Valued Customer";
        String safeUrl = (frontendUrl != null && !frontendUrl.isBlank())
                ? frontendUrl.trim()
                : "http://localhost:3000";
        String currency = (event.currency() != null && !event.currency().isBlank()) ? event.currency() : "USD";
        String safeReason = (event.cancelReason() != null && !event.cancelReason().isBlank())
                ? HtmlUtils.htmlEscape(event.cancelReason().trim())
                : "Order cancelled per customer request or operational policy";

        return orderCancellationHtmlTemplate
                .replace("{{customerName}}", safeName)
                .replace("{{orderNumber}}", event.orderNumber())
                .replace("{{totalAmount}}", event.totalAmount() != null ? String.format(Locale.US, "%,.2f", event.totalAmount()) : "0.00")
                .replace("{{currency}}", currency)
                .replace("{{cancelReason}}", safeReason)
                .replace("{{frontendUrl}}", safeUrl);
    }

    /**
     * Renders plain-text order cancellation email body.
     */
    public String renderOrderCancellationPlainText(OrderCancelledEvent event, String customerName, String frontendUrl) {
        String cleanName = (customerName != null && !customerName.isBlank()) ? customerName.trim() : "Valued Customer";
        String cleanUrl = (frontendUrl != null && !frontendUrl.isBlank()) ? frontendUrl.trim() : "http://localhost:3000";
        String currency = (event.currency() != null && !event.currency().isBlank()) ? event.currency() : "USD";
        String reason = (event.cancelReason() != null && !event.cancelReason().isBlank())
                ? event.cancelReason().trim()
                : "Order cancelled per customer request or operational policy";

        return orderCancellationTextTemplate
                .replace("{{customerName}}", cleanName)
                .replace("{{orderNumber}}", event.orderNumber())
                .replace("{{totalAmount}}", event.totalAmount() != null ? String.format(Locale.US, "%,.2f", event.totalAmount()) : "0.00")
                .replace("{{currency}}", currency)
                .replace("{{cancelReason}}", reason)
                .replace("{{frontendUrl}}", cleanUrl);
    }

    private String formatCurrency(BigDecimal amount, String currency) {
        if (amount == null) {
            return "$0.00 " + currency;
        }
        return String.format(Locale.US, "$%,.2f %s", amount, currency);
    }
}
