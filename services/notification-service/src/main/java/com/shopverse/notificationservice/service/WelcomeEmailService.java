package com.shopverse.notificationservice.service;

import com.shopverse.notificationservice.config.NotificationProperties;
import com.shopverse.notificationservice.event.OrderCancelledEvent;
import com.shopverse.notificationservice.event.OrderCreatedEvent;
import com.shopverse.notificationservice.event.UserRegisteredEvent;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.io.UnsupportedEncodingException;

/**
 * Service orchestrating the construction and transmission of HTML welcome emails.
 */
@Service
public class WelcomeEmailService {

    private static final Logger log = LoggerFactory.getLogger(WelcomeEmailService.class);

    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final NotificationProperties notificationProperties;
    private final TemplateRenderer templateRenderer;

    public WelcomeEmailService(
            ObjectProvider<JavaMailSender> mailSenderProvider,
            NotificationProperties notificationProperties,
            TemplateRenderer templateRenderer) {
        this.mailSenderProvider = mailSenderProvider;
        this.notificationProperties = notificationProperties;
        this.templateRenderer = templateRenderer;
    }

    /**
     * Processes a user registration event and delivers a welcome email.
     *
     * @param event valid user registered event
     * @return outcome detailing whether the email was delivered, skipped, or failed
     */
    public EmailDeliveryResult sendWelcomeEmail(UserRegisteredEvent event) {
        String recipient = event.email().toLowerCase().trim();
        String maskedRecipient = maskEmail(recipient);

        if (!notificationProperties.isDeliveryEnabled()) {
            String msg = "Email delivery disabled (app.notifications.email.delivery-enabled=false). Welcome email skipped for " + maskedRecipient;
            log.info("{}", msg);
            return EmailDeliveryResult.skipped(recipient, msg);
        }

        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        if (mailSender == null) {
            String msg = "JavaMailSender bean is unavailable. Email delivery cannot proceed.";
            log.error("Failed to deliver welcome email to {}: {}", maskedRecipient, msg);
            throw new IllegalStateException(msg);
        }

        String from = notificationProperties.getFrom();
        String fromName = notificationProperties.getFromName();
        String frontendUrl = notificationProperties.getFrontendUrl();

        if (from == null || from.isBlank()) {
            throw new IllegalStateException("Email delivery is enabled, but 'app.notifications.email.from' is not configured.");
        }

        String subject = "Welcome to ShopVerse, " + event.name() + "!";
        String htmlBody = templateRenderer.renderHtml(event.name(), frontendUrl);
        String textBody = templateRenderer.renderPlainText(event.name(), frontendUrl);

        try {
            MimeMessage mimeMessage = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, true, "UTF-8");

            helper.setFrom(from, fromName);
            helper.setTo(recipient);
            helper.setSubject(subject);
            helper.setText(textBody, htmlBody);

            log.info("Transmitting welcome email to {} via SMTP...", maskedRecipient);
            mailSender.send(mimeMessage);
            // Retired: log.info("Welcome email successfully sent to {}", maskedRecipient); (misleadingly implies verified inbox delivery)
            log.info("Welcome email accepted by SMTP gateway for delivery to {}", maskedRecipient);

            return EmailDeliveryResult.delivered(recipient);
        } catch (MessagingException | UnsupportedEncodingException e) {
            log.error("Failed to construct MIME message for {}: {}", maskedRecipient, e.getMessage());
            throw new IllegalArgumentException("Invalid message configuration: " + e.getMessage(), e);
        } catch (MailException e) {
            log.error("Transient SMTP error occurred while transmitting email to {}: {}", maskedRecipient, e.getMessage());
            throw e; // Propagate for Kafka consumer bounded retry
        }
    }

    /**
     * Processes an order creation event and delivers an HTML order confirmation email.
     *
     * @param event valid order created event
     * @return outcome detailing whether the email was delivered, skipped, or failed
     */
    public EmailDeliveryResult sendOrderConfirmationEmail(OrderCreatedEvent event) {
        String recipient = event.customerEmail().toLowerCase().trim();
        String maskedRecipient = maskEmail(recipient);

        if (!notificationProperties.isDeliveryEnabled()) {
            String msg = "Email delivery disabled (app.notifications.email.delivery-enabled=false). Order confirmation email skipped for order " + event.orderNumber();
            log.info("{}", msg);
            return EmailDeliveryResult.skipped(recipient, msg);
        }

        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        if (mailSender == null) {
            String msg = "JavaMailSender bean is unavailable. Email delivery cannot proceed.";
            log.error("Failed to deliver order confirmation email to {}: {}", maskedRecipient, msg);
            throw new IllegalStateException(msg);
        }

        String from = notificationProperties.getFrom();
        String fromName = notificationProperties.getFromName();
        String frontendUrl = notificationProperties.getFrontendUrl();

        if (from == null || from.isBlank()) {
            throw new IllegalStateException("Email delivery is enabled, but 'app.notifications.email.from' is not configured.");
        }

        String subject = "Order Confirmed: #" + event.orderNumber() + " - ShopVerse";
        String htmlBody = templateRenderer.renderOrderConfirmationHtml(event, "Valued Customer", frontendUrl);
        String textBody = templateRenderer.renderOrderConfirmationPlainText(event, "Valued Customer", frontendUrl);

        try {
            MimeMessage mimeMessage = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, true, "UTF-8");

            helper.setFrom(from, fromName);
            helper.setTo(recipient);
            helper.setSubject(subject);
            helper.setText(textBody, htmlBody);

            log.info("Transmitting order confirmation email for order {} to {} via SMTP...", event.orderNumber(), maskedRecipient);
            mailSender.send(mimeMessage);
            // Retired: log.info("Order confirmation email successfully sent for order {} to {}", event.orderNumber(), maskedRecipient);
            log.info("Order confirmation email accepted by SMTP gateway for order {} to {}", event.orderNumber(), maskedRecipient);

            return EmailDeliveryResult.delivered(recipient);
        } catch (MessagingException | UnsupportedEncodingException e) {
            log.error("Failed to construct MIME message for order {} (recipient: {}): {}", event.orderNumber(), maskedRecipient, e.getMessage());
            throw new IllegalArgumentException("Invalid message configuration: " + e.getMessage(), e);
        } catch (MailException e) {
            log.error("Transient SMTP error occurred while transmitting order confirmation email to {}: {}", maskedRecipient, e.getMessage());
            throw e; // Propagate for Kafka consumer bounded retry
        }
    }

    /**
     * Processes an order cancellation event and delivers an HTML order cancellation / refund notice email.
     *
     * @param event valid order cancelled event
     * @return outcome detailing whether the email was delivered, skipped, or failed
     */
    public EmailDeliveryResult sendOrderCancellationEmail(OrderCancelledEvent event) {
        String recipient = event.customerEmail().toLowerCase().trim();
        String maskedRecipient = maskEmail(recipient);

        if (!notificationProperties.isDeliveryEnabled()) {
            String msg = "Email delivery disabled (app.notifications.email.delivery-enabled=false). Order cancellation email skipped for order " + event.orderNumber();
            log.info("{}", msg);
            return EmailDeliveryResult.skipped(recipient, msg);
        }

        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        if (mailSender == null) {
            String msg = "JavaMailSender bean is unavailable. Email delivery cannot proceed.";
            log.error("Failed to deliver order cancellation email to {}: {}", maskedRecipient, msg);
            throw new IllegalStateException(msg);
        }

        String from = notificationProperties.getFrom();
        String fromName = notificationProperties.getFromName();
        String frontendUrl = notificationProperties.getFrontendUrl();

        if (from == null || from.isBlank()) {
            throw new IllegalStateException("Email delivery is enabled, but 'app.notifications.email.from' is not configured.");
        }

        String subject = "Order Cancelled: #" + event.orderNumber() + " - ShopVerse";
        String htmlBody = templateRenderer.renderOrderCancellationHtml(event, "Valued Customer", frontendUrl);
        String textBody = templateRenderer.renderOrderCancellationPlainText(event, "Valued Customer", frontendUrl);

        try {
            MimeMessage mimeMessage = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, true, "UTF-8");

            helper.setFrom(from, fromName);
            helper.setTo(recipient);
            helper.setSubject(subject);
            helper.setText(textBody, htmlBody);

            log.info("Transmitting order cancellation email for order {} to {} via SMTP...", event.orderNumber(), maskedRecipient);
            mailSender.send(mimeMessage);
            log.info("Order cancellation email accepted by SMTP gateway for order {} to {}", event.orderNumber(), maskedRecipient);

            return EmailDeliveryResult.delivered(recipient);
        } catch (MessagingException | UnsupportedEncodingException e) {
            log.error("Failed to construct MIME message for cancelled order {} (recipient: {}): {}", event.orderNumber(), maskedRecipient, e.getMessage());
            throw new IllegalArgumentException("Invalid message configuration: " + e.getMessage(), e);
        } catch (MailException e) {
            log.error("Transient SMTP error occurred while transmitting order cancellation email to {}: {}", maskedRecipient, e.getMessage());
            throw e;
        }
    }

    private String maskEmail(String email) {
        if (email == null || !email.contains("@")) {
            return "***";
        }
        int atIndex = email.indexOf('@');
        String namePart = email.substring(0, atIndex);
        String domainPart = email.substring(atIndex);
        if (namePart.length() <= 2) {
            return namePart.charAt(0) + "***" + domainPart;
        }
        return namePart.charAt(0) + "***" + namePart.charAt(namePart.length() - 1) + domainPart;
    }
}

