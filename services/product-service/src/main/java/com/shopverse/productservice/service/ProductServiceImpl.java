package com.shopverse.productservice.service;

import com.shopverse.productservice.dto.BatchProductItemResponse;
import com.shopverse.productservice.dto.BatchProductRequest;
import com.shopverse.productservice.dto.BatchProductResponse;
import com.shopverse.productservice.dto.PagedResponse;
import com.shopverse.productservice.dto.ProductCreateRequest;
import com.shopverse.productservice.dto.ProductResponse;
import com.shopverse.productservice.dto.ProductStatusUpdateRequest;
import com.shopverse.productservice.dto.ProductUpdateRequest;
import com.shopverse.productservice.entity.Product;
import com.shopverse.productservice.entity.ProductStatus;
import com.shopverse.productservice.exception.DuplicateSkuException;
import com.shopverse.productservice.exception.ResourceNotFoundException;
import com.shopverse.productservice.repository.ProductRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class ProductServiceImpl implements ProductService {

    private static final Logger log = LoggerFactory.getLogger(ProductServiceImpl.class);
    private static final Set<String> ALLOWED_SORT_PROPERTIES = Set.of(
            "id", "name", "price", "stockQuantity", "category", "createdAt", "updatedAt"
    );

    private final ProductRepository productRepository;
    private final AdminAuditLogService adminAuditLogService;

    public ProductServiceImpl(ProductRepository productRepository) {
        this(productRepository, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public ProductServiceImpl(ProductRepository productRepository, AdminAuditLogService adminAuditLogService) {
        this.productRepository = productRepository;
        this.adminAuditLogService = adminAuditLogService;
    }

    @Override
    @Transactional
    public ProductResponse createProduct(ProductCreateRequest request) {
        String normalizedSku = request.sku().trim();
        String actor = getCurrentActor();
        log.info("Creating product with SKU: {} by actor: {}", normalizedSku, actor);

        if (productRepository.existsBySku(normalizedSku)) {
            log.warn("Product creation rejected: SKU '{}' already exists", normalizedSku);
            throw new DuplicateSkuException("Product with SKU '" + normalizedSku + "' already exists");
        }

        Product product = Product.createNew(
                request.name().trim(),
                request.description() != null ? request.description().trim() : null,
                normalizedSku,
                request.price(),
                request.stockQuantity(),
                request.category().trim(),
                request.imageUrl() != null ? request.imageUrl().trim() : null,
                actor
        );

        try {
            Product saved = productRepository.save(product);
            log.info("Product created successfully with ID: {}, SKU: {}", saved.getId(), saved.getSku());
            recordAuditIfAvailable(
                    "PRODUCT_CREATED",
                    String.valueOf(saved.getId()),
                    null,
                    "sku=" + saved.getSku() + ",status=" + saved.getStatus() + ",stock=" + saved.getStockQuantity(),
                    "Catalog item created"
            );
            return ProductResponse.fromEntity(saved);
        } catch (DataIntegrityViolationException ex) {
            log.warn("Database unique constraint race condition on SKU: {}", normalizedSku);
            throw new DuplicateSkuException("Product with SKU '" + normalizedSku + "' already exists");
        }
    }

    @Override
    @Transactional(readOnly = true)
    public ProductResponse getProductById(Long id) {
        log.debug("Fetching product by ID: {}", id);
        return productRepository.findById(id)
                .map(ProductResponse::fromEntity)
                .orElseThrow(() -> new ResourceNotFoundException("Product with ID " + id + " not found"));
    }

    @Override
    @Transactional(readOnly = true)
    public ProductResponse getProductBySku(String sku) {
        String normalizedSku = sku.trim();
        log.debug("Fetching product by SKU: {}", normalizedSku);
        return productRepository.findBySku(normalizedSku)
                .map(ProductResponse::fromEntity)
                .orElseThrow(() -> new ResourceNotFoundException("Product with SKU '" + normalizedSku + "' not found"));
    }

    @Override
    @Transactional(readOnly = true)
    public BatchProductResponse getProductsBatch(BatchProductRequest request) {
        if (request == null || request.productIds() == null || request.productIds().isEmpty()) {
            throw new IllegalArgumentException("Product IDs list cannot be null or empty");
        }
        if (request.productIds().size() > 100) {
            throw new IllegalArgumentException("Batch size cannot exceed 100 items");
        }
        for (Long id : request.productIds()) {
            if (id == null || id <= 0) {
                throw new IllegalArgumentException("Invalid product ID: all IDs must be positive non-null numbers");
            }
        }

        log.debug("Processing batch product lookup for {} requested IDs", request.productIds().size());

        // Deduplicate requested IDs while strictly preserving the requested order
        List<Long> distinctIds = request.productIds().stream()
                .distinct()
                .toList();

        Map<Long, Product> productMap = productRepository.findAllById(distinctIds).stream()
                .collect(Collectors.toMap(Product::getId, p -> p));

        List<BatchProductItemResponse> results = new ArrayList<>(distinctIds.size());
        for (Long id : distinctIds) {
            Product product = productMap.get(id);
            if (product == null) {
                results.add(BatchProductItemResponse.notFound(id));
            } else if (product.getStatus() == ProductStatus.ACTIVE) {
                results.add(BatchProductItemResponse.available(product));
            } else {
                results.add(BatchProductItemResponse.inactive(product));
            }
        }

        return new BatchProductResponse(results);
    }

    @Override
    @Transactional(readOnly = true)
    public PagedResponse<ProductResponse> getProducts(int page, int size, String sort, String category, ProductStatus status) {
        if (page < 0) {
            throw new IllegalArgumentException("Page index must not be less than zero");
        }
        if (size < 1 || size > 100) {
            throw new IllegalArgumentException("Page size must be between 1 and 100");
        }

        Sort parsedSort = parseSort(sort);
        Pageable pageable = PageRequest.of(page, size, parsedSort);

        // Security rule: Exclude inactive products from public catalogue by default;
        // only administrators can view inactive or all products.
        boolean isAdmin = isCurrentUserAdmin();
        ProductStatus effectiveStatus;
        if (!isAdmin) {
            effectiveStatus = ProductStatus.ACTIVE;
        } else {
            effectiveStatus = status; // May be null to return all products
        }

        Specification<Product> spec = (root, query, cb) -> null;
        if (effectiveStatus != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), effectiveStatus));
        }
        if (category != null && !category.isBlank()) {
            spec = spec.and((root, query, cb) -> cb.equal(cb.lower(root.get("category")), category.trim().toLowerCase()));
        }

        Page<ProductResponse> productPage = productRepository.findAll(spec, pageable)
                .map(ProductResponse::fromEntity);

        return PagedResponse.fromPage(productPage);
    }

    @Override
    @Transactional
    public ProductResponse updateProduct(Long id, ProductUpdateRequest request) {
        String actor = getCurrentActor();
        log.info("Updating product ID: {} by actor: {}", id, actor);

        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product with ID " + id + " not found"));

        String beforeState = "price=" + product.getPrice() + ",stock=" + product.getStockQuantity() + ",category=" + product.getCategory();
        product.setName(request.name().trim());
        product.setDescription(request.description() != null ? request.description().trim() : null);
        product.setPrice(request.price());
        if (request.stockQuantity() != null) {
            product.setStockQuantity(request.stockQuantity());
        }
        product.setCategory(request.category().trim());
        if (request.imageUrl() != null) {
            product.setImageUrl(request.imageUrl().trim());
        }
        product.setModifiedBy(actor);

        Product updated = productRepository.save(product);
        log.info("Product ID: {} updated successfully by actor: {}", id, actor);
        recordAuditIfAvailable(
                "PRODUCT_UPDATED",
                String.valueOf(id),
                beforeState,
                "price=" + updated.getPrice() + ",stock=" + updated.getStockQuantity() + ",category=" + updated.getCategory(),
                "Catalog item updated"
        );
        return ProductResponse.fromEntity(updated);
    }

    @Override
    @Transactional
    public ProductResponse updateProductStatus(Long id, ProductStatusUpdateRequest request) {
        String actor = getCurrentActor();
        log.info("Updating status for product ID: {} to {} by actor: {}", id, request.status(), actor);

        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product with ID " + id + " not found"));

        if (product.getStatus() != request.status()) {
            ProductStatus beforeStatus = product.getStatus();
            product.setStatus(request.status());
            product.setModifiedBy(actor);
            product = productRepository.save(product);
            log.info("Product ID: {} status transitioned to {} by actor: {}", id, request.status(), actor);
            recordAuditIfAvailable(
                    "PRODUCT_STATUS_CHANGED",
                    String.valueOf(id),
                    beforeStatus.name(),
                    request.status().name(),
                    "Product status updated"
            );
        }

        return ProductResponse.fromEntity(product);
    }

    @Override
    @Transactional
    public void deactivateProduct(Long id) {
        String actor = getCurrentActor();
        log.info("Deactivating product ID: {} by actor: {}", id, actor);

        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product with ID " + id + " not found"));

        if (product.getStatus() == ProductStatus.INACTIVE) {
            log.info("Product ID: {} is already INACTIVE. Deactivation idempotent.", id);
            return;
        }

        ProductStatus beforeStatus = product.getStatus();
        product.setStatus(ProductStatus.INACTIVE);
        product.setModifiedBy(actor);
        productRepository.save(product);
        log.info("Product ID: {} soft-deactivated successfully by actor: {}", id, actor);
        recordAuditIfAvailable(
                "PRODUCT_DEACTIVATED",
                String.valueOf(id),
                beforeStatus.name(),
                ProductStatus.INACTIVE.name(),
                "Product deactivated"
        );
    }

    private Sort parseSort(String sortParam) {
        if (sortParam == null || sortParam.isBlank()) {
            return Sort.by(Sort.Direction.DESC, "id");
        }

        String[] parts = sortParam.split(",");
        String property = parts[0].trim();
        if (!ALLOWED_SORT_PROPERTIES.contains(property)) {
            throw new IllegalArgumentException("Invalid sort property: '" + property + "'. Allowed properties: " + ALLOWED_SORT_PROPERTIES);
        }

        Sort.Direction direction = Sort.Direction.DESC;
        if (parts.length > 1 && "asc".equalsIgnoreCase(parts[1].trim())) {
            direction = Sort.Direction.ASC;
        }

        return Sort.by(direction, property);
    }

    private String getCurrentActor() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getName())) {
            if (auth.getPrincipal() instanceof Jwt jwt) {
                String email = jwt.getClaimAsString("email");
                if (email != null && !email.isBlank()) {
                    return email;
                }
            }
            return auth.getName();
        }
        return "SYSTEM";
    }

    private boolean isCurrentUserAdmin() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            return false;
        }
        return auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()) || "ADMIN".equals(a.getAuthority()));
    }

    private void recordAuditIfAvailable(
            String actionType,
            String resourceId,
            String beforeState,
            String afterState,
            String reason) {
        if (adminAuditLogService != null) {
            adminAuditLogService.record(actionType, "PRODUCT", resourceId, beforeState, afterState, reason);
        }
    }
}
