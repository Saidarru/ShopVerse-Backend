package com.shopverse.notificationservice.service;

import com.shopverse.notificationservice.config.NotificationProperties;
import com.shopverse.notificationservice.event.OrderCancelledEvent;
import com.shopverse.notificationservice.event.UserRegisteredEvent;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

import java.time.Instant;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class WelcomeEmailServiceTest {

    @Mock
    private ObjectProvider<JavaMailSender> mailSenderProvider;

    @Mock
    private JavaMailSender mailSender;

    @Mock
    private TemplateRenderer templateRenderer;

    private NotificationProperties properties;
    private WelcomeEmailService emailService;

    private final UserRegisteredEvent sampleEvent = new UserRegisteredEvent(
            "evt-12345",
            "USER_REGISTERED",
            Instant.now(),
            1L,
            "Jane Doe",
            "jane.doe@example.com"
    );

    @BeforeEach
    void setUp() {
        properties = new NotificationProperties();
        properties.setFrom("noreply@shopverse.com");
        properties.setFromName("ShopVerse");
        properties.setFrontendUrl("http://localhost:3000");

        emailService = new WelcomeEmailService(mailSenderProvider, properties, templateRenderer);
    }

    @Test
    @DisplayName("sendWelcomeEmail: when delivery is disabled, returns SKIPPED with zero SMTP calls")
    void sendWelcomeEmail_DeliveryDisabled_SkipsSending() {
        properties.setDeliveryEnabled(false);

        EmailDeliveryResult result = emailService.sendWelcomeEmail(sampleEvent);

        assertThat(result.status()).isEqualTo(EmailDeliveryResult.Status.SKIPPED);
        assertThat(result.recipient()).isEqualTo("jane.doe@example.com");
        verifyNoInteractions(mailSenderProvider);
        verifyNoInteractions(templateRenderer);
    }

    @Test
    @DisplayName("sendWelcomeEmail: when delivery is enabled, builds and transmits MimeMessage via JavaMailSender")
    void sendWelcomeEmail_DeliveryEnabled_SendsMimeMessage() {
        properties.setDeliveryEnabled(true);
        when(mailSenderProvider.getIfAvailable()).thenReturn(mailSender);

        MimeMessage mimeMessage = new MimeMessage(Session.getInstance(new Properties()));
        when(mailSender.createMimeMessage()).thenReturn(mimeMessage);

        when(templateRenderer.renderHtml("Jane Doe", "http://localhost:3000"))
                .thenReturn("<html><body>Welcome Jane</body></html>");
        when(templateRenderer.renderPlainText("Jane Doe", "http://localhost:3000"))
                .thenReturn("Welcome Jane plain text");

        EmailDeliveryResult result = emailService.sendWelcomeEmail(sampleEvent);

        assertThat(result.status()).isEqualTo(EmailDeliveryResult.Status.DELIVERED);
        assertThat(result.recipient()).isEqualTo("jane.doe@example.com");

        verify(mailSender).send(mimeMessage);
        verify(templateRenderer).renderHtml("Jane Doe", "http://localhost:3000");
        verify(templateRenderer).renderPlainText("Jane Doe", "http://localhost:3000");
    }

    @Test
    @DisplayName("sendWelcomeEmail: when delivery is enabled but JavaMailSender is unavailable, throws IllegalStateException")
    void sendWelcomeEmail_MailSenderUnavailable_ThrowsIllegalStateException() {
        properties.setDeliveryEnabled(true);
        when(mailSenderProvider.getIfAvailable()).thenReturn(null);

        assertThatThrownBy(() -> emailService.sendWelcomeEmail(sampleEvent))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JavaMailSender bean is unavailable");
    }

    @Test
    @DisplayName("sendWelcomeEmail: when delivery is enabled but 'from' address is blank, throws IllegalStateException")
    void sendWelcomeEmail_MissingFromAddress_ThrowsIllegalStateException() {
        properties.setDeliveryEnabled(true);
        properties.setFrom("   ");
        when(mailSenderProvider.getIfAvailable()).thenReturn(mailSender);

        assertThatThrownBy(() -> emailService.sendWelcomeEmail(sampleEvent))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("app.notifications.email.from");
    }

    @Test
    @DisplayName("sendWelcomeEmail: when SMTP server fails, propagates MailSendException for consumer retry")
    void sendWelcomeEmail_SmtpFailure_PropagatesException() {
        properties.setDeliveryEnabled(true);
        when(mailSenderProvider.getIfAvailable()).thenReturn(mailSender);

        MimeMessage mimeMessage = new MimeMessage(Session.getInstance(new Properties()));
        when(mailSender.createMimeMessage()).thenReturn(mimeMessage);
        when(templateRenderer.renderHtml(anyString(), anyString())).thenReturn("<html>Welcome</html>");
        when(templateRenderer.renderPlainText(anyString(), anyString())).thenReturn("Welcome plain text");

        doThrow(new MailSendException("SMTP server connection timed out"))
                .when(mailSender).send(any(MimeMessage.class));

        assertThatThrownBy(() -> emailService.sendWelcomeEmail(sampleEvent))
                .isInstanceOf(MailSendException.class)
                .hasMessageContaining("SMTP server connection timed out");
    }

    @Test
    @DisplayName("sendOrderCancellationEmail: when delivery is enabled, builds and transmits cancellation MimeMessage")
    void sendOrderCancellationEmail_DeliveryEnabled_SendsMimeMessage() {
        properties.setDeliveryEnabled(true);
        when(mailSenderProvider.getIfAvailable()).thenReturn(mailSender);

        MimeMessage mimeMessage = new MimeMessage(Session.getInstance(new Properties()));
        when(mailSender.createMimeMessage()).thenReturn(mimeMessage);

        OrderCancelledEvent cancelledEvent = new OrderCancelledEvent(
                "evt-cancel-100",
                "ORDER_CANCELLED",
                Instant.now(),
                "ORD-CAN-100",
                42L,
                "buyer@example.com",
                new java.math.BigDecimal("120.00"),
                "USD",
                "Customer requested cancellation",
                java.util.List.of()
        );

        when(templateRenderer.renderOrderCancellationHtml(eq(cancelledEvent), anyString(), eq("http://localhost:3000")))
                .thenReturn("<html><body>Order Cancelled</body></html>");
        when(templateRenderer.renderOrderCancellationPlainText(eq(cancelledEvent), anyString(), eq("http://localhost:3000")))
                .thenReturn("Order Cancelled Plain");

        EmailDeliveryResult result = emailService.sendOrderCancellationEmail(cancelledEvent);

        assertThat(result.status()).isEqualTo(EmailDeliveryResult.Status.DELIVERED);
        assertThat(result.recipient()).isEqualTo("buyer@example.com");

        verify(mailSender).send(mimeMessage);
        verify(templateRenderer).renderOrderCancellationHtml(eq(cancelledEvent), anyString(), eq("http://localhost:3000"));
        verify(templateRenderer).renderOrderCancellationPlainText(eq(cancelledEvent), anyString(), eq("http://localhost:3000"));
    }
}
