package com.shopverse.productservice.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.productservice.config.SecurityConfig;
import com.shopverse.productservice.dto.BatchProductItemResponse;
import com.shopverse.productservice.dto.BatchProductRequest;
import com.shopverse.productservice.dto.BatchProductResponse;
import com.shopverse.productservice.dto.PagedResponse;
import com.shopverse.productservice.dto.ProductAvailabilityStatus;
import com.shopverse.productservice.dto.ProductCreateRequest;
import com.shopverse.productservice.dto.ProductResponse;
import com.shopverse.productservice.dto.ProductStatusUpdateRequest;
import com.shopverse.productservice.dto.ProductUpdateRequest;
import com.shopverse.productservice.entity.ProductStatus;
import com.shopverse.productservice.exception.DuplicateSkuException;
import com.shopverse.productservice.exception.GlobalExceptionHandler;
import com.shopverse.productservice.exception.ResourceNotFoundException;
import com.shopverse.productservice.service.ProductService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ProductController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@ActiveProfiles("test")
class ProductControllerTest {

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @MockitoBean
    private ProductService productService;

    private ProductResponse createSampleResponse(Long id, String sku, ProductStatus status) {
        return new ProductResponse(
                id,
                "Sample Product",
                "Description",
                sku,
                new BigDecimal("99.99"),
                25,
                "Electronics",
                status,
                "admin@shopverse.com",
                LocalDateTime.of(2026, 10, 20, 10, 0),
                LocalDateTime.of(2026, 10, 20, 10, 0)
        );
    }

    @Test
    @DisplayName("POST /api/v1/products: 201 Created when authenticated as ADMIN with valid payload")
    void createProduct_AsAdmin_Returns201Created() throws Exception {
        ProductCreateRequest request = new ProductCreateRequest(
                "Mechanical Keyboard",
                "RGB backlit keyboard",
                "KEYBOARD-01",
                new BigDecimal("89.99"),
                15,
                "Accessories"
        );
        ProductResponse response = createSampleResponse(1L, "KEYBOARD-01", ProductStatus.ACTIVE);

        when(productService.createProduct(any(ProductCreateRequest.class))).thenReturn(response);

        mockMvc.perform(post("/api/v1/products")
                        .with(user("admin").roles("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/products/1"))
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.sku").value("KEYBOARD-01"))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    @DisplayName("POST /api/v1/products: 401 Unauthorized when unauthenticated")
    void createProduct_Unauthenticated_Returns401Unauthorized() throws Exception {
        ProductCreateRequest request = new ProductCreateRequest(
                "Mouse", null, "MOUSE-01", new BigDecimal("29.99"), 5, "Accessories"
        );

        mockMvc.perform(post("/api/v1/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("POST /api/v1/products: 403 Forbidden when authenticated as standard USER (non-admin)")
    void createProduct_AsNonAdmin_Returns403Forbidden() throws Exception {
        ProductCreateRequest request = new ProductCreateRequest(
                "Monitor", null, "MONITOR-01", new BigDecimal("199.99"), 8, "Displays"
        );

        mockMvc.perform(post("/api/v1/products")
                        .with(user("customer").roles("USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("POST /api/v1/products: 400 Bad Request on validation failures (blank name, zero price, negative stock)")
    void createProduct_InvalidPayload_Returns400BadRequest() throws Exception {
        ProductCreateRequest invalidRequest = new ProductCreateRequest(
                "", // Blank name
                null,
                "INVALID SKU SPACES!", // Invalid SKU pattern
                new BigDecimal("0.00"), // Zero price
                -5, // Negative stock
                "" // Blank category
        );

        mockMvc.perform(post("/api/v1/products")
                        .with(user("admin").roles("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidRequest)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Bad Request"))
                .andExpect(jsonPath("$.errors.name").exists())
                .andExpect(jsonPath("$.errors.sku").exists())
                .andExpect(jsonPath("$.errors.price").exists())
                .andExpect(jsonPath("$.errors.stockQuantity").exists())
                .andExpect(jsonPath("$.errors.category").exists());
    }

    @Test
    @DisplayName("POST /api/v1/products: 409 Conflict when SKU already exists")
    void createProduct_DuplicateSku_Returns409Conflict() throws Exception {
        ProductCreateRequest request = new ProductCreateRequest(
                "Webcam", null, "DUPLICATE-SKU", new BigDecimal("49.99"), 10, "Accessories"
        );

        when(productService.createProduct(any(ProductCreateRequest.class)))
                .thenThrow(new DuplicateSkuException("Product with SKU 'DUPLICATE-SKU' already exists"));

        mockMvc.perform(post("/api/v1/products")
                        .with(user("admin").roles("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Conflict"))
                .andExpect(jsonPath("$.detail").value("Product with SKU 'DUPLICATE-SKU' already exists"));
    }

    @Test
    @DisplayName("GET /api/v1/products/{id}: 200 OK without authentication (Public catalogue read)")
    void getProductById_PublicAccess_Returns200OK() throws Exception {
        ProductResponse response = createSampleResponse(42L, "SKU-42", ProductStatus.ACTIVE);
        when(productService.getProductById(42L)).thenReturn(response);

        mockMvc.perform(get("/api/v1/products/42"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(42))
                .andExpect(jsonPath("$.sku").value("SKU-42"));
    }

    @Test
    @DisplayName("GET /api/v1/products/{id}: 404 Not Found when ID does not exist")
    void getProductById_NotFound_Returns404() throws Exception {
        when(productService.getProductById(999L))
                .thenThrow(new ResourceNotFoundException("Product with ID 999 not found"));

        mockMvc.perform(get("/api/v1/products/999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Resource Not Found"))
                .andExpect(jsonPath("$.detail").value("Product with ID 999 not found"));
    }

    @Test
    @DisplayName("GET /api/v1/products/sku/{sku}: 200 OK without authentication (Public)")
    void getProductBySku_PublicAccess_Returns200OK() throws Exception {
        ProductResponse response = createSampleResponse(10L, "PHONE-10", ProductStatus.ACTIVE);
        when(productService.getProductBySku("PHONE-10")).thenReturn(response);

        mockMvc.perform(get("/api/v1/products/sku/PHONE-10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(10))
                .andExpect(jsonPath("$.sku").value("PHONE-10"));
    }

    @Test
    @DisplayName("GET /api/v1/products: 200 OK with paginated catalogue (Public)")
    void getProducts_PublicAccess_Returns200OK() throws Exception {
        ProductResponse item = createSampleResponse(1L, "SKU-1", ProductStatus.ACTIVE);
        PagedResponse<ProductResponse> pagedResponse = new PagedResponse<>(
                List.of(item), 0, 20, 1L, 1, true, true, false
        );

        when(productService.getProducts(anyInt(), anyInt(), anyString(), any(), any()))
                .thenReturn(pagedResponse);

        mockMvc.perform(get("/api/v1/products?page=0&size=20&sort=price,asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20));
    }

    @Test
    @DisplayName("PUT /api/v1/products/{id}: 200 OK when authenticated as ADMIN")
    void updateProduct_AsAdmin_Returns200OK() throws Exception {
        ProductUpdateRequest request = new ProductUpdateRequest(
                "Updated Name", "Updated Description", new BigDecimal("129.99"), 40, "Electronics"
        );
        ProductResponse response = createSampleResponse(5L, "SKU-5", ProductStatus.ACTIVE);

        when(productService.updateProduct(eq(5L), any(ProductUpdateRequest.class))).thenReturn(response);

        mockMvc.perform(put("/api/v1/products/5")
                        .with(user("admin").roles("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(5));
    }

    @Test
    @DisplayName("PUT /api/v1/products/{id}: 403 Forbidden when authenticated as standard USER")
    void updateProduct_AsNonAdmin_Returns403Forbidden() throws Exception {
        ProductUpdateRequest request = new ProductUpdateRequest(
                "Updated Name", null, new BigDecimal("129.99"), 40, "Electronics"
        );

        mockMvc.perform(put("/api/v1/products/5")
                        .with(user("customer").roles("USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("PATCH /api/v1/products/{id}/status: 200 OK when authenticated as ADMIN")
    void updateProductStatus_AsAdmin_Returns200OK() throws Exception {
        ProductStatusUpdateRequest request = new ProductStatusUpdateRequest(ProductStatus.INACTIVE);
        ProductResponse response = createSampleResponse(7L, "SKU-7", ProductStatus.INACTIVE);

        when(productService.updateProductStatus(eq(7L), any(ProductStatusUpdateRequest.class)))
                .thenReturn(response);

        mockMvc.perform(patch("/api/v1/products/7/status")
                        .with(user("admin").roles("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.status").value("INACTIVE"));
    }

    @Test
    @DisplayName("DELETE /api/v1/products/{id}: 204 No Content when authenticated as ADMIN")
    void deactivateProduct_AsAdmin_Returns204NoContent() throws Exception {
        doNothing().when(productService).deactivateProduct(12L);

        mockMvc.perform(delete("/api/v1/products/12")
                        .with(user("admin").roles("ADMIN")))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("DELETE /api/v1/products/{id}: 403 Forbidden when authenticated as standard USER")
    void deactivateProduct_AsNonAdmin_Returns403Forbidden() throws Exception {
        mockMvc.perform(delete("/api/v1/products/12")
                        .with(user("customer").roles("USER")))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("POST /api/v1/products/batch: 200 OK for multiple active products (Public access)")
    void getProductsBatch_Success_MultipleAvailableProducts() throws Exception {
        BatchProductItemResponse item1 = new BatchProductItemResponse(
                1L, ProductAvailabilityStatus.AVAILABLE, "Product 1", "SKU-1",
                new BigDecimal("99.99"), 50, "Electronics", ProductStatus.ACTIVE, null
        );
        BatchProductItemResponse item2 = new BatchProductItemResponse(
                2L, ProductAvailabilityStatus.AVAILABLE, "Product 2", "SKU-2",
                new BigDecimal("149.99"), 30, "Electronics", ProductStatus.ACTIVE, null
        );
        BatchProductResponse response = new BatchProductResponse(List.of(item1, item2));

        when(productService.getProductsBatch(any(BatchProductRequest.class))).thenReturn(response);

        BatchProductRequest request = new BatchProductRequest(List.of(1L, 2L));

        mockMvc.perform(post("/api/v1/products/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products").isArray())
                .andExpect(jsonPath("$.products.length()").value(2))
                .andExpect(jsonPath("$.products[0].id").value(1))
                .andExpect(jsonPath("$.products[0].availabilityStatus").value("AVAILABLE"))
                .andExpect(jsonPath("$.products[0].price").value(99.99))
                .andExpect(jsonPath("$.products[1].id").value(2))
                .andExpect(jsonPath("$.products[1].availabilityStatus").value("AVAILABLE"));
    }

    @Test
    @DisplayName("POST /api/v1/products/batch: 200 OK with mixed AVAILABLE, INACTIVE, and NOT_FOUND items")
    void getProductsBatch_MixedAvailabilityStatuses() throws Exception {
        BatchProductItemResponse item1 = new BatchProductItemResponse(
                1L, ProductAvailabilityStatus.AVAILABLE, "Product 1", "SKU-1",
                new BigDecimal("99.99"), 50, "Electronics", ProductStatus.ACTIVE, null
        );
        BatchProductItemResponse item2 = new BatchProductItemResponse(
                2L, ProductAvailabilityStatus.INACTIVE, "Product 2", "SKU-2",
                new BigDecimal("149.99"), 0, "Electronics", ProductStatus.INACTIVE, "Product is currently inactive"
        );
        BatchProductItemResponse item3 = new BatchProductItemResponse(
                999L, ProductAvailabilityStatus.NOT_FOUND, null, null,
                null, null, null, null, "Product with ID 999 does not exist in catalogue"
        );
        BatchProductResponse response = new BatchProductResponse(List.of(item1, item2, item3));

        when(productService.getProductsBatch(any(BatchProductRequest.class))).thenReturn(response);

        BatchProductRequest request = new BatchProductRequest(List.of(1L, 2L, 999L));

        mockMvc.perform(post("/api/v1/products/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products.length()").value(3))
                .andExpect(jsonPath("$.products[0].availabilityStatus").value("AVAILABLE"))
                .andExpect(jsonPath("$.products[1].availabilityStatus").value("INACTIVE"))
                .andExpect(jsonPath("$.products[1].reason").isNotEmpty())
                .andExpect(jsonPath("$.products[2].availabilityStatus").value("NOT_FOUND"))
                .andExpect(jsonPath("$.products[2].name").doesNotExist());
    }

    @Test
    @DisplayName("POST /api/v1/products/batch: 400 Bad Request on empty productIds list")
    void getProductsBatch_EmptyList_Returns400BadRequest() throws Exception {
        mockMvc.perform(post("/api/v1/products/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productIds\": []}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("POST /api/v1/products/batch: 400 Bad Request on null productIds list")
    void getProductsBatch_NullList_Returns400BadRequest() throws Exception {
        mockMvc.perform(post("/api/v1/products/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("POST /api/v1/products/batch: 400 Bad Request when batch size exceeds 100 items")
    void getProductsBatch_ExceedsMaxSize_Returns400BadRequest() throws Exception {
        List<Long> excessiveIds = java.util.stream.LongStream.rangeClosed(1, 101).boxed().toList();
        BatchProductRequest request = new BatchProductRequest(excessiveIds);

        mockMvc.perform(post("/api/v1/products/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("PUT /api/v1/products/{id}: 200 OK when ADMIN omits stockQuantity")
    void updateProduct_AsAdmin_WithoutStockQuantity_Returns200OK() throws Exception {
        ProductUpdateRequest request = new ProductUpdateRequest(
                "Updated Name", "Updated Description", new BigDecimal("129.99"), null, "Electronics"
        );
        ProductResponse response = createSampleResponse(5L, "SKU-5", ProductStatus.ACTIVE);

        when(productService.updateProduct(eq(5L), any(ProductUpdateRequest.class))).thenReturn(response);

        mockMvc.perform(put("/api/v1/products/5")
                        .with(user("admin").roles("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(5));
    }

    @Test
    @DisplayName("PUT /api/v1/products/{id}: 400 Bad Request when negative stockQuantity is provided")
    void updateProduct_AsAdmin_NegativeStockQuantity_Returns400BadRequest() throws Exception {
        ProductUpdateRequest request = new ProductUpdateRequest(
                "Updated Name", "Updated Description", new BigDecimal("129.99"), -1, "Electronics"
        );

        mockMvc.perform(put("/api/v1/products/5")
                        .with(user("admin").roles("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("POST /api/v1/products/batch: 400 Bad Request on negative or zero ID in list")
    void getProductsBatch_NegativeId_Returns400BadRequest() throws Exception {
        mockMvc.perform(post("/api/v1/products/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productIds\": [1, -5]}"))
                .andExpect(status().isBadRequest());
    }
}
