package com.shopverse.productservice.service;

import com.shopverse.productservice.dto.BatchProductItemResponse;
import com.shopverse.productservice.dto.BatchProductRequest;
import com.shopverse.productservice.dto.BatchProductResponse;
import com.shopverse.productservice.dto.PagedResponse;
import com.shopverse.productservice.dto.ProductAvailabilityStatus;
import com.shopverse.productservice.dto.ProductCreateRequest;
import com.shopverse.productservice.dto.ProductResponse;
import com.shopverse.productservice.dto.ProductStatusUpdateRequest;
import com.shopverse.productservice.dto.ProductUpdateRequest;
import com.shopverse.productservice.entity.Product;
import com.shopverse.productservice.entity.ProductStatus;
import com.shopverse.productservice.exception.DuplicateSkuException;
import com.shopverse.productservice.exception.ResourceNotFoundException;
import com.shopverse.productservice.repository.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock
    private ProductRepository productRepository;

    private ProductServiceImpl productService;

    @BeforeEach
    void setUp() {
        productService = new ProductServiceImpl(productRepository);
        SecurityContextHolder.clearContext();
    }

    private Product createSampleProduct(Long id, String sku, ProductStatus status) {
        return new Product(
                id,
                "Sample Product",
                "Sample Description",
                sku,
                new BigDecimal("99.99"),
                20,
                "Electronics",
                status,
                "admin@shopverse.com",
                LocalDateTime.now(),
                LocalDateTime.now()
        );
    }

    @Test
    @DisplayName("createProduct: Valid payload creates active product with audit actor")
    void createProduct_Success() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("admin@shopverse.com", null,
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN")))
        );

        ProductCreateRequest request = new ProductCreateRequest(
                "Gaming Laptop",
                "High performance laptop",
                "LAPTOP-001",
                new BigDecimal("1299.99"),
                10,
                "Computers"
        );

        when(productRepository.existsBySku("LAPTOP-001")).thenReturn(false);

        Product saved = new Product(
                1L,
                "Gaming Laptop",
                "High performance laptop",
                "LAPTOP-001",
                new BigDecimal("1299.99"),
                10,
                "Computers",
                ProductStatus.ACTIVE,
                "admin@shopverse.com",
                LocalDateTime.now(),
                LocalDateTime.now()
        );
        when(productRepository.save(any(Product.class))).thenReturn(saved);

        ProductResponse response = productService.createProduct(request);

        assertThat(response.id()).isEqualTo(1L);
        assertThat(response.sku()).isEqualTo("LAPTOP-001");
        assertThat(response.status()).isEqualTo(ProductStatus.ACTIVE);
        assertThat(response.modifiedBy()).isEqualTo("admin@shopverse.com");

        ArgumentCaptor<Product> captor = ArgumentCaptor.forClass(Product.class);
        verify(productRepository).save(captor.capture());
        Product captured = captor.getValue();
        assertThat(captured.getSku()).isEqualTo("LAPTOP-001");
        assertThat(captured.getStatus()).isEqualTo(ProductStatus.ACTIVE);
        assertThat(captured.getModifiedBy()).isEqualTo("admin@shopverse.com");
    }

    @Test
    @DisplayName("createProduct: Throws DuplicateSkuException when SKU already exists")
    void createProduct_DuplicateSku_ThrowsDuplicateSkuException() {
        ProductCreateRequest request = new ProductCreateRequest(
                "Duplicate Item",
                null,
                "EXISTING-SKU",
                new BigDecimal("49.99"),
                5,
                "Books"
        );

        when(productRepository.existsBySku("EXISTING-SKU")).thenReturn(true);

        assertThatThrownBy(() -> productService.createProduct(request))
                .isInstanceOf(DuplicateSkuException.class)
                .hasMessageContaining("EXISTING-SKU");

        verify(productRepository, never()).save(any(Product.class));
    }

    @Test
    @DisplayName("createProduct: Translates database DataIntegrityViolationException to DuplicateSkuException")
    void createProduct_DatabaseRaceCondition_ThrowsDuplicateSkuException() {
        ProductCreateRequest request = new ProductCreateRequest(
                "Item",
                null,
                "RACE-SKU",
                new BigDecimal("19.99"),
                5,
                "Books"
        );

        when(productRepository.existsBySku("RACE-SKU")).thenReturn(false);
        when(productRepository.save(any(Product.class)))
                .thenThrow(new DataIntegrityViolationException("Unique constraint violation"));

        assertThatThrownBy(() -> productService.createProduct(request))
                .isInstanceOf(DuplicateSkuException.class)
                .hasMessageContaining("RACE-SKU");
    }

    @Test
    @DisplayName("getProductById: Returns product when ID exists")
    void getProductById_Success() {
        Product product = createSampleProduct(10L, "SKU-10", ProductStatus.ACTIVE);
        when(productRepository.findById(10L)).thenReturn(Optional.of(product));

        ProductResponse response = productService.getProductById(10L);

        assertThat(response.id()).isEqualTo(10L);
        assertThat(response.sku()).isEqualTo("SKU-10");
    }

    @Test
    @DisplayName("getProductById: Throws ResourceNotFoundException when ID does not exist")
    void getProductById_NotFound_ThrowsException() {
        when(productRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> productService.getProductById(999L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("999");
    }

    @Test
    @DisplayName("getProductBySku: Returns product when SKU exists")
    void getProductBySku_Success() {
        Product product = createSampleProduct(20L, "UNIQUE-SKU", ProductStatus.ACTIVE);
        when(productRepository.findBySku("UNIQUE-SKU")).thenReturn(Optional.of(product));

        ProductResponse response = productService.getProductBySku("UNIQUE-SKU");

        assertThat(response.id()).isEqualTo(20L);
        assertThat(response.sku()).isEqualTo("UNIQUE-SKU");
    }

    @Test
    @DisplayName("getProductBySku: Throws ResourceNotFoundException when SKU does not exist")
    void getProductBySku_NotFound_ThrowsException() {
        when(productRepository.findBySku("MISSING-SKU")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> productService.getProductBySku("MISSING-SKU"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("MISSING-SKU");
    }

    @Test
    @DisplayName("getProducts: Anonymous or non-admin user is restricted to ACTIVE products only")
    void getProducts_NonAdmin_RestrictedToActive() {
        Product product = createSampleProduct(1L, "ACTIVE-SKU", ProductStatus.ACTIVE);
        PageImpl<Product> page = new PageImpl<>(List.of(product));

        when(productRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(page);

        // Anonymous user passes status=INACTIVE, but service must enforce ACTIVE
        PagedResponse<ProductResponse> result = productService.getProducts(0, 20, "id,desc", "Electronics", ProductStatus.INACTIVE);

        assertThat(result.content()).hasSize(1);
        assertThat(result.content().get(0).status()).isEqualTo(ProductStatus.ACTIVE);
    }

    @Test
    @DisplayName("getProducts: Admin user can inspect all products or filter by INACTIVE")
    void getProducts_Admin_CanInspectInactive() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("admin@shopverse.com", null,
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN")))
        );

        Product inactiveProduct = createSampleProduct(2L, "INACTIVE-SKU", ProductStatus.INACTIVE);
        PageImpl<Product> page = new PageImpl<>(List.of(inactiveProduct));

        when(productRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(page);

        PagedResponse<ProductResponse> result = productService.getProducts(0, 20, "id,desc", null, ProductStatus.INACTIVE);

        assertThat(result.content()).hasSize(1);
        assertThat(result.content().get(0).status()).isEqualTo(ProductStatus.INACTIVE);
    }

    @Test
    @DisplayName("getProducts: Rejects negative page index")
    void getProducts_NegativePage_ThrowsException() {
        assertThatThrownBy(() -> productService.getProducts(-1, 20, "id,desc", null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Page index");
    }

    @Test
    @DisplayName("getProducts: Rejects page size less than 1 or greater than 100")
    void getProducts_InvalidPageSize_ThrowsException() {
        assertThatThrownBy(() -> productService.getProducts(0, 0, "id,desc", null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Page size");

        assertThatThrownBy(() -> productService.getProducts(0, 101, "id,desc", null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Page size");
    }

    @Test
    @DisplayName("getProducts: Rejects unpermitted sort property")
    void getProducts_InvalidSortProperty_ThrowsException() {
        assertThatThrownBy(() -> productService.getProducts(0, 20, "passwordHash,desc", null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid sort property");
    }

    @Test
    @DisplayName("updateProduct: Updates editable fields and records modified_by actor")
    void updateProduct_Success() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("editor@shopverse.com", null,
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN")))
        );

        Product existing = createSampleProduct(5L, "SKU-5", ProductStatus.ACTIVE);
        when(productRepository.findById(5L)).thenReturn(Optional.of(existing));
        when(productRepository.save(any(Product.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ProductUpdateRequest updateRequest = new ProductUpdateRequest(
                "Updated Name",
                "Updated Desc",
                new BigDecimal("149.99"),
                50,
                "Home & Kitchen"
        );

        ProductResponse response = productService.updateProduct(5L, updateRequest);

        assertThat(response.name()).isEqualTo("Updated Name");
        assertThat(response.description()).isEqualTo("Updated Desc");
        assertThat(response.price()).isEqualTo(new BigDecimal("149.99"));
        assertThat(response.stockQuantity()).isEqualTo(50);
        assertThat(response.category()).isEqualTo("Home & Kitchen");
        assertThat(response.modifiedBy()).isEqualTo("editor@shopverse.com");
    }

    @Test
    @DisplayName("updateProduct: Preserves existing stockQuantity when request omits stockQuantity")
    void updateProduct_NullStockQuantity_PreservesExistingStock() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("editor@shopverse.com", null,
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN")))
        );

        Product existing = createSampleProduct(5L, "SKU-5", ProductStatus.ACTIVE);
        existing.setStockQuantity(27);
        when(productRepository.findById(5L)).thenReturn(Optional.of(existing));
        when(productRepository.save(any(Product.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ProductUpdateRequest updateRequest = new ProductUpdateRequest(
                "Updated Name",
                "Updated Desc",
                new BigDecimal("149.99"),
                null,
                "Home & Kitchen"
        );

        ProductResponse response = productService.updateProduct(5L, updateRequest);

        assertThat(response.name()).isEqualTo("Updated Name");
        assertThat(response.price()).isEqualTo(new BigDecimal("149.99"));
        assertThat(response.stockQuantity()).isEqualTo(27);
        assertThat(response.modifiedBy()).isEqualTo("editor@shopverse.com");
    }

    @Test
    @DisplayName("updateProductStatus: Successfully updates lifecycle status")
    void updateProductStatus_Success() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("manager@shopverse.com", null,
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN")))
        );

        Product existing = createSampleProduct(8L, "SKU-8", ProductStatus.ACTIVE);
        when(productRepository.findById(8L)).thenReturn(Optional.of(existing));
        when(productRepository.save(any(Product.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ProductStatusUpdateRequest request = new ProductStatusUpdateRequest(ProductStatus.INACTIVE);
        ProductResponse response = productService.updateProductStatus(8L, request);

        assertThat(response.status()).isEqualTo(ProductStatus.INACTIVE);
        assertThat(response.modifiedBy()).isEqualTo("manager@shopverse.com");
    }

    @Test
    @DisplayName("deactivateProduct: Sets status to INACTIVE and saves actor")
    void deactivateProduct_Success() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("admin@shopverse.com", null,
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN")))
        );

        Product existing = createSampleProduct(15L, "SKU-15", ProductStatus.ACTIVE);
        when(productRepository.findById(15L)).thenReturn(Optional.of(existing));

        productService.deactivateProduct(15L);

        assertThat(existing.getStatus()).isEqualTo(ProductStatus.INACTIVE);
        assertThat(existing.getModifiedBy()).isEqualTo("admin@shopverse.com");
        verify(productRepository).save(existing);
    }

    @Test
    @DisplayName("deactivateProduct: Idempotent when product is already INACTIVE")
    void deactivateProduct_AlreadyInactive_Idempotent() {
        Product existing = createSampleProduct(16L, "SKU-16", ProductStatus.INACTIVE);
        when(productRepository.findById(16L)).thenReturn(Optional.of(existing));

        productService.deactivateProduct(16L);

        verify(productRepository, never()).save(any(Product.class));
    }

    @Test
    @DisplayName("deactivateProduct: Throws ResourceNotFoundException when product does not exist")
    void deactivateProduct_NotFound_ThrowsException() {
        when(productRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> productService.deactivateProduct(99L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("99");
    }

    @Test
    @DisplayName("getProductsBatch: Returns AVAILABLE items for active products")
    void getProductsBatch_AllActive_ReturnsAvailableItems() {
        Product p1 = createSampleProduct(1L, "SKU-1", ProductStatus.ACTIVE);
        Product p2 = createSampleProduct(2L, "SKU-2", ProductStatus.ACTIVE);
        when(productRepository.findAllById(List.of(1L, 2L))).thenReturn(List.of(p1, p2));

        BatchProductResponse response = productService.getProductsBatch(new BatchProductRequest(List.of(1L, 2L)));

        assertThat(response).isNotNull();
        assertThat(response.products()).hasSize(2);
        assertThat(response.products().get(0).id()).isEqualTo(1L);
        assertThat(response.products().get(0).availabilityStatus()).isEqualTo(ProductAvailabilityStatus.AVAILABLE);
        assertThat(response.products().get(0).name()).isEqualTo("Sample Product");
        assertThat(response.products().get(0).price()).isEqualByComparingTo(new BigDecimal("99.99"));
        assertThat(response.products().get(1).id()).isEqualTo(2L);
        assertThat(response.products().get(1).availabilityStatus()).isEqualTo(ProductAvailabilityStatus.AVAILABLE);
    }

    @Test
    @DisplayName("getProductsBatch: Returns mixed AVAILABLE, INACTIVE, and NOT_FOUND items with reasons")
    void getProductsBatch_MixedActiveInactiveNotFound() {
        Product p1 = createSampleProduct(1L, "SKU-1", ProductStatus.ACTIVE);
        Product p2 = createSampleProduct(2L, "SKU-2", ProductStatus.INACTIVE);
        when(productRepository.findAllById(List.of(1L, 2L, 999L))).thenReturn(List.of(p1, p2));

        BatchProductResponse response = productService.getProductsBatch(new BatchProductRequest(List.of(1L, 2L, 999L)));

        assertThat(response).isNotNull();
        assertThat(response.products()).hasSize(3);

        BatchProductItemResponse item1 = response.products().get(0);
        assertThat(item1.id()).isEqualTo(1L);
        assertThat(item1.availabilityStatus()).isEqualTo(ProductAvailabilityStatus.AVAILABLE);
        assertThat(item1.reason()).isNull();

        BatchProductItemResponse item2 = response.products().get(1);
        assertThat(item2.id()).isEqualTo(2L);
        assertThat(item2.availabilityStatus()).isEqualTo(ProductAvailabilityStatus.INACTIVE);
        assertThat(item2.reason()).contains("inactive");

        BatchProductItemResponse item3 = response.products().get(2);
        assertThat(item3.id()).isEqualTo(999L);
        assertThat(item3.availabilityStatus()).isEqualTo(ProductAvailabilityStatus.NOT_FOUND);
        assertThat(item3.name()).isNull();
        assertThat(item3.reason()).contains("does not exist");
    }

    @Test
    @DisplayName("getProductsBatch: Deduplicates requested IDs while preserving order")
    void getProductsBatch_DuplicateRequestedIds_Deduplicated() {
        Product p1 = createSampleProduct(1L, "SKU-1", ProductStatus.ACTIVE);
        Product p2 = createSampleProduct(2L, "SKU-2", ProductStatus.ACTIVE);
        when(productRepository.findAllById(List.of(1L, 2L))).thenReturn(List.of(p1, p2));

        BatchProductResponse response = productService.getProductsBatch(new BatchProductRequest(List.of(1L, 2L, 1L)));

        assertThat(response).isNotNull();
        assertThat(response.products()).hasSize(2);
        assertThat(response.products().get(0).id()).isEqualTo(1L);
        assertThat(response.products().get(1).id()).isEqualTo(2L);
    }

    @Test
    @DisplayName("getProductsBatch: Rejects null or empty request")
    void getProductsBatch_NullOrEmptyRequest_ThrowsIllegalArgumentException() {
        assertThatThrownBy(() -> productService.getProductsBatch(null))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> productService.getProductsBatch(new BatchProductRequest(List.of())))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("getProductsBatch: Rejects requests exceeding 100 items")
    void getProductsBatch_Exceeds100Items_ThrowsIllegalArgumentException() {
        List<Long> excessiveIds = java.util.stream.LongStream.rangeClosed(1, 101).boxed().toList();
        assertThatThrownBy(() -> productService.getProductsBatch(new BatchProductRequest(excessiveIds)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Batch size cannot exceed 100 items");
    }

    @Test
    @DisplayName("getProductsBatch: Rejects zero or negative product IDs")
    void getProductsBatch_InvalidIdInList_ThrowsIllegalArgumentException() {
        assertThatThrownBy(() -> productService.getProductsBatch(new BatchProductRequest(List.of(1L, 0L))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("positive");

        assertThatThrownBy(() -> productService.getProductsBatch(new BatchProductRequest(List.of(1L, -5L))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("positive");
    }
}

