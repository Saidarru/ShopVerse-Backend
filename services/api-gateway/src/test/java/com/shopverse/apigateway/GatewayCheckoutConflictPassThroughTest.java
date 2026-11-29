package com.shopverse.apigateway;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@ActiveProfiles("test")
@Import(GatewayCheckoutConflictPassThroughTest.TestDownstreamRouteConfig.class)
class GatewayCheckoutConflictPassThroughTest {

    private static final String CONFLICT_BODY = """
            {
              "type": "https://api.shopverse.com/errors/pricing-conflict",
              "title": "Checkout Pricing Conflict",
              "status": 409,
              "detail": "Checkout price changed from 100.00 to 120.00 USD",
              "errorCode": "CHECKOUT_PRICE_CHANGED",
              "expectedTotalAmount": 100.00,
              "actualTotalAmount": 120.00,
              "currency": "USD",
              "changedItems": [
                {
                  "productId": 10,
                  "productName": "Headphones",
                  "requestedQuantity": 1,
                  "expectedQuantity": 1,
                  "expectedUnitPrice": 100.00,
                  "actualUnitPrice": 120.00,
                  "expectedLineTotal": 100.00,
                  "actualLineTotal": 120.00,
                  "changeType": "PRICE_INCREASED"
                }
              ]
            }
            """;

    @Autowired
    private ApplicationContext applicationContext;

    @TestConfiguration
    static class TestDownstreamRouteConfig {

        @Bean
        RouteLocator stubCheckoutConflictRoute(RouteLocatorBuilder builder) {
            return builder.routes()
                    .route("stub-checkout-conflict", r -> r
                            .order(-1)
                            .path("/api/v1/cart/checkout")
                            .filters(f -> f.setPath("/internal-stub/checkout-conflict"))
                            .uri("forward:///"))
                    .build();
        }

        @RestController
        static class DownstreamCheckoutConflictStubController {

            @PostMapping("/internal-stub/checkout-conflict")
            ResponseEntity<String> simulateCheckoutConflict(
                    @RequestHeader(value = "X-User-Id", required = false) String userId) {
                return ResponseEntity.status(HttpStatus.CONFLICT)
                        .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                        .header("X-Verified-User-Id", userId != null ? userId : "missing")
                        .body(CONFLICT_BODY);
            }
        }
    }

    @Test
    @DisplayName("API Gateway passes downstream 409 CHECKOUT_PRICE_CHANGED ProblemDetail body and headers untouched")
    void gatewayPropagates409ProblemDetailUntouched() {
        WebTestClient webTestClient = WebTestClient.bindToApplicationContext(applicationContext).build();
        String token = TestJwtUtil.generateValidToken(42L, "buyer@shopverse.com", "USER");

        webTestClient.post()
                .uri("/api/v1/cart/checkout")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .header("X-User-Id", "999999")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"shippingAddressId\":101}")
                .exchange()
                .expectStatus().isEqualTo(409)
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectHeader().valueEquals("X-Verified-User-Id", "42")
                .expectBody()
                .jsonPath("$.errorCode").isEqualTo("CHECKOUT_PRICE_CHANGED")
                .jsonPath("$.expectedTotalAmount").isEqualTo(100.0)
                .jsonPath("$.actualTotalAmount").isEqualTo(120.0)
                .jsonPath("$.currency").isEqualTo("USD")
                .jsonPath("$.changedItems[0].changeType").isEqualTo("PRICE_INCREASED");
    }
}
