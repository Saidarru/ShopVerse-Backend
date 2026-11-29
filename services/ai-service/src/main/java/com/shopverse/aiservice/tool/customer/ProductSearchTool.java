package com.shopverse.aiservice.tool.customer;

import com.shopverse.aiservice.client.ProductServiceClient;
import com.shopverse.aiservice.client.dto.ProductSummaryDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Controlled customer-facing read-only tool for searching products in the ShopVerse catalogue.
 */
@Component
public class ProductSearchTool {

    private static final Logger log = LoggerFactory.getLogger(ProductSearchTool.class);
    private final ProductServiceClient productServiceClient;

    public ProductSearchTool(ProductServiceClient productServiceClient) {
        this.productServiceClient = productServiceClient;
    }

    @Tool(description = "Search active products in the ShopVerse catalog by optional search query and category. Returns concise list of matching products with name, price, stock status, category, and SKU.")
    public String searchProducts(
            @ToolParam(description = "Keywords to search for in product title, description, or SKU. Optional.", required = false)
            String query,
            @ToolParam(description = "Product category filter (e.g. 'Smartphones', 'Electronics', 'Clothing'). Optional.", required = false)
            String category,
            @ToolParam(description = "Maximum number of results to return (1-20, default 5). Optional.", required = false)
            Integer limit) {
        log.info("Executing ProductSearchTool: query='{}', category='{}', limit={}", query, category, limit);
        try {
            int maxResults = (limit != null && limit > 0) ? Math.min(limit, 20) : 5;
            List<ProductSummaryDto> products = productServiceClient.searchProducts(query, category, maxResults);
            if (products == null || products.isEmpty()) {
                return "No products found matching the criteria.";
            }
            ProductSearchContextHolder.appendFoundProducts(products);
            StringBuilder sb = new StringBuilder();
            sb.append("Found ").append(products.size()).append(" product(s):\n");
            for (int i = 0; i < products.size(); i++) {
                ProductSummaryDto p = products.get(i);
                String stockStatus = (p.stockQuantity() != null && p.stockQuantity() > 0)
                        ? p.stockQuantity() + " in stock"
                        : "Out of stock";
                sb.append(String.format("%d. %s (ID: %d, SKU: %s): Price $%s USD, Stock: %s, Category: %s. %s\n",
                        i + 1, p.name(), p.id(), p.sku(), p.price(), stockStatus,
                        p.category() != null ? p.category() : "General",
                        p.description() != null ? p.description() : ""));
            }
            return sb.toString().trim();
        } catch (Exception ex) {
            log.error("ProductSearchTool execution failed: {}", ex.getMessage());
            return "Product search is currently unavailable. Please try again later.";
        }
    }
}
