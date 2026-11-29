package com.shopverse.productservice.controller;

import com.shopverse.productservice.dto.BatchProductRequest;
import com.shopverse.productservice.dto.BatchProductResponse;
import com.shopverse.productservice.dto.PagedResponse;
import com.shopverse.productservice.dto.ProductCreateRequest;
import com.shopverse.productservice.dto.ProductResponse;
import com.shopverse.productservice.dto.ProductStatusUpdateRequest;
import com.shopverse.productservice.dto.ProductUpdateRequest;
import com.shopverse.productservice.entity.ProductStatus;
import com.shopverse.productservice.service.ProductService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

@RestController
@RequestMapping("/api/v1/products")
@Validated
@Tag(name = "Product Catalog Management", description = "Endpoints for browsing catalogue items, inventory levels, and administrator product management")
public class ProductController {

    private final ProductService productService;

    public ProductController(ProductService productService) {
        this.productService = productService;
    }

    @PostMapping
    @Operation(summary = "Create product (Admin only)", description = "Adds a new product to the catalogue with a unique SKU. Requires ROLE_ADMIN.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Product successfully created",
                    content = @Content(schema = @Schema(implementation = ProductResponse.class))),
            @ApiResponse(responseCode = "400", description = "Validation failure or invalid price/stock values",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "401", description = "Unauthorized - Bearer token required",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "Forbidden - Admin privileges required",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "Duplicate SKU conflict",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ResponseEntity<ProductResponse> createProduct(@Valid @RequestBody ProductCreateRequest request) {
        ProductResponse response = productService.createProduct(request);
        URI location = URI.create("/api/v1/products/" + response.id());
        return ResponseEntity.created(location).body(response);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get product by ID", description = "Retrieves a product record by its primary key. Publicly accessible.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Product found",
                    content = @Content(schema = @Schema(implementation = ProductResponse.class))),
            @ApiResponse(responseCode = "404", description = "Product not found",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ResponseEntity<ProductResponse> getProductById(
            @Parameter(description = "Product primary key ID", example = "1")
            @PathVariable("id") Long id) {
        return ResponseEntity.ok(productService.getProductById(id));
    }

    @GetMapping("/sku/{sku}")
    @Operation(summary = "Get product by SKU", description = "Retrieves a product record by its unique SKU. Publicly accessible.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Product found",
                    content = @Content(schema = @Schema(implementation = ProductResponse.class))),
            @ApiResponse(responseCode = "404", description = "Product not found",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ResponseEntity<ProductResponse> getProductBySku(
            @Parameter(description = "Unique SKU", example = "IPHONE-15-PRO-256")
            @PathVariable("sku") String sku) {
        return ResponseEntity.ok(productService.getProductBySku(sku));
    }

    @PostMapping("/batch")
    @Operation(summary = "Batch product lookup", description = "Retrieves multiple products by their primary key IDs. Returns AVAILABLE, INACTIVE, or NOT_FOUND for each requested ID. Publicly accessible.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Batch lookup completed",
                    content = @Content(schema = @Schema(implementation = BatchProductResponse.class))),
            @ApiResponse(responseCode = "400", description = "Validation failure or excessive batch size",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ResponseEntity<BatchProductResponse> getProductsBatch(@Valid @RequestBody BatchProductRequest request) {
        return ResponseEntity.ok(productService.getProductsBatch(request));
    }

    @GetMapping
    @Operation(summary = "Get paginated products catalogue", description = "Queries catalogue with pagination, sorting, and optional category/status filters. Inactive products excluded for public clients.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Paginated products returned",
                    content = @Content(schema = @Schema(implementation = PagedResponse.class))),
            @ApiResponse(responseCode = "400", description = "Invalid pagination bounds or invalid sort parameters",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ResponseEntity<PagedResponse<ProductResponse>> getProducts(
            @Parameter(description = "Page index (0-based)", example = "0")
            @RequestParam(name = "page", defaultValue = "0") int page,
            @Parameter(description = "Page size (1-100)", example = "20")
            @RequestParam(name = "size", defaultValue = "20") int size,
            @Parameter(description = "Sort format: property,asc|desc (e.g., price,asc or createdAt,desc)", example = "id,desc")
            @RequestParam(name = "sort", defaultValue = "id,desc") String sort,
            @Parameter(description = "Filter by category name", example = "Smartphones")
            @RequestParam(name = "category", required = false) String category,
            @Parameter(description = "Filter by status (Admin only; public requests are forced to ACTIVE)", example = "ACTIVE")
            @RequestParam(name = "status", required = false) ProductStatus status) {

        PagedResponse<ProductResponse> response = productService.getProducts(page, size, sort, category, status);
        return ResponseEntity.ok(response);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update product (Admin only)", description = "Updates editable product fields. Requires ROLE_ADMIN.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Product successfully updated",
                    content = @Content(schema = @Schema(implementation = ProductResponse.class))),
            @ApiResponse(responseCode = "400", description = "Validation failure or invalid price/stock values",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "401", description = "Unauthorized - Bearer token required",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "Forbidden - Admin privileges required",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "Product not found",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ResponseEntity<ProductResponse> updateProduct(
            @Parameter(description = "Product primary key ID", example = "1")
            @PathVariable("id") Long id,
            @Valid @RequestBody ProductUpdateRequest request) {
        return ResponseEntity.ok(productService.updateProduct(id, request));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Change product status (Admin only)", description = "Transitions product between ACTIVE and INACTIVE states. Requires ROLE_ADMIN.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Status updated successfully",
                    content = @Content(schema = @Schema(implementation = ProductResponse.class))),
            @ApiResponse(responseCode = "400", description = "Invalid status requested",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "401", description = "Unauthorized - Bearer token required",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "Forbidden - Admin privileges required",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "Product not found",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ResponseEntity<ProductResponse> updateProductStatus(
            @Parameter(description = "Product primary key ID", example = "1")
            @PathVariable("id") Long id,
            @Valid @RequestBody ProductStatusUpdateRequest request) {
        return ResponseEntity.ok(productService.updateProductStatus(id, request));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Soft-deactivate product (Admin only)", description = "Sets product status to INACTIVE. Preserves catalogue audit history. Requires ROLE_ADMIN.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "204", description = "Product successfully deactivated"),
            @ApiResponse(responseCode = "401", description = "Unauthorized - Bearer token required",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "Forbidden - Admin privileges required",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "Product not found",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    })
    public ResponseEntity<Void> deactivateProduct(
            @Parameter(description = "Product primary key ID", example = "1")
            @PathVariable("id") Long id) {
        productService.deactivateProduct(id);
        return ResponseEntity.noContent().build();
    }
}

