package com.shopverse.aiservice.client.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

public record PagedProductResponseDto(
        List<ProductSummaryDto> content,
        @JsonProperty("page") @JsonAlias("pageNumber") int page,
        @JsonProperty("size") @JsonAlias("pageSize") int size,
        long totalElements,
        int totalPages,
        boolean last
) {
    // Backward-compatible accessors
    public int pageNumber() {
        return page;
    }

    public int pageSize() {
        return size;
    }
}
