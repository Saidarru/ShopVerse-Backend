package com.shopverse.aiservice.client.dto;

import java.util.List;

public record AdminPagedResponseDto<T>(
        List<T> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean last
) {
    public AdminPagedResponseDto {
        if (content == null) {
            content = List.of();
        }
    }
}
