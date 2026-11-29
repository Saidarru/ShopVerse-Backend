package com.shopverse.aiservice.client;

import com.shopverse.aiservice.client.dto.AdminCategorySummaryDto;
import com.shopverse.aiservice.client.dto.AdminPagedResponseDto;
import com.shopverse.aiservice.client.dto.AdminProductMetricsDto;
import com.shopverse.aiservice.client.dto.PagedProductResponseDto;
import com.shopverse.aiservice.client.dto.ProductCatalogSnapshot;
import com.shopverse.aiservice.client.dto.ProductSummaryDto;
import com.shopverse.aiservice.exception.ProductServiceClientException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

@Component
public class ProductServiceClient {

    private static final Logger log = LoggerFactory.getLogger(ProductServiceClient.class);

    private final RestClient restClient;
    private final String productServiceUrl;

    @org.springframework.beans.factory.annotation.Autowired
    public ProductServiceClient(
            @Value("${shopverse.product-service.url:http://localhost:8082}") String productServiceUrl,
            @Value("${shopverse.product-service.connect-timeout-seconds:3}") int connectTimeoutSeconds,
            @Value("${shopverse.product-service.read-timeout-seconds:5}") int readTimeoutSeconds,
            ObjectProvider<RestClient.Builder> builderProvider) {
        this.productServiceUrl = productServiceUrl;

        org.springframework.http.client.SimpleClientHttpRequestFactory requestFactory =
                new org.springframework.http.client.SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(java.time.Duration.ofSeconds(Math.max(1, connectTimeoutSeconds)));
        requestFactory.setReadTimeout(java.time.Duration.ofSeconds(Math.max(1, readTimeoutSeconds)));

        RestClient.Builder builder = builderProvider.getIfAvailable(RestClient::builder);
        this.restClient = builder
                .baseUrl(productServiceUrl)
                .requestFactory(requestFactory)
                .requestInterceptor((request, body, execution) -> {
                    String correlationId = org.slf4j.MDC.get("correlationId");
                    if (correlationId != null && !correlationId.isBlank() && request.getHeaders().getFirst("X-Correlation-ID") == null) {
                        request.getHeaders().set("X-Correlation-ID", correlationId);
                    }
                    String traceId = org.slf4j.MDC.get("traceId");
                    String spanId = org.slf4j.MDC.get("spanId");
                    if (traceId != null && !traceId.isBlank() && spanId != null && !spanId.isBlank() && request.getHeaders().getFirst("traceparent") == null) {
                        request.getHeaders().set("traceparent", "00-" + traceId + "-" + spanId + "-01");
                    }
                    return execution.execute(request, body);
                })
                .build();
    }

    public ProductServiceClient(
            String productServiceUrl,
            ObjectProvider<RestClient.Builder> builderProvider) {
        this.productServiceUrl = productServiceUrl;
        RestClient.Builder builder = builderProvider.getIfAvailable(RestClient::builder);
        this.restClient = builder
                .baseUrl(productServiceUrl)
                .requestInterceptor((request, body, execution) -> {
                    String correlationId = org.slf4j.MDC.get("correlationId");
                    if (correlationId != null && !correlationId.isBlank() && request.getHeaders().getFirst("X-Correlation-ID") == null) {
                        request.getHeaders().set("X-Correlation-ID", correlationId);
                    }
                    String traceId = org.slf4j.MDC.get("traceId");
                    String spanId = org.slf4j.MDC.get("spanId");
                    if (traceId != null && !traceId.isBlank() && spanId != null && !spanId.isBlank() && request.getHeaders().getFirst("traceparent") == null) {
                        request.getHeaders().set("traceparent", "00-" + traceId + "-" + spanId + "-01");
                    }
                    return execution.execute(request, body);
                })
                .build();
    }

    public List<ProductSummaryDto> fetchActiveProducts(int maxPages, int pageSize) {
        return fetchActiveCatalogSnapshot(maxPages, pageSize).products();
    }

    public List<ProductSummaryDto> searchProducts(String query, String category, int limit) {
        int pageSize = Math.min(Math.max(limit > 0 ? limit : 5, 1), 50);
        try {
            PagedProductResponseDto response = restClient.get()
                    .uri(uriBuilder -> {
                        var builder = uriBuilder.path("/api/v1/products")
                                .queryParam("page", 0)
                                .queryParam("size", pageSize)
                                .queryParam("status", "ACTIVE");
                        if (category != null && !category.isBlank()) {
                            builder.queryParam("category", category.trim());
                        }
                        return builder.build();
                    })
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(PagedProductResponseDto.class);

            if (response == null || response.content() == null) {
                return Collections.emptyList();
            }

            List<ProductSummaryDto> list = response.content();
            if (query != null && !query.isBlank()) {
                String q = query.toLowerCase().trim();
                return list.stream()
                        .filter(p -> (p.name() != null && p.name().toLowerCase().contains(q))
                                || (p.description() != null && p.description().toLowerCase().contains(q))
                                || (p.sku() != null && p.sku().toLowerCase().contains(q))
                                || (p.category() != null && p.category().toLowerCase().contains(q)))
                        .toList();
            }
            return list;
        } catch (Exception ex) {
            log.error("Failed to query products from Product Service at [{}]: {}", productServiceUrl, ex.getMessage());
            throw new ProductServiceClientException("Failed to query products from Product Service: " + ex.getMessage(), ex);
        }
    }

    public ProductCatalogSnapshot fetchActiveCatalogSnapshot(int maxPages, int pageSize) {
        List<ProductSummaryDto> allProducts = new ArrayList<>();
        boolean complete = false;
        long totalElements = 0;
        int totalPages = 0;
        int pagesFetched = 0;

        try {
            for (int page = 0; page < maxPages; page++) {
                final int currentPage = page;
                PagedProductResponseDto response;
                try {
                    response = restClient.get()
                            .uri(uriBuilder -> uriBuilder
                                    .path("/api/v1/products")
                                    .queryParam("page", currentPage)
                                    .queryParam("size", pageSize)
                                    .queryParam("status", "ACTIVE")
                                    .build())
                            .accept(MediaType.APPLICATION_JSON)
                            .retrieve()
                            .body(PagedProductResponseDto.class);
                } catch (Exception ex) {
                    log.error("HTTP error fetching page [{}] from Product Service at [{}]: {}",
                            currentPage, productServiceUrl, ex.getMessage());
                    throw new ProductServiceClientException(
                            "Failed to communicate with Product Service: " + ex.getMessage(), ex);
                }

                if (response == null) {
                    throw new ProductServiceClientException("Received empty or malformed body from Product Service.");
                }

                pagesFetched++;
                totalElements = response.totalElements();
                totalPages = response.totalPages();

                if (response.content() != null && !response.content().isEmpty()) {
                    allProducts.addAll(response.content());
                }

                // If empty catalogue on first page or last page flag is true
                if (response.last() || (response.content() != null && response.content().isEmpty()) || (currentPage >= totalPages - 1)) {
                    complete = true;
                    break;
                }
            }

            log.info("Fetched {} active products (complete={}, totalElements={}, pagesFetched={}) from Product Service at [{}]",
                    allProducts.size(), complete, totalElements, pagesFetched, productServiceUrl);

            return ProductCatalogSnapshot.of(allProducts, complete, totalElements, totalPages, pagesFetched);

        } catch (ProductServiceClientException pex) {
            // Re-throw typed exception to ingestion layer
            throw pex;
        } catch (Exception ex) {
            // Phase 2.1 Hardening: Previously caught and returned Collections.emptyList(),
            // which masked downstream outages as a successful empty catalog. Now throws typed exception.
            // Old code:
            // log.warn("Could not fetch products from Product Service at [{}]: {}", productServiceUrl, ex.getMessage());
            // return Collections.emptyList();
            log.error("Unexpected error retrieving products from Product Service at [{}]: {}",
                    productServiceUrl, ex.getMessage(), ex);
            throw new ProductServiceClientException(
                    "Unexpected error during Product Service retrieval: " + ex.getMessage(), ex);
        }
    }

    public Optional<AdminProductMetricsDto> getAdminProductMetrics(int lowStockThreshold, String adminJwt) {
        int effectiveThreshold = lowStockThreshold > 0 ? lowStockThreshold : 10;
        try {
            var request = restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/api/v1/admin/products/metrics")
                            .queryParam("lowStockThreshold", effectiveThreshold)
                            .build())
                    .accept(MediaType.APPLICATION_JSON);

            if (adminJwt != null && !adminJwt.isBlank()) {
                request.header("Authorization", adminJwt.startsWith("Bearer ") ? adminJwt : "Bearer " + adminJwt);
            }

            AdminProductMetricsDto metrics = request
                    .retrieve()
                    .body(AdminProductMetricsDto.class);

            return Optional.ofNullable(metrics);
        } catch (HttpClientErrorException ex) {
            log.error("Client error retrieving product metrics from Product Service: status={}, message={}",
                    ex.getStatusCode(), ex.getMessage());
            throw new ProductServiceClientException("Product service returned client error: " + ex.getMessage(), ex);
        } catch (Exception ex) {
            log.error("Error communicating with Product Service for metrics at [{}]: {}", productServiceUrl, ex.getMessage());
            throw new ProductServiceClientException("Failed to communicate with Product Service: " + ex.getMessage(), ex);
        }
    }

    public List<ProductSummaryDto> getLowStockProducts(int lowStockThreshold, int limit, String adminJwt) {
        int effectiveThreshold = lowStockThreshold > 0 ? lowStockThreshold : 10;
        int effectiveLimit = Math.min(Math.max(1, limit), 20);
        try {
            var request = restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/api/v1/admin/products")
                            .queryParam("page", 0)
                            .queryParam("size", effectiveLimit)
                            .queryParam("stockState", "LOW_STOCK")
                            .queryParam("lowStockThreshold", effectiveThreshold)
                            .build())
                    .accept(MediaType.APPLICATION_JSON);

            if (adminJwt != null && !adminJwt.isBlank()) {
                request.header("Authorization", adminJwt.startsWith("Bearer ") ? adminJwt : "Bearer " + adminJwt);
            }

            AdminPagedResponseDto<ProductSummaryDto> page = request
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {});

            return page != null ? page.content() : Collections.emptyList();
        } catch (HttpClientErrorException.NotFound nf) {
            return Collections.emptyList();
        } catch (HttpClientErrorException ex) {
            log.error("Client error retrieving low stock products from Product Service: status={}, message={}",
                    ex.getStatusCode(), ex.getMessage());
            throw new ProductServiceClientException("Product service returned client error: " + ex.getMessage(), ex);
        } catch (Exception ex) {
            log.error("Error communicating with Product Service for low stock products at [{}]: {}", productServiceUrl, ex.getMessage());
            throw new ProductServiceClientException("Failed to communicate with Product Service: " + ex.getMessage(), ex);
        }
    }

    public List<AdminCategorySummaryDto> getCategorySummaries(String adminJwt) {
        try {
            var request = restClient.get()
                    .uri("/api/v1/admin/products/categories")
                    .accept(MediaType.APPLICATION_JSON);

            if (adminJwt != null && !adminJwt.isBlank()) {
                request.header("Authorization", adminJwt.startsWith("Bearer ") ? adminJwt : "Bearer " + adminJwt);
            }

            AdminCategorySummaryDto[] categories = request
                    .retrieve()
                    .body(AdminCategorySummaryDto[].class);

            return categories != null ? List.of(categories) : Collections.emptyList();
        } catch (HttpClientErrorException.NotFound nf) {
            return Collections.emptyList();
        } catch (HttpClientErrorException ex) {
            log.error("Client error retrieving category summaries from Product Service: status={}, message={}",
                    ex.getStatusCode(), ex.getMessage());
            throw new ProductServiceClientException("Product service returned client error: " + ex.getMessage(), ex);
        } catch (Exception ex) {
            log.error("Error communicating with Product Service for categories at [{}]: {}", productServiceUrl, ex.getMessage());
            throw new ProductServiceClientException("Failed to communicate with Product Service: " + ex.getMessage(), ex);
        }
    }
}
