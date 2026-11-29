package com.shopverse.apigateway.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Type-safe, programmatically defined Gateway routes using RouteLocatorBuilder.
 * Ensures robust route resolution across all environments (Eureka, local pair testing, production)
 * without depending on Spring Boot properties list binding quirks.
 */
@Configuration
public class GatewayRoutesConfig {

    @Bean
    public RouteLocator customRouteLocator(
            RouteLocatorBuilder builder,
            @Value("${USER_SERVICE_URL:${app.services.user-service.url:http://localhost:8081}}") String userServiceUrl,
            @Value("${PRODUCT_SERVICE_URL:${app.services.product-service.url:http://localhost:8082}}") String productServiceUrl,
            @Value("${CART_SERVICE_URL:${app.services.cart-service.url:http://localhost:8085}}") String cartServiceUrl,
            @Value("${ORDER_SERVICE_URL:${app.services.order-service.url:http://localhost:8084}}") String orderServiceUrl,
            @Value("${PAYMENT_SERVICE_URL:${app.services.payment-service.url:http://localhost:8086}}") String paymentServiceUrl,
            // Phase 5 AI Service Integration: Added aiServiceUrl parameter to bind programmatic route
            @Value("${AI_SERVICE_URL:${app.services.ai-service.url:http://localhost:8087}}") String aiServiceUrl) {

        return builder.routes()
                // Route 0: User Service - Authentication & Sessions
                .route("user-service-auth", r -> r
                        .path("/api/v1/auth/**")
                        .uri(userServiceUrl))

                // Route 1: User Service - Profiles & Management
                .route("user-service-users", r -> r
                        .path("/api/v1/users/**")
                        .uri(userServiceUrl))

                // Route 2: Product Service - Catalogue & Products
                .route("product-service-products", r -> r
                        .path("/api/v1/products/**")
                        .uri(productServiceUrl))

                // Route 3: Cart Service - Shopping Cart Lifecycle
                .route("cart-service-cart", r -> r
                        .path("/api/v1/cart/**")
                        .uri(cartServiceUrl))

                // Route 4: Order Service - Distributed Saga Orders
                .route("order-service-orders", r -> r
                        .path("/api/v1/orders/**")
                        .uri(orderServiceUrl))

                // Route 5: Payment Service - Idempotent Payment Processing
                .route("payment-service-payments", r -> r
                        .path("/api/v1/payments/**")
                        .uri(paymentServiceUrl))

                // Route 6: Order Service - Shipments & Tracking
                .route("order-service-shipments", r -> r
                        .path("/api/v1/shipments", "/api/v1/shipments/**")
                        .uri(orderServiceUrl))

                // Route 7: Admin - User Operations
                .route("admin-user-service", r -> r
                        .path("/api/v1/admin/users", "/api/v1/admin/users/**")
                        .uri(userServiceUrl))

                // Route 8: Admin - Product Operations
                .route("admin-product-service", r -> r
                        .path("/api/v1/admin/products", "/api/v1/admin/products/**")
                        .uri(productServiceUrl))

                // Route 9: Admin - Order Operations
                .route("admin-order-service", r -> r
                        .path("/api/v1/admin/orders", "/api/v1/admin/orders/**")
                        .uri(orderServiceUrl))

                // Route 10: Admin - Shipment Operations
                .route("admin-shipment-service", r -> r
                        .path("/api/v1/admin/shipments", "/api/v1/admin/shipments/**")
                        .uri(orderServiceUrl))

                // Route 11: Admin - Payment Operations
                .route("admin-payment-service", r -> r
                        .path("/api/v1/admin/payments", "/api/v1/admin/payments/**")
                        .uri(paymentServiceUrl))

                // Phase 5: Route 12 - AI Service: Customer Assistant, Admin SRE Agent & Operational Reports
                // Resolves 404 No static resource failure by forwarding /api/v1/ai/** to AI-SERVICE on port 8087
                .route("ai-service", r -> r
                        .path("/api/v1/ai", "/api/v1/ai/**")
                        .uri(aiServiceUrl))

                // Route 13: AI Service OpenAPI Docs
                .route("ai-service-docs", r -> r
                        .path("/v3/api-docs/ai-service")
                        .filters(f -> f.setPath("/v3/api-docs"))
                        .uri(aiServiceUrl))

                // Route 14: User Service OpenAPI Docs
                .route("user-service-docs", r -> r
                        .path("/v3/api-docs/user-service")
                        .filters(f -> f.setPath("/v3/api-docs"))
                        .uri(userServiceUrl))

                // Route 7: Product Service OpenAPI Docs
                .route("product-service-docs", r -> r
                        .path("/v3/api-docs/product-service")
                        .filters(f -> f.setPath("/v3/api-docs"))
                        .uri(productServiceUrl))

                // Route 8: Cart Service OpenAPI Docs
                .route("cart-service-docs", r -> r
                        .path("/v3/api-docs/cart-service")
                        .filters(f -> f.setPath("/v3/api-docs"))
                        .uri(cartServiceUrl))

                // Route 9: Order Service OpenAPI Docs
                .route("order-service-docs", r -> r
                        .path("/v3/api-docs/order-service")
                        .filters(f -> f.setPath("/v3/api-docs"))
                        .uri(orderServiceUrl))

                // Route 10: Payment Service OpenAPI Docs
                .route("payment-service-docs", r -> r
                        .path("/v3/api-docs/payment-service")
                        .filters(f -> f.setPath("/v3/api-docs"))
                        .uri(paymentServiceUrl))

                .build();
    }
}

