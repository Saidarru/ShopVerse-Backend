package com.shopverse.productservice.service;

import com.shopverse.productservice.dto.AdminCategorySummaryResponse;
import com.shopverse.productservice.dto.AdminProductMetricsResponse;
import com.shopverse.productservice.dto.AdminStockAdjustmentRequest;
import com.shopverse.productservice.dto.PagedResponse;
import com.shopverse.productservice.dto.ProductResponse;
import com.shopverse.productservice.entity.Product;
import com.shopverse.productservice.entity.ProductStatus;
import com.shopverse.productservice.exception.InsufficientStockException;
import com.shopverse.productservice.exception.ResourceNotFoundException;
import com.shopverse.productservice.repository.ProductRepository;
import com.shopverse.productservice.repository.ProductReservationRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Service
public class AdminProductService {

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "id", "name", "sku", "price", "stockQuantity", "category", "status", "createdAt", "updatedAt"
    );

    private final ProductRepository productRepository;
    private final ProductReservationRepository reservationRepository;
    private final AdminAuditLogService auditLogService;

    public AdminProductService(
            ProductRepository productRepository,
            ProductReservationRepository reservationRepository,
            AdminAuditLogService auditLogService) {
        this.productRepository = productRepository;
        this.reservationRepository = reservationRepository;
        this.auditLogService = auditLogService;
    }

    @Transactional(readOnly = true)
    public PagedResponse<ProductResponse> searchProducts(
            int page,
            int size,
            String sort,
            String q,
            String category,
            ProductStatus status,
            String stockState,
            int lowStockThreshold) {
        if (page < 0) {
            throw new IllegalArgumentException("Page index must not be negative");
        }
        if (size < 1 || size > 100) {
            throw new IllegalArgumentException("Page size must be between 1 and 100");
        }
        if (lowStockThreshold < 1 || lowStockThreshold > 10000) {
            throw new IllegalArgumentException("Low stock threshold must be between 1 and 10000");
        }

        Sort sortSpec = parseSort(sort);
        Pageable pageable = PageRequest.of(page, size, sortSpec);

        String normalizedStockState = stockState != null && !stockState.isBlank()
                ? stockState.trim().toUpperCase()
                : "ALL";
        if (!Set.of("ALL", "IN_STOCK", "LOW_STOCK", "OUT_OF_STOCK").contains(normalizedStockState)) {
            throw new IllegalArgumentException("Invalid stockState filter: " + stockState);
        }

        Specification<Product> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (q != null && !q.isBlank()) {
                String pattern = "%" + q.trim().toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("name")), pattern),
                        cb.like(cb.lower(root.get("sku")), pattern),
                        cb.like(cb.lower(root.get("category")), pattern)
                ));
            }
            if (category != null && !category.isBlank()) {
                predicates.add(cb.equal(cb.lower(root.get("category")), category.trim().toLowerCase()));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            switch (normalizedStockState) {
                case "OUT_OF_STOCK" -> predicates.add(cb.lessThanOrEqualTo(root.get("stockQuantity"), 0));
                case "LOW_STOCK" -> predicates.add(cb.and(
                        cb.greaterThan(root.get("stockQuantity"), 0),
                        cb.lessThanOrEqualTo(root.get("stockQuantity"), lowStockThreshold)
                ));
                case "IN_STOCK" -> predicates.add(cb.greaterThan(root.get("stockQuantity"), 0));
                default -> {
                    // ALL: no stock filter
                }
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<ProductResponse> result = productRepository.findAll(spec, pageable).map(ProductResponse::fromEntity);
        return PagedResponse.fromPage(result);
    }

    @Transactional(readOnly = true)
    public AdminProductMetricsResponse getMetrics(int lowStockThreshold) {
        if (lowStockThreshold < 1 || lowStockThreshold > 10000) {
            throw new IllegalArgumentException("Low stock threshold must be between 1 and 10000");
        }
        long totalProducts = productRepository.count();
        long activeProducts = productRepository.countByStatus(ProductStatus.ACTIVE);
        long inactiveProducts = productRepository.countByStatus(ProductStatus.INACTIVE);
        long outOfStockProducts = productRepository.countOutOfStockProducts();
        long lowStockProducts = productRepository.countLowStockProducts(lowStockThreshold);
        long totalUnitsInStock = productRepository.sumStockQuantity();
        long distinctCategories = productRepository.countDistinctCategories();
        long activeReservedUnits = reservationRepository.countActiveReservedUnits(LocalDateTime.now());

        return new AdminProductMetricsResponse(
                totalProducts,
                activeProducts,
                inactiveProducts,
                outOfStockProducts,
                lowStockProducts,
                lowStockThreshold,
                totalUnitsInStock,
                distinctCategories,
                activeReservedUnits
        );
    }

    @Transactional(readOnly = true)
    public List<AdminCategorySummaryResponse> getCategorySummaries() {
        return productRepository.findCategorySummaries();
    }

    @Transactional
    public ProductResponse adjustStock(Long productId, AdminStockAdjustmentRequest request) {
        if (request.delta() == 0) {
            throw new IllegalArgumentException("Stock adjustment delta must be non-zero");
        }
        Product existing = productRepository.findById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + productId));

        int beforeStock = existing.getStockQuantity();
        String actor = auditLogService.currentActorEmail();
        int updatedRows = productRepository.adjustStockAtomically(
                productId,
                request.delta(),
                actor,
                LocalDateTime.now()
        );
        if (updatedRows == 0) {
            throw new InsufficientStockException(
                    "Cannot apply stock adjustment of " + request.delta() + " for product id " + productId +
                            " (current available stock is " + beforeStock + "): resulting stock cannot be negative."
            );
        }

        Product updated = productRepository.findById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + productId));

        auditLogService.record(
                "PRODUCT_STOCK_ADJUSTED",
                "PRODUCT",
                String.valueOf(productId),
                "stockQuantity=" + beforeStock,
                "stockQuantity=" + updated.getStockQuantity() + " (delta=" + request.delta() + ")",
                request.reason()
        );

        return ProductResponse.fromEntity(updated);
    }

    private Sort parseSort(String sortParam) {
        if (sortParam == null || sortParam.isBlank()) {
            return Sort.by(Sort.Direction.DESC, "id");
        }
        String[] parts = sortParam.split(",");
        String property = parts[0].trim();
        if (!ALLOWED_SORT_FIELDS.contains(property)) {
            throw new IllegalArgumentException("Invalid sort property: " + property);
        }
        Sort.Direction direction = Sort.Direction.DESC;
        if (parts.length > 1) {
            String dir = parts[1].trim().toUpperCase();
            if ("ASC".equals(dir)) {
                direction = Sort.Direction.ASC;
            } else if (!"DESC".equals(dir)) {
                throw new IllegalArgumentException("Invalid sort direction: " + parts[1]);
            }
        }
        return Sort.by(direction, property);
    }
}
