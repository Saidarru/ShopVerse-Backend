package com.shopverse.paymentservice.util;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

public final class RazorpaySignatureUtil {

    private static final String HMAC_SHA256_ALGORITHM = "HmacSHA256";

    private RazorpaySignatureUtil() {}

    public static String calculateHmacSha256(byte[] data, String secret) {
        if (data == null || secret == null) {
            throw new IllegalArgumentException("Data and secret must not be null");
        }
        try {
            Mac mac = Mac.getInstance(HMAC_SHA256_ALGORITHM);
            SecretKeySpec secretKeySpec = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC_SHA256_ALGORITHM);
            mac.init(secretKeySpec);
            byte[] hash = mac.doFinal(data);
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new IllegalStateException("Failed to calculate HMAC-SHA256 signature", e);
        }
    }

    public static String calculateHmacSha256(String data, String secret) {
        if (data == null) {
            throw new IllegalArgumentException("Data must not be null");
        }
        return calculateHmacSha256(data.getBytes(StandardCharsets.UTF_8), secret);
    }

    public static boolean verifyPaymentSignature(String gatewayOrderId, String gatewayPaymentId, String signature, String secret) {
        if (gatewayOrderId == null || gatewayPaymentId == null || signature == null || secret == null) {
            return false;
        }
        String payload = gatewayOrderId + "|" + gatewayPaymentId;
        String expected = calculateHmacSha256(payload, secret);
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                signature.getBytes(StandardCharsets.UTF_8)
        );
    }

    public static boolean verifyWebhookSignature(byte[] rawPayload, String signature, String webhookSecret) {
        if (rawPayload == null || signature == null || webhookSecret == null) {
            return false;
        }
        String expected = calculateHmacSha256(rawPayload, webhookSecret);
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                signature.getBytes(StandardCharsets.UTF_8)
        );
    }
}

