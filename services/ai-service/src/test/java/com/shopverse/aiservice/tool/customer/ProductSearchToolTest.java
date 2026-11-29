package com.shopverse.aiservice.tool.customer;

import com.shopverse.aiservice.client.ProductServiceClient;
import com.shopverse.aiservice.client.dto.ProductSummaryDto;
import com.shopverse.aiservice.exception.ProductServiceClientException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductSearchToolTest {

    @Mock
    private ProductServiceClient productServiceClient;

    private ProductSearchTool tool;

    @BeforeEach
    void setUp() {
        ProductSearchContextHolder.clear();
        tool = new ProductSearchTool(productServiceClient);
    }

    @AfterEach
    void tearDown() {
        ProductSearchContextHolder.clear();
    }

    @Test
    @DisplayName("Should return formatted products when matches are found and populate context holder")
    void searchProducts_success() {
        List<ProductSummaryDto> mockProducts = List.of(
                new ProductSummaryDto(1L, "MacBook Pro 16", "M3 Max Laptop", "MBP-16-M3",
                        BigDecimal.valueOf(2499.99), 10, "Laptops", "ACTIVE", "2026-11-15T10:00:00", "https://img.com/mbp.jpg"),
                new ProductSummaryDto(2L, "MacBook Air 15", "M3 Ultra-thin Laptop", "MBA-15-M3",
                        BigDecimal.valueOf(1299.99), 0, "Laptops", "ACTIVE", "2026-11-15T10:00:00", null)
        );

        when(productServiceClient.searchProducts("macbook", "Laptops", 5)).thenReturn(mockProducts);

        String result = tool.searchProducts("macbook", "Laptops", 5);

        assertThat(result).contains("Found 2 product(s):");
        assertThat(result).contains("MacBook Pro 16 (ID: 1, SKU: MBP-16-M3): Price $2499.99 USD, Stock: 10 in stock, Category: Laptops");
        assertThat(result).contains("MacBook Air 15 (ID: 2, SKU: MBA-15-M3): Price $1299.99 USD, Stock: Out of stock, Category: Laptops");

        // Verify ProductSearchContextHolder was populated
        List<ProductSummaryDto> captured = ProductSearchContextHolder.getFoundProducts();
        assertThat(captured).hasSize(2);
        assertThat(captured.get(0).id()).isEqualTo(1L);
        assertThat(captured.get(0).imageUrl()).isEqualTo("https://img.com/mbp.jpg");
        assertThat(captured.get(0).stockQuantity()).isEqualTo(10);
        assertThat(captured.get(1).id()).isEqualTo(2L);
        assertThat(captured.get(1).stockQuantity()).isEqualTo(0);
    }

    @Test
    @DisplayName("Should return no products found message when result is empty")
    void searchProducts_emptyResults() {
        when(productServiceClient.searchProducts(anyString(), anyString(), anyInt())).thenReturn(Collections.emptyList());

        String result = tool.searchProducts("nonexistent", "Unknown", 5);

        assertThat(result).isEqualTo("No products found matching the criteria.");
    }

    @Test
    @DisplayName("Should return graceful error message on client failure")
    void searchProducts_serviceExceptionHandled() {
        when(productServiceClient.searchProducts(anyString(), nullable(String.class), anyInt()))
                .thenThrow(new ProductServiceClientException("Product service down"));

        String result = tool.searchProducts("laptop", null, null);

        assertThat(result).isEqualTo("Product search is currently unavailable. Please try again later.");
    }
}
