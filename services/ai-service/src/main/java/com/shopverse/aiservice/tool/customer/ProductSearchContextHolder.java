package com.shopverse.aiservice.tool.customer;

import com.shopverse.aiservice.client.dto.ProductSummaryDto;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Thread-local context holder to capture authoritative products retrieved by customer tools
 * during an active AI chat request execution. Allows ChatService to enrich ChatResponse with
 * typed structured ProductCardDto records without parsing free-form LLM prose.
 */
public final class ProductSearchContextHolder {

    private static final ThreadLocal<List<ProductSummaryDto>> FOUND_PRODUCTS = ThreadLocal.withInitial(ArrayList::new);

    private ProductSearchContextHolder() {}

    public static void setFoundProducts(List<ProductSummaryDto> products) {
        if (products != null) {
            FOUND_PRODUCTS.set(new ArrayList<>(products));
        } else {
            FOUND_PRODUCTS.set(new ArrayList<>());
        }
    }

    public static void appendFoundProducts(List<ProductSummaryDto> products) {
        if (products != null && !products.isEmpty()) {
            List<ProductSummaryDto> current = FOUND_PRODUCTS.get();
            if (current == null) {
                current = new ArrayList<>();
                FOUND_PRODUCTS.set(current);
            }
            current.addAll(products);
        }
    }

    public static List<ProductSummaryDto> getFoundProducts() {
        List<ProductSummaryDto> list = FOUND_PRODUCTS.get();
        return list != null ? Collections.unmodifiableList(list) : Collections.emptyList();
    }

    public static List<ProductSummaryDto> getAndClear() {
        List<ProductSummaryDto> result = new ArrayList<>(getFoundProducts());
        FOUND_PRODUCTS.remove();
        return result;
    }

    public static void clear() {
        FOUND_PRODUCTS.remove();
    }
}
