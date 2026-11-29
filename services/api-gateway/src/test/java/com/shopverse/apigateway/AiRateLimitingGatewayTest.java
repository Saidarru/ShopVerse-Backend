package com.shopverse.apigateway;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.apigateway.config.AiRateLimitProperties;
import com.shopverse.apigateway.filter.AiRateLimitingGlobalFilter;
import com.shopverse.apigateway.filter.JwtValidationGlobalFilter;
import com.shopverse.apigateway.ratelimit.InMemoryTokenBucketRateLimiter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.test.context.ActiveProfiles;
import reactor.core.publisher.Mono;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class AiRateLimitingGatewayTest {

    @Autowired
    private JwtValidationGlobalFilter jwtValidationFilter;

    @Autowired
    private ObjectMapper objectMapper;

    private AiRateLimitProperties rateLimitProperties;
    private InMemoryTokenBucketRateLimiter rateLimiter;
    private AiRateLimitingGlobalFilter aiRateLimitingFilter;
    private SimpleMeterRegistry meterRegistry;

    @BeforeEach
    void setUp() {
        rateLimitProperties = new AiRateLimitProperties();
        rateLimitProperties.setEnabled(true);
        rateLimitProperties.setCustomerChatCapacity(3); // Small capacity for fast unit testing
        rateLimitProperties.setCustomerChatTokensPerMinute(3);
        rateLimitProperties.setCustomerMcpCapacity(5);
        rateLimitProperties.setCustomerMcpTokensPerMinute(5);
        rateLimitProperties.setAdminCapacity(10);
        rateLimitProperties.setAdminTokensPerMinute(10);

        meterRegistry = new SimpleMeterRegistry();
        rateLimiter = new InMemoryTokenBucketRateLimiter(rateLimitProperties);
        aiRateLimitingFilter = new AiRateLimitingGlobalFilter(rateLimiter, meterRegistry, objectMapper);
    }

    @Test
    @DisplayName("Non-AI routes pass through immediately without rate limiting")
    void testNonAiRoutesNotRateLimited() {
        MockServerHttpRequest request = MockServerHttpRequest.get("/api/v1/products/100").build();
        MockServerWebExchange exchange = MockServerWebExchange.from(request);

        AtomicBoolean downstreamCalled = new AtomicBoolean(false);
        GatewayFilterChain chain = ex -> {
            downstreamCalled.set(true);
            return Mono.empty();
        };

        aiRateLimitingFilter.filter(exchange, chain).block();

        assertThat(downstreamCalled.get()).isTrue();
        assertThat(exchange.getResponse().getStatusCode()).isNull(); // Not intercepted
    }

    @Test
    @DisplayName("Customer AI chat enforces configured burst limit and returns HTTP 429 when exhausted")
    void testCustomerChatRateLimitExhaustion() throws IOException {
        String token = TestJwtUtil.generateValidToken(42L, "buyer@shopverse.com", "CUSTOMER");

        GatewayFilterChain successChain = ex -> Mono.empty();

        // 3 requests allowed (capacity = 3)
        for (int i = 0; i < 3; i++) {
            MockServerHttpRequest req = MockServerHttpRequest.post("/api/v1/ai/chat")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .build();
            MockServerWebExchange ex = MockServerWebExchange.from(req);
            // Run JWT filter first to establish verified identity
            jwtValidationFilter.filter(ex, (GatewayFilterChain) mutatedEx -> aiRateLimitingFilter.filter(mutatedEx, successChain)).block();
            assertThat(ex.getResponse().getStatusCode()).isNull(); // Passed to downstream
            assertThat(ex.getResponse().getHeaders().getFirst("X-RateLimit-Remaining")).isNotNull();
        }

        // 4th request must be rejected with HTTP 429
        MockServerHttpRequest req4 = MockServerHttpRequest.post("/api/v1/ai/chat")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .build();
        MockServerWebExchange ex4 = MockServerWebExchange.from(req4);
        jwtValidationFilter.filter(ex4, (GatewayFilterChain) mutatedEx -> aiRateLimitingFilter.filter(mutatedEx, successChain)).block();

        assertThat(ex4.getResponse().getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(ex4.getResponse().getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(ex4.getResponse().getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isNotNull();

        // Verify RFC 7807 Problem JSON payload
        String responseBody = ex4.getResponse().getBodyAsString().block();
        assertThat(responseBody).isNotNull();
        JsonNode json = objectMapper.readTree(responseBody);
        assertThat(json.get("status").asInt()).isEqualTo(429);
        assertThat(json.get("title").asText()).isEqualTo("Too Many Requests");
        assertThat(json.get("detail").asText()).contains("CUSTOMER_CHAT");

        // Verify low-cardinality metric incremented
        assertThat(meterRegistry.counter("shopverse.gateway.rate_limit.exceeded", "route_type", "customer_chat").count())
                .isEqualTo(1.0);
    }

    @Test
    @DisplayName("Rate limiting keys strictly on cryptographically verified JWT identity, ignoring spoofed headers")
    void testRateLimiterIgnoresSpoofedHeaders() {
        String token = TestJwtUtil.generateValidToken(77L, "spoofed.probe@shopverse.com", "CUSTOMER");
        GatewayFilterChain successChain = ex -> Mono.empty();

        // Exhaust user 77's capacity of 3
        for (int i = 0; i < 3; i++) {
            MockServerHttpRequest req = MockServerHttpRequest.post("/api/v1/ai/chat")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .build();
            MockServerWebExchange ex = MockServerWebExchange.from(req);
            jwtValidationFilter.filter(ex, (GatewayFilterChain) mutatedEx -> aiRateLimitingFilter.filter(mutatedEx, successChain)).block();
        }

        // 4th request from same user trying to spoof X-User-Id header as "victim-999"
        MockServerHttpRequest spoofReq = MockServerHttpRequest.post("/api/v1/ai/chat")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .header(JwtValidationGlobalFilter.HEADER_USER_ID, "victim-999")
                .build();
        MockServerWebExchange spoofEx = MockServerWebExchange.from(spoofReq);
        jwtValidationFilter.filter(spoofEx, (GatewayFilterChain) mutatedEx -> aiRateLimitingFilter.filter(mutatedEx, successChain)).block();

        // Must still be rejected because rate limiter uses verified JWT subject 77, not spoofed victim-999
        assertThat(spoofEx.getResponse().getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
    }

    @Test
    @DisplayName("Different users have independent rate-limiting buckets")
    void testIndependentUserBuckets() {
        String userAToken = TestJwtUtil.generateValidToken(101L, "usera@shopverse.com", "CUSTOMER");
        String userBToken = TestJwtUtil.generateValidToken(102L, "userb@shopverse.com", "CUSTOMER");
        GatewayFilterChain successChain = ex -> Mono.empty();

        // Exhaust User A's capacity (3)
        for (int i = 0; i < 3; i++) {
            MockServerHttpRequest reqA = MockServerHttpRequest.post("/api/v1/ai/chat")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + userAToken)
                    .build();
            MockServerWebExchange exA = MockServerWebExchange.from(reqA);
            jwtValidationFilter.filter(exA, (GatewayFilterChain) mutatedEx -> aiRateLimitingFilter.filter(mutatedEx, successChain)).block();
        }

        // User A request 4 is rejected
        MockServerHttpRequest reqA4 = MockServerHttpRequest.post("/api/v1/ai/chat")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + userAToken)
                .build();
        MockServerWebExchange exA4 = MockServerWebExchange.from(reqA4);
        jwtValidationFilter.filter(exA4, (GatewayFilterChain) mutatedEx -> aiRateLimitingFilter.filter(mutatedEx, successChain)).block();
        assertThat(exA4.getResponse().getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);

        // User B has not made requests yet, so User B is allowed
        MockServerHttpRequest reqB = MockServerHttpRequest.post("/api/v1/ai/chat")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + userBToken)
                .build();
        MockServerWebExchange exB = MockServerWebExchange.from(reqB);
        jwtValidationFilter.filter(exB, (GatewayFilterChain) mutatedEx -> aiRateLimitingFilter.filter(mutatedEx, successChain)).block();
        assertThat(exB.getResponse().getStatusCode()).isNull(); // Passed to downstream
    }

    @Test
    @DisplayName("Admin AI endpoints use higher admin capacity limit")
    void testAdminAiHigherCapacity() {
        String adminToken = TestJwtUtil.generateValidToken(1L, "admin@shopverse.com", "ADMIN");
        GatewayFilterChain successChain = ex -> Mono.empty();

        // Admin capacity is 10. Run 5 requests to /api/v1/ai/admin/health (customer would be blocked at 3)
        for (int i = 0; i < 5; i++) {
            MockServerHttpRequest req = MockServerHttpRequest.post("/api/v1/ai/admin/health")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                    .build();
            MockServerWebExchange ex = MockServerWebExchange.from(req);
            jwtValidationFilter.filter(ex, (GatewayFilterChain) mutatedEx -> aiRateLimitingFilter.filter(mutatedEx, successChain)).block();
            assertThat(ex.getResponse().getStatusCode()).isNull(); // Allowed
        }
    }

    @Test
    @DisplayName("Idle bucket eviction purges inactive buckets when capacity is exceeded without slow delays")
    void testIdleBucketEvictionAndCapacity() {
        var testProps = new AiRateLimitProperties();
        testProps.setEnabled(true);
        testProps.setMaxTrackedUsers(2); // Cap at 2 users for immediate eviction testing
        var testLimiter = new InMemoryTokenBucketRateLimiter(testProps);

        // User 1 accesses
        testLimiter.tryConsume("user-old", InMemoryTokenBucketRateLimiter.RouteType.CUSTOMER_CHAT);
        // User 2 accesses
        testLimiter.tryConsume("user-active", InMemoryTokenBucketRateLimiter.RouteType.CUSTOMER_CHAT);
        assertThat(testLimiter.getTrackedBucketCount()).isEqualTo(2);

        // Simulate user-old became idle (accessed 15 minutes ago)
        var oldBucket = testLimiter.getBucket("CUSTOMER_CHAT:user-old");
        assertThat(oldBucket).isNotNull();
        oldBucket.setLastAccessNanosForTesting(System.nanoTime() - (15L * 60L * 1_000_000_000L));

        // User 3 arrives: buckets.size() becomes 3
        testLimiter.tryConsume("user-3", InMemoryTokenBucketRateLimiter.RouteType.CUSTOMER_CHAT);

        // User 4 arrives: buckets.size() (3) > maxTrackedUsers (2), which triggers evictIdleBuckets()
        testLimiter.tryConsume("user-4", InMemoryTokenBucketRateLimiter.RouteType.CUSTOMER_CHAT);

        // user-old must have been evicted, while active users remain
        assertThat(testLimiter.getBucket("CUSTOMER_CHAT:user-old")).isNull();
        assertThat(testLimiter.getBucket("CUSTOMER_CHAT:user-active")).isNotNull();
        assertThat(testLimiter.getTrackedBucketCount()).isLessThanOrEqualTo(3);
    }
}
