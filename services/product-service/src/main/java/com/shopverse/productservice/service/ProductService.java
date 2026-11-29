package com.shopverse.productservice.service;

import com.shopverse.productservice.dto.BatchProductRequest;
import com.shopverse.productservice.dto.BatchProductResponse;
import com.shopverse.productservice.dto.PagedResponse;
import com.shopverse.productservice.dto.ProductCreateRequest;
import com.shopverse.productservice.dto.ProductResponse;
import com.shopverse.productservice.dto.ProductStatusUpdateRequest;
import com.shopverse.productservice.dto.ProductUpdateRequest;
import com.shopverse.productservice.entity.ProductStatus;

public interface ProductService {

    ProductResponse createProduct(ProductCreateRequest request);

    ProductResponse getProductById(Long id);

    ProductResponse getProductBySku(String sku);

    BatchProductResponse getProductsBatch(BatchProductRequest request);

    PagedResponse<ProductResponse> getProducts(int page, int size, String sort, String category, ProductStatus status);

    ProductResponse updateProduct(Long id, ProductUpdateRequest request);

    ProductResponse updateProductStatus(Long id, ProductStatusUpdateRequest request);

    void deactivateProduct(Long id);
}

