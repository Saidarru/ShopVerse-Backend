package com.shopverse.paymentservice.provider;

public interface PaymentProvider {

    PaymentProviderResult charge(ChargeCommand command);

    PaymentProviderResult refund(RefundCommand command);

    PaymentSessionResult createSession(SessionCreateCommand command);

    boolean verifyPaymentSignature(String gatewayOrderId, String gatewayPaymentId, String signature);

    boolean verifyWebhookSignature(byte[] rawPayload, String signature);

    PaymentStatusResult fetchPaymentStatus(String gatewayOrderId, String gatewayPaymentId);

    PaymentStatusResult fetchRefundStatus(String refundTransactionId, String gatewayPaymentId);
}
