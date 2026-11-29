package com.shopverse.aiservice.client.dto;

import java.util.List;

/**
 * Snapshot representing the outcome of a paginated product catalog retrieval from Product Service.
 * Explicitly indicates whether all pages were fetched successfully or if the page cap was reached before the end.
 */
public record ProductCatalogSnapshot(
        List<ProductSummaryDto> products,
        boolean complete,
        long totalElements,
        int totalPages,
        int pagesFetched
) {
    public static ProductCatalogSnapshot of(
            List<ProductSummaryDto> products,
            boolean complete,
            long totalElements,
            int totalPages,
            int pagesFetched) {
        return new ProductCatalogSnapshot(products, complete, totalElements, totalPages, pagesFetched);
    }
}
