package com.shopverse.aiservice.tool.admin;

import com.shopverse.aiservice.client.ProductServiceClient;
import com.shopverse.aiservice.client.dto.AdminCategorySummaryDto;
import com.shopverse.aiservice.client.dto.AdminProductMetricsDto;
import com.shopverse.aiservice.client.dto.ProductSummaryDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * Administrative read-only tool providing product catalog metrics, low-stock alerts,
 * and category inventory summaries to the ShopVerse Admin AI Agent.
 *
 * Strictly read-only; never adjusts stock or updates catalog records.
 */
@Component
public class AdminBusinessProductTool {

    private static final Logger log = LoggerFactory.getLogger(AdminBusinessProductTool.class);

    private final ProductServiceClient productServiceClient;

    public AdminBusinessProductTool(ProductServiceClient productServiceClient) {
        this.productServiceClient = productServiceClient;
    }

    @Tool(description = "Retrieve overall product catalog and inventory health metrics: total products, active/inactive counts, out-of-stock products, low-stock products, distinct categories, and total units in stock.")
    public String getProductInventoryMetrics(
            @ToolParam(description = "Threshold below which products are flagged as low stock (default 10)", required = false)
            Integer lowStockThreshold) {

        String adminJwt = resolveAdminJwt();
        int threshold = (lowStockThreshold == null || lowStockThreshold <= 0) ? 10 : lowStockThreshold;

        try {
            Optional<AdminProductMetricsDto> metricsOpt = productServiceClient.getAdminProductMetrics(threshold, adminJwt);
            if (metricsOpt.isEmpty()) {
                return "Product inventory metrics are currently unavailable.";
            }

            AdminProductMetricsDto m = metricsOpt.get();
            StringBuilder sb = new StringBuilder();
            sb.append("Product Catalog & Inventory Health Metrics:\n");
            sb.append(String.format("- Total Catalog Products: %d (Active: %d, Inactive: %d)\n",
                    m.totalProducts(), m.activeProducts(), m.inactiveProducts()));
            sb.append(String.format("- Total Stock Units: %d across %d distinct categories\n",
                    m.totalUnitsInStock(), m.distinctCategories()));
            sb.append(String.format("- Inventory Alerts (threshold <= %d):\n", m.lowStockThreshold()));
            sb.append(String.format("  * Out of Stock Products: %d\n", m.outOfStockProducts()));
            sb.append(String.format("  * Low Stock Products: %d\n", m.lowStockProducts()));
            if (m.activeReservedUnits() > 0) {
                sb.append(String.format("  * Active In-Flight Reserved Units: %d\n", m.activeReservedUnits()));
            }

            return sb.toString().trim();
        } catch (Exception ex) {
            log.error("Failed to retrieve product metrics: {}", ex.getMessage());
            return "Unable to retrieve inventory metrics from Product Service: " + ex.getMessage();
        }
    }

    @Tool(description = "Retrieve products that are currently low on stock (stock <= threshold) or completely out of stock. Returns up to 20 products.")
    public String getLowStockProducts(
            @ToolParam(description = "Stock threshold below which a product is considered low stock (default 10)", required = false)
            Integer lowStockThreshold,
            @ToolParam(description = "Maximum products to return (1-20, default 10)", required = false)
            Integer limit) {

        String adminJwt = resolveAdminJwt();
        int threshold = (lowStockThreshold == null || lowStockThreshold <= 0) ? 10 : lowStockThreshold;
        int effectiveLimit = (limit == null || limit <= 0) ? 10 : Math.min(limit, 20);

        try {
            List<ProductSummaryDto> products = productServiceClient.getLowStockProducts(threshold, effectiveLimit, adminJwt);
            if (products == null || products.isEmpty()) {
                return String.format("No low-stock products found below threshold %d.", threshold);
            }

            StringBuilder sb = new StringBuilder();
            sb.append(String.format("Low Stock Products (threshold <= %d, %d items):\n", threshold, products.size()));
            for (int i = 0; i < products.size(); i++) {
                ProductSummaryDto p = products.get(i);
                sb.append(String.format("%d. %s (SKU: %s) | Stock: %d | Category: %s | Price: $%s\n",
                        i + 1,
                        p.name(),
                        p.sku() != null ? p.sku() : "N/A",
                        p.stockQuantity(),
                        p.category() != null ? p.category() : "General",
                        p.price()));
            }

            return sb.toString().trim();
        } catch (Exception ex) {
            log.error("Failed to retrieve low-stock products: {}", ex.getMessage());
            return "Unable to retrieve low-stock products from Product Service: " + ex.getMessage();
        }
    }

    @Tool(description = "Retrieve catalog breakdown by product category, showing product counts, active counts, and out-of-stock counts per category.")
    public String getCategoryInventoryBreakdown() {
        String adminJwt = resolveAdminJwt();
        try {
            List<AdminCategorySummaryDto> categories = productServiceClient.getCategorySummaries(adminJwt);
            if (categories == null || categories.isEmpty()) {
                return "No category summaries found in product catalog.";
            }

            StringBuilder sb = new StringBuilder();
            sb.append(String.format("Category Inventory Breakdown (%d categories):\n", categories.size()));
            for (AdminCategorySummaryDto c : categories) {
                sb.append(String.format("- %s: %d total products (Active: %d, Out of Stock: %d)\n",
                        c.category(), c.totalCount(), c.activeCount(), c.outOfStockCount()));
            }

            return sb.toString().trim();
        } catch (Exception ex) {
            log.error("Failed to retrieve category summaries: {}", ex.getMessage());
            return "Unable to retrieve category summaries from Product Service: " + ex.getMessage();
        }
    }

    private String resolveAdminJwt() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) {
            return null;
        }
        if (auth.getPrincipal() instanceof Jwt jwt) {
            return jwt.getTokenValue();
        }
        if (auth instanceof JwtAuthenticationToken jat) {
            return jat.getToken().getTokenValue();
        }
        if (auth.getCredentials() instanceof String cred && !cred.isBlank() && !"n/a".equals(cred)) {
            return cred;
        }
        return null;
    }
}
