package com.shopverse.paymentservice.service;

import com.shopverse.paymentservice.dto.InternalRefundRequest;
import com.shopverse.paymentservice.dto.PaymentResponse;
import com.shopverse.paymentservice.dto.ProcessPaymentRequest;
import com.shopverse.paymentservice.dto.RefundRequest;
import com.shopverse.paymentservice.dto.VerifyPaymentRequest;
import com.shopverse.paymentservice.entity.PaymentStatus;

public interface PaymentService {

    PaymentResponse processPayment(
            String idempotencyKey,
            ProcessPaymentRequest request,
            Long authenticatedUserId,
            boolean isAdmin,
            String outcomeOverride
    );

    PaymentResponse processPayment(
            String idempotencyKey,
            ProcessPaymentRequest request,
            Long authenticatedUserId,
            boolean isAdmin,
            String outcomeOverride,
            String customerJwt
    );

    PaymentResponse getPaymentById(
            String paymentId,
            Long authenticatedUserId,
            boolean isAdmin
    );

    PaymentResponse getPaymentByOrderNumber(
            String orderNumber,
            Long authenticatedUserId,
            boolean isAdmin
    );

    PaymentResponse refundPayment(
            String paymentId,
            String idempotencyKey,
            RefundRequest request
    );

    PaymentResponse processInternalRefund(
            String paymentId,
            String idempotencyKey,
            InternalRefundRequest request
    );


    PaymentResponse verifyPayment(
            VerifyPaymentRequest request,
            Long authenticatedUserId,
            boolean isAdmin
    );

    PaymentResponse applyPaymentResult(
            String orderNumber,
            String gatewayOrderId,
            String gatewayPaymentId,
            PaymentStatus status,
            String failureReason
    );

    void processWebhook(
            byte[] rawPayload,
            String signature
    );

    java.util.List<PaymentResponse> getPendingRefundsForAdmin();
}
