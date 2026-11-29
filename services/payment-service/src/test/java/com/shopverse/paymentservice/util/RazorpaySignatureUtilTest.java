package com.shopverse.paymentservice.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RazorpaySignatureUtilTest {

    private static final String SECRET = "test_secret_key_12345";
    private static final String WEBHOOK_SECRET = "webhook_secret_xyz789";

    @Test
    @DisplayName("Should compute reproducible HMAC-SHA256 hex string")
    void shouldComputeHmacSha256Hex() {
        String data = "order_12345|pay_67890";
        String signature = RazorpaySignatureUtil.calculateHmacSha256(data, SECRET);

        assertThat(signature).isNotNull().hasSize(64); // SHA-256 hex is 64 characters
        // Verify deterministic idempotency
        String signature2 = RazorpaySignatureUtil.calculateHmacSha256(data, SECRET);
        assertThat(signature).isEqualTo(signature2);
    }

    @Test
    @DisplayName("Should verify valid payment signature")
    void shouldVerifyValidPaymentSignature() {
        String orderId = "order_EKwxwAgItmmMnv";
        String paymentId = "pay_29MoE43WmfdQPl";
        String signature = RazorpaySignatureUtil.calculateHmacSha256(orderId + "|" + paymentId, SECRET);

        boolean isValid = RazorpaySignatureUtil.verifyPaymentSignature(orderId, paymentId, signature, SECRET);

        assertThat(isValid).isTrue();
    }

    @Test
    @DisplayName("Should reject invalid or tampered payment signature")
    void shouldRejectTamperedPaymentSignature() {
        String orderId = "order_EKwxwAgItmmMnv";
        String paymentId = "pay_29MoE43WmfdQPl";
        String tamperedSignature = "invalid_signature_hex_value_0123456789abcdef0123456789abcdef01234567";

        boolean isValid = RazorpaySignatureUtil.verifyPaymentSignature(orderId, paymentId, tamperedSignature, SECRET);

        assertThat(isValid).isFalse();
    }

    @Test
    @DisplayName("Should reject payment signature with wrong secret")
    void shouldRejectPaymentSignatureWithWrongSecret() {
        String orderId = "order_EKwxwAgItmmMnv";
        String paymentId = "pay_29MoE43WmfdQPl";
        String signature = RazorpaySignatureUtil.calculateHmacSha256(orderId + "|" + paymentId, SECRET);

        boolean isValid = RazorpaySignatureUtil.verifyPaymentSignature(orderId, paymentId, signature, "different_secret");

        assertThat(isValid).isFalse();
    }

    @Test
    @DisplayName("Should safely return false on null parameters for payment signature")
    void shouldReturnFalseOnNullPaymentSignatureParameters() {
        assertThat(RazorpaySignatureUtil.verifyPaymentSignature(null, "pay_1", "sig", SECRET)).isFalse();
        assertThat(RazorpaySignatureUtil.verifyPaymentSignature("ord_1", null, "sig", SECRET)).isFalse();
        assertThat(RazorpaySignatureUtil.verifyPaymentSignature("ord_1", "pay_1", null, SECRET)).isFalse();
        assertThat(RazorpaySignatureUtil.verifyPaymentSignature("ord_1", "pay_1", "sig", null)).isFalse();
    }

    @Test
    @DisplayName("Should verify valid webhook signature on raw bytes")
    void shouldVerifyValidWebhookSignature() {
        byte[] payload = "{\"event\":\"payment.captured\",\"payload\":{}}".getBytes(StandardCharsets.UTF_8);
        String signature = RazorpaySignatureUtil.calculateHmacSha256(payload, WEBHOOK_SECRET);

        boolean isValid = RazorpaySignatureUtil.verifyWebhookSignature(payload, signature, WEBHOOK_SECRET);

        assertThat(isValid).isTrue();
    }

    @Test
    @DisplayName("Should reject tampered webhook payload")
    void shouldRejectTamperedWebhookPayload() {
        byte[] payload = "{\"event\":\"payment.captured\"}".getBytes(StandardCharsets.UTF_8);
        String signature = RazorpaySignatureUtil.calculateHmacSha256(payload, WEBHOOK_SECRET);

        byte[] tamperedPayload = "{\"event\":\"payment.captured\",\"tampered\":true}".getBytes(StandardCharsets.UTF_8);
        boolean isValid = RazorpaySignatureUtil.verifyWebhookSignature(tamperedPayload, signature, WEBHOOK_SECRET);

        assertThat(isValid).isFalse();
    }

    @Test
    @DisplayName("Should return false on null parameters for webhook signature")
    void shouldReturnFalseOnNullWebhookParameters() {
        byte[] payload = "{}".getBytes(StandardCharsets.UTF_8);
        assertThat(RazorpaySignatureUtil.verifyWebhookSignature(null, "sig", WEBHOOK_SECRET)).isFalse();
        assertThat(RazorpaySignatureUtil.verifyWebhookSignature(payload, null, WEBHOOK_SECRET)).isFalse();
        assertThat(RazorpaySignatureUtil.verifyWebhookSignature(payload, "sig", null)).isFalse();
    }

    @Test
    @DisplayName("Should throw IllegalArgumentException when data or secret is null")
    void shouldThrowWhenNullInputsToCalculateHmac() {
        assertThatThrownBy(() -> RazorpaySignatureUtil.calculateHmacSha256((String) null, SECRET))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RazorpaySignatureUtil.calculateHmacSha256("test", null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}

