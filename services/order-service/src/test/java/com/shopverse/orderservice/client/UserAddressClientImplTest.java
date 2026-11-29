package com.shopverse.orderservice.client;

import com.shopverse.orderservice.client.dto.InternalUserAddressDto;
import com.shopverse.orderservice.exception.AddressNotFoundException;
import com.shopverse.orderservice.exception.UserServiceUnavailableException;
import io.github.resilience4j.bulkhead.BulkheadRegistry;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.RetryConfig;
import io.github.resilience4j.retry.RetryRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class UserAddressClientImplTest {

    private RestTemplate restTemplate;
    private MockRestServiceServer server;
    private CircuitBreakerRegistry circuitBreakerRegistry;
    private UserAddressClientImpl client;

    @BeforeEach
    void setUp() {
        restTemplate = new RestTemplate();
        server = MockRestServiceServer.createServer(restTemplate);

        CircuitBreakerConfig cbConfig = CircuitBreakerConfig.custom()
                .slidingWindowSize(4)
                .minimumNumberOfCalls(2)
                .failureRateThreshold(50)
                .build();
        circuitBreakerRegistry = CircuitBreakerRegistry.of(cbConfig);
        BulkheadRegistry bulkheadRegistry = BulkheadRegistry.ofDefaults();
        RetryRegistry retryRegistry = RetryRegistry.of(RetryConfig.custom()
                .maxAttempts(2)
                .waitDuration(Duration.ofMillis(10))
                .build());

        client = new UserAddressClientImpl(
                restTemplate,
                "http://user-service.local:8081",
                "internal-test-secret",
                circuitBreakerRegistry,
                bulkheadRegistry,
                retryRegistry
        );
    }

    @Test
    @DisplayName("Resolves owned saved address with X-Internal-Service-Key header")
    void resolvesAddressSuccessfully() {
        String body = """
                {
                  "id": 101,
                  "userId": 42,
                  "label": "HOME",
                  "recipientName": "Jane Doe",
                  "phone": "+1-555-010-2000",
                  "line1": "742 Evergreen Terrace",
                  "line2": "Apt 4B",
                  "city": "Springfield",
                  "state": "OR",
                  "postalCode": "97477",
                  "countryCode": "US",
                  "defaultShipping": true,
                  "defaultBilling": false,
                  "formattedAddress": "Jane Doe, 742 Evergreen Terrace, Apt 4B, Springfield, OR 97477, US (+1-555-010-2000)"
                }
                """;

        server.expect(requestTo("http://user-service.local:8081/api/v1/internal/users/42/addresses/101"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-Internal-Service-Key", "internal-test-secret"))
                .andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

        InternalUserAddressDto dto = client.resolveUserAddress(42L, 101L);

        assertThat(dto.id()).isEqualTo(101L);
        assertThat(dto.userId()).isEqualTo(42L);
        assertThat(dto.formattedAddress()).contains("742 Evergreen Terrace");
        server.verify();
    }

    @Test
    @DisplayName("404 response throws AddressNotFoundException WITHOUT tripping circuit breaker")
    void notFoundDoesNotTripCircuitBreaker() {
        for (int i = 0; i < 4; i++) {
            server.expect(requestTo("http://user-service.local:8081/api/v1/internal/users/42/addresses/999"))
                    .andRespond(withStatus(HttpStatus.NOT_FOUND));
        }

        for (int i = 0; i < 4; i++) {
            assertThatThrownBy(() -> client.resolveUserAddress(42L, 999L))
                    .isInstanceOf(AddressNotFoundException.class);
        }

        CircuitBreaker cb = circuitBreakerRegistry.circuitBreaker("userAddressClientCB");
        assertThat(cb.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
        server.verify();
    }

    @Test
    @DisplayName("503 from User Service retries and raises UserServiceUnavailableException")
    void serverErrorThrowsServiceUnavailable() {
        server.expect(requestTo("http://user-service.local:8081/api/v1/internal/users/42/addresses/101"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        server.expect(requestTo("http://user-service.local:8081/api/v1/internal/users/42/addresses/101"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        assertThatThrownBy(() -> client.resolveUserAddress(42L, 101L))
                .isInstanceOf(UserServiceUnavailableException.class);
        server.verify();
    }

    @Test
    @DisplayName("Ownership mismatch inside payload fails closed with UserServiceUnavailableException")
    void ownershipMismatchFailsClosed() {
        String mismatchedBody = """
                {
                  "id": 101,
                  "userId": 999,
                  "label": "HOME",
                  "recipientName": "Wrong User",
                  "phone": "+1-555-010-2000",
                  "line1": "1 Bad St",
                  "line2": null,
                  "city": "X",
                  "state": "Y",
                  "postalCode": "00000",
                  "countryCode": "US",
                  "defaultShipping": false,
                  "defaultBilling": false,
                  "formattedAddress": "Wrong User, 1 Bad St"
                }
                """;

        server.expect(requestTo("http://user-service.local:8081/api/v1/internal/users/42/addresses/101"))
                .andRespond(withSuccess(mismatchedBody, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.resolveUserAddress(42L, 101L))
                .isInstanceOf(UserServiceUnavailableException.class)
                .hasMessageContaining("invalid address resolution");
        server.verify();
    }
}
