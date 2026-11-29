package com.shopverse.orderservice.exception;

public class InventoryAllocationException extends RuntimeException {

    private final Long productId;
    private final String reason;
    private final String cleanDetail;
    private final Integer availableStock;
    private final Integer requestedQuantity;

    public InventoryAllocationException(Long productId, String reason) {
        this(productId, reason, null, null, null);
    }

    public InventoryAllocationException(String message) {
        this(null, message, message, null, null);
    }

    public InventoryAllocationException(Long productId, String reason, String cleanDetail, Integer availableStock, Integer requestedQuantity) {
        // Retired: super(String.format("Inventory reservation failed for product ID %d: %s", productId, reason)); which leaked raw JSON
        super(cleanDetail != null && !cleanDetail.isBlank() ? cleanDetail : String.format("Inventory reservation failed for product ID %d: %s", productId, reason));
        this.productId = productId;
        this.reason = reason;
        this.cleanDetail = cleanDetail;
        this.availableStock = availableStock;
        this.requestedQuantity = requestedQuantity;
    }

    public Long getProductId() {
        return productId;
    }

    public String getReason() {
        return reason;
    }

    public String getCleanDetail() {
        return cleanDetail;
    }

    public Integer getAvailableStock() {
        return availableStock;
    }

    public Integer getRequestedQuantity() {
        return requestedQuantity;
    }
}

