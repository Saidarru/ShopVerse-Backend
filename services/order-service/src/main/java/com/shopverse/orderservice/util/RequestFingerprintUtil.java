package com.shopverse.orderservice.util;

import com.shopverse.orderservice.dto.CreateOrderRequest;
import com.shopverse.orderservice.dto.ExpectedOrderItemRequest;
import com.shopverse.orderservice.dto.OrderItemRequest;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.Collectors;

public final class RequestFingerprintUtil {

    private RequestFingerprintUtil() {
    }

    public static String calculateFingerprint(CreateOrderRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Request cannot be null");
        }

        List<OrderItemRequest> sortedItems = request.items() != null
                ? request.items().stream()
                        .sorted(Comparator.comparing(OrderItemRequest::productId))
                        .toList()
                : List.of();

        String itemsString = sortedItems.stream()
                .map(i -> i.productId() + ":" + i.quantity())
                .collect(Collectors.joining(","));

        String shipping = request.shippingAddress() != null ? request.shippingAddress().trim().toLowerCase() : "";
        String billing = request.billingAddress() != null ? request.billingAddress().trim().toLowerCase() : shipping;

        String expectedTotalStr = request.expectedTotalAmount() != null
                ? request.expectedTotalAmount().stripTrailingZeros().toPlainString()
                : "";
        String expectedCurrencyStr = request.expectedCurrency() != null
                ? request.expectedCurrency().trim().toUpperCase()
                : "";
        String expectedItemsStr = "";
        if (request.expectedItems() != null) {
            expectedItemsStr = request.expectedItems().stream()
                    .sorted(Comparator.comparing(ExpectedOrderItemRequest::productId))
                    .map(i -> i.productId() + ":" + i.quantity() + ":" + (i.expectedUnitPrice() != null ? i.expectedUnitPrice().stripTrailingZeros().toPlainString() : ""))
                    .collect(Collectors.joining(","));
        }

        String raw = itemsString + "|" + shipping + "|" + billing + "|" + expectedTotalStr + "|" + expectedCurrencyStr + "|" + expectedItemsStr;
        String shipIdStr = request.shippingAddressId() != null ? String.valueOf(request.shippingAddressId()) : "";
        String billIdStr = request.billingAddressId() != null
                ? String.valueOf(request.billingAddressId())
                : ((request.billingAddress() == null || request.billingAddress().isBlank()) ? shipIdStr : "");
        if (!shipIdStr.isEmpty() || !billIdStr.isEmpty()) {
            raw = raw + "|addr:" + shipIdStr + ":" + billIdStr;
        }

        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", e);
        }
    }
}


