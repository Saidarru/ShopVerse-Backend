package com.shopverse.cartservice.client;

import com.shopverse.cartservice.client.dto.BatchProductRequestDto;
import com.shopverse.cartservice.client.dto.BatchProductResponseDto;
import com.shopverse.cartservice.client.dto.ProductDto;
import com.shopverse.cartservice.config.resilience.ResilienceConfig;
import com.shopverse.cartservice.exception.ProductNotFoundException;
import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.bulkhead.BulkheadFullException;
import io.github.resilience4j.bulkhead.BulkheadRegistry;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;

@Component
public class ProductClientImpl implements ProductClient {

    private static final Logger log = LoggerFactory.getLogger(ProductClientImpl.class);

    private final RestTemplate restTemplate;
    private final String productServiceUrl;
    private final CircuitBreaker circuitBreaker;
    private final Bulkhead bulkhead;
    private final Retry retry;

    public ProductClientImpl(
            RestTemplate restTemplate,
            @Value("${app.services.product-service.url:http://localhost:8082}") String productServiceUrl,
            CircuitBreakerRegistry circuitBreakerRegistry,
            BulkheadRegistry bulkheadRegistry,
            RetryRegistry retryRegistry) {
        this.restTemplate = restTemplate;
        this.productServiceUrl = productServiceUrl.endsWith("/")
                ? productServiceUrl.substring(0, productServiceUrl.length() - 1)
                : productServiceUrl;
        this.circuitBreaker = circuitBreakerRegistry.circuitBreaker(ResilienceConfig.PRODUCT_SERVICE_CB);
        this.bulkhead = bulkheadRegistry.bulkhead(ResilienceConfig.PRODUCT_SERVICE_BH);
        this.retry = retryRegistry.retry(ResilienceConfig.PRODUCT_GET_RETRY);
    }

    @Override
    public ProductDto getProductById(Long productId) {
        String url = productServiceUrl + "/api/v1/products/" + productId;
        log.debug("Fetching product details from Product Service: url={}", url);

        Supplier<ProductDto> rawSupplier = () -> {
            ResponseEntity<ProductDto> response = restTemplate.getForEntity(url, ProductDto.class);
            return response.getBody();
        };

        // Decorator composition order: Retry(CircuitBreaker(Bulkhead(Supplier)))
        Supplier<ProductDto> decoratedSupplier = Retry.decorateSupplier(retry,
                CircuitBreaker.decorateSupplier(circuitBreaker,
                        Bulkhead.decorateSupplier(bulkhead, rawSupplier)));

        try {
            return decoratedSupplier.get();
        } catch (BulkheadFullException ex) {
            log.warn("Bulkhead rejected call to Product Service for productId {}: {}", productId, ex.getMessage());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Product Service client capacity exceeded. Please try again later.");
        } catch (CallNotPermittedException ex) {
            log.warn("CircuitBreaker open for Product Service, rejecting call for productId {}: {}", productId, ex.getMessage());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Product Service is currently unavailable. Please try again later.");
        } catch (HttpClientErrorException ex) {
            if (ex.getStatusCode() == HttpStatus.NOT_FOUND) {
                log.warn("Product with ID {} not found in Product Service", productId);
                throw new ProductNotFoundException(productId);
            }
            log.warn("Product Service returned client error {} for productId {}: {}",
                    ex.getStatusCode(), productId, ex.getResponseBodyAsString());
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Product Service client error: " + ex.getStatusCode());
        } catch (HttpStatusCodeException ex) {
            if (ex.getStatusCode() == HttpStatus.SERVICE_UNAVAILABLE) {
                log.warn("Product Service returned HTTP 503 SERVICE_UNAVAILABLE for productId {}: {}",
                        productId, ex.getResponseBodyAsString());
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "Product Service is currently unavailable. Please try again later.");
            }
            log.error("Product Service returned HTTP status {} for productId {}: {}",
                    ex.getStatusCode(), productId, ex.getResponseBodyAsString());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Product Service error: " + ex.getStatusCode());
        } catch (ResourceAccessException ex) {
            log.error("Product Service is unreachable or timed out at {}: {}", url, ex.getMessage());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Product Service is temporarily unavailable. Please try again later.");
        } catch (ProductNotFoundException | ResponseStatusException ex) {
            throw ex;
        } catch (Exception ex) {
            log.error("Unexpected error contacting Product Service at {}: {}", url, ex.getMessage(), ex);
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unexpected error fetching product details");
        }
    }

    @Override
    public BatchProductResponseDto getProductsBatch(List<Long> productIds) {
        if (productIds == null || productIds.isEmpty()) {
            return BatchProductResponseDto.empty();
        }

        String url = productServiceUrl + "/api/v1/products/batch";
        log.debug("Fetching batch products from Product Service: url={}, count={}", url, productIds.size());

        Supplier<BatchProductResponseDto> rawSupplier = () -> {
            BatchProductRequestDto request = new BatchProductRequestDto(productIds);
            ResponseEntity<BatchProductResponseDto> response = restTemplate.postForEntity(url, request, BatchProductResponseDto.class);
            BatchProductResponseDto body = response.getBody();
            if (body == null || body.products() == null) {
                throw new IllegalStateException("Product Service returned null or invalid batch response");
            }
            return body;
        };

        // Decorator composition order: Retry(CircuitBreaker(Bulkhead(Supplier)))
        Supplier<BatchProductResponseDto> decoratedSupplier = Retry.decorateSupplier(retry,
                CircuitBreaker.decorateSupplier(circuitBreaker,
                        Bulkhead.decorateSupplier(bulkhead, rawSupplier)));

        try {
            return decoratedSupplier.get();
        } catch (BulkheadFullException ex) {
            log.warn("Bulkhead rejected call to Product Service batch: {}", ex.getMessage());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Product Service client capacity exceeded. Please try again later.");
        } catch (CallNotPermittedException ex) {
            log.warn("CircuitBreaker open for Product Service batch, rejecting call: {}", ex.getMessage());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Product Service is currently unavailable. Please try again later.");
        } catch (HttpClientErrorException ex) {
            log.warn("Product Service returned client error {} for batch: {}",
                    ex.getStatusCode(), ex.getResponseBodyAsString());
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Product Service client error: " + ex.getStatusCode());
        } catch (HttpStatusCodeException ex) {
            if (ex.getStatusCode() == HttpStatus.SERVICE_UNAVAILABLE) {
                log.warn("Product Service returned HTTP 503 SERVICE_UNAVAILABLE for batch: {}",
                        ex.getResponseBodyAsString());
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "Product Service is currently unavailable. Please try again later.");
            }
            log.error("Product Service returned HTTP status {} for batch: {}",
                    ex.getStatusCode(), ex.getResponseBodyAsString());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Product Service error: " + ex.getStatusCode());
        } catch (ResourceAccessException ex) {
            log.error("Product Service is unreachable or timed out at {}: {}", url, ex.getMessage());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Product Service is temporarily unavailable. Please try again later.");
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (Exception ex) {
            log.error("Unexpected error contacting Product Service batch at {}: {}", url, ex.getMessage(), ex);
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unexpected error fetching product batch details");
        }
    }
}
