package com.shopverse.orderservice.service;

/**
 * Resolved immutable shipping and billing address snapshots prepared before order persistence.
 */
public record ResolvedCheckoutAddresses(
        Long shippingAddressId,
        String shippingAddress,
        String shippingAddressSnapshotJson,
        Long billingAddressId,
        String billingAddress,
        String billingAddressSnapshotJson
) {
}
