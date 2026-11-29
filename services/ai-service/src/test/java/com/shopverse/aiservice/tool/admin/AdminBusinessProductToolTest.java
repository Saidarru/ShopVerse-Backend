package com.shopverse.aiservice.tool.admin;

import com.shopverse.aiservice.client.ProductServiceClient;
import com.shopverse.aiservice.client.dto.AdminCategorySummaryDto;
import com.shopverse.aiservice.client.dto.AdminProductMetricsDto;
import com.shopverse.aiservice.client.dto.ProductSummaryDto;
import com.shopverse.aiservice.exception.ProductServiceClientException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminBusinessProductToolTest {

    @Mock
    private ProductServiceClient productServiceClient;

    private AdminBusinessProductTool tool;

    @BeforeEach
    void setUp() {
        tool = new AdminBusinessProductTool(productServiceClient);

        SecurityContext securityContext = mock(SecurityContext.class);
        Authentication auth = mock(Authentication.class);
        Jwt jwt = mock(Jwt.class);
        when(jwt.getTokenValue()).thenReturn("test-admin-jwt-token");
        when(auth.getPrincipal()).thenReturn(jwt);
        when(securityContext.getAuthentication()).thenReturn(auth);
        SecurityContextHolder.setContext(securityContext);
    }

    @Test
    @DisplayName("Should format product inventory metrics correctly")
    void getProductInventoryMetrics_success() {
        AdminProductMetricsDto metrics = new AdminProductMetricsDto(
                50L, 45L, 5L, 3L, 8L, 10, 1200L, 6L, 14L
        );

        when(productServiceClient.getAdminProductMetrics(anyInt(), any())).thenReturn(Optional.of(metrics));

        String result = tool.getProductInventoryMetrics(10);

        assertThat(result).contains("Product Catalog & Inventory Health Metrics:");
        assertThat(result).contains("Total Catalog Products: 50 (Active: 45, Inactive: 5)");
        assertThat(result).contains("Total Stock Units: 1200 across 6 distinct categories");
        assertThat(result).contains("Inventory Alerts (threshold <= 10):");
        assertThat(result).contains("Out of Stock Products: 3");
        assertThat(result).contains("Low Stock Products: 8");
        assertThat(result).contains("Active In-Flight Reserved Units: 14");
    }

    @Test
    @DisplayName("Should format low stock products list correctly")
    void getLowStockProducts_success() {
        List<ProductSummaryDto> products = List.of(
                new ProductSummaryDto(10L, "USB-C Hub Multiport", "7-in-1 Hub", "HUB-7IN1",
                        BigDecimal.valueOf(39.99), 2, "Accessories", "ACTIVE", "2026-11-18T10:00:00"),
                new ProductSummaryDto(11L, "Mechanical Gaming Mouse", "RGB Mouse", "MOUSE-RGB",
                        BigDecimal.valueOf(59.99), 0, "Peripherals", "ACTIVE", "2026-11-18T10:00:00")
        );

        when(productServiceClient.getLowStockProducts(anyInt(), anyInt(), any())).thenReturn(products);

        String result = tool.getLowStockProducts(5, 10);

        assertThat(result).contains("Low Stock Products (threshold <= 5, 2 items):");
        assertThat(result).contains("USB-C Hub Multiport (SKU: HUB-7IN1) | Stock: 2 | Category: Accessories | Price: $39.99");
        assertThat(result).contains("Mechanical Gaming Mouse (SKU: MOUSE-RGB) | Stock: 0 | Category: Peripherals | Price: $59.99");
    }

    @Test
    @DisplayName("Should return message when no products are low stock")
    void getLowStockProducts_empty() {
        when(productServiceClient.getLowStockProducts(anyInt(), anyInt(), any())).thenReturn(Collections.emptyList());

        String result = tool.getLowStockProducts(5, 10);

        assertThat(result).isEqualTo("No low-stock products found below threshold 5.");
    }

    @Test
    @DisplayName("Should format category inventory breakdown correctly")
    void getCategoryInventoryBreakdown_success() {
        List<AdminCategorySummaryDto> categories = List.of(
                new AdminCategorySummaryDto("Laptops", 15L, 14L, 1L),
                new AdminCategorySummaryDto("Accessories", 25L, 23L, 2L)
        );

        when(productServiceClient.getCategorySummaries(any())).thenReturn(categories);

        String result = tool.getCategoryInventoryBreakdown();

        assertThat(result).contains("Category Inventory Breakdown (2 categories):");
        assertThat(result).contains("- Laptops: 15 total products (Active: 14, Out of Stock: 1)");
        assertThat(result).contains("- Accessories: 25 total products (Active: 23, Out of Stock: 2)");
    }

    @Test
    @DisplayName("Should handle product service exception gracefully")
    void getProductInventoryMetrics_handlesException() {
        when(productServiceClient.getAdminProductMetrics(anyInt(), any()))
                .thenThrow(new ProductServiceClientException("Product service timeout"));

        String result = tool.getProductInventoryMetrics(null);

        assertThat(result).contains("Unable to retrieve inventory metrics from Product Service: Product service timeout");
    }
}
