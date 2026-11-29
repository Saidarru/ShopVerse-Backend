package com.shopverse.orderservice.exception;

import com.shopverse.orderservice.dto.PricingItemDiff;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;

public class PricingConflictException extends RuntimeException {

    private final String errorCode;
    private final BigDecimal expectedTotalAmount;
    private final BigDecimal actualTotalAmount;
    private final String currency;
    private final List<PricingItemDiff> changedItems;

    public PricingConflictException(
            String errorCode,
            BigDecimal expectedTotalAmount,
            BigDecimal actualTotalAmount,
            String currency,
            List<PricingItemDiff> changedItems) {
        super(String.format("Checkout pricing conflict detected [%s]: expected total %s %s, actual total %s %s with %d changed item(s)",
                errorCode,
                expectedTotalAmount != null ? expectedTotalAmount.toPlainString() : "null",
                currency,
                actualTotalAmount != null ? actualTotalAmount.toPlainString() : "null",
                currency,
                changedItems != null ? changedItems.size() : 0));
        this.errorCode = errorCode;
        this.expectedTotalAmount = expectedTotalAmount;
        this.actualTotalAmount = actualTotalAmount;
        this.currency = currency;
        this.changedItems = changedItems != null ? List.copyOf(changedItems) : Collections.emptyList();
    }

    public String getErrorCode() {
        return errorCode;
    }

    public BigDecimal getExpectedTotalAmount() {
        return expectedTotalAmount;
    }

    public BigDecimal getActualTotalAmount() {
        return actualTotalAmount;
    }

    public String getCurrency() {
        return currency;
    }

    public List<PricingItemDiff> getChangedItems() {
        return changedItems;
    }
}
