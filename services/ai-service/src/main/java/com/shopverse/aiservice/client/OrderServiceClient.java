package com.shopverse.aiservice.client;

import com.shopverse.aiservice.client.dto.AdminOrderMetricsDto;
import com.shopverse.aiservice.client.dto.AdminPagedResponseDto;
import com.shopverse.aiservice.client.dto.AdminRefundOutboxDto;
import com.shopverse.aiservice.client.dto.AdminSagaSummaryDto;
import com.shopverse.aiservice.client.dto.OrderDetailsDto;
import com.shopverse.aiservice.client.dto.OrderSummaryDto;
import com.shopverse.aiservice.exception.OrderServiceClientException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

@Component
public class OrderServiceClient {

    private static final Logger log = LoggerFactory.getLogger(OrderServiceClient.class);

    private final RestClient restClient;
    private final String orderServiceUrl;
    private final String internalServiceKey;

    @org.springframework.beans.factory.annotation.Autowired
    public OrderServiceClient(
            @Value("${shopverse.order-service.url:http://localhost:8084}") String orderServiceUrl,
            @Value("${app.service.internal-key:}") String internalServiceKey,
            @Value("${shopverse.order-service.connect-timeout-seconds:3}") int connectTimeoutSeconds,
            @Value("${shopverse.order-service.read-timeout-seconds:5}") int readTimeoutSeconds,
            ObjectProvider<RestClient.Builder> builderProvider) {
        if (internalServiceKey == null || internalServiceKey.isBlank()) {
            throw new IllegalStateException("Internal service key is not configured for OrderServiceClient. Set INTERNAL_SERVICE_KEY environment variable.");
        }
        this.orderServiceUrl = orderServiceUrl;
        this.internalServiceKey = internalServiceKey;

        org.springframework.http.client.SimpleClientHttpRequestFactory requestFactory =
                new org.springframework.http.client.SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(java.time.Duration.ofSeconds(Math.max(1, connectTimeoutSeconds)));
        requestFactory.setReadTimeout(java.time.Duration.ofSeconds(Math.max(1, readTimeoutSeconds)));

        RestClient.Builder builder = builderProvider.getIfAvailable(RestClient::builder);
        this.restClient = builder
                .baseUrl(orderServiceUrl)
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

    public OrderServiceClient(
            String orderServiceUrl,
            String internalServiceKey,
            ObjectProvider<RestClient.Builder> builderProvider) {
        if (internalServiceKey == null || internalServiceKey.isBlank()) {
            throw new IllegalStateException("Internal service key is not configured for OrderServiceClient. Set INTERNAL_SERVICE_KEY environment variable.");
        }
        this.orderServiceUrl = orderServiceUrl;
        this.internalServiceKey = internalServiceKey;
        RestClient.Builder builder = builderProvider.getIfAvailable(RestClient::builder);
        this.restClient = builder
                .baseUrl(orderServiceUrl)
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

    public Optional<OrderDetailsDto> getOrderDetails(String orderNumber) {
        return getOrderDetails(orderNumber, null);
    }

    public Optional<OrderDetailsDto> getOrderDetails(String orderNumber, String customerJwt) {
        if (orderNumber == null || orderNumber.isBlank()) {
            return Optional.empty();
        }

        try {
            var request = restClient.get()
                    .uri("/api/v1/internal/orders/{orderNumber}", orderNumber.trim())
                    .header("X-Internal-Service-Key", internalServiceKey)
                    .accept(MediaType.APPLICATION_JSON);

            if (customerJwt != null && !customerJwt.isBlank()) {
                request.header("Authorization", customerJwt.startsWith("Bearer ") ? customerJwt : "Bearer " + customerJwt);
            }

            OrderDetailsDto dto = request
                    .retrieve()
                    .body(OrderDetailsDto.class);

            return Optional.ofNullable(dto);
        } catch (HttpClientErrorException.NotFound nf) {
            log.debug("Order [{}] not found in Order Service", orderNumber);
            return Optional.empty();
        } catch (HttpClientErrorException ex) {
            if (ex.getStatusCode() == HttpStatus.NOT_FOUND || ex.getStatusCode() == HttpStatus.FORBIDDEN) {
                log.debug("Order [{}] access rejected or not found (status: {})", orderNumber, ex.getStatusCode());
                return Optional.empty();
            }
            log.error("Client error retrieving order [{}] from Order Service at [{}]: status={}, message={}",
                    orderNumber, orderServiceUrl, ex.getStatusCode(), ex.getMessage());
            throw new OrderServiceClientException("Order service returned client error: " + ex.getMessage(), ex);
        } catch (Exception ex) {
            log.error("Error communicating with Order Service at [{}]: {}", orderServiceUrl, ex.getMessage());
            throw new OrderServiceClientException("Failed to communicate with Order Service: " + ex.getMessage(), ex);
        }
    }

    public List<OrderSummaryDto> getRecentOrders(int limit) {
        return getRecentOrders(limit, null);
    }

    public List<OrderSummaryDto> getRecentOrders(int limit, String customerJwt) {
        int effectiveLimit = Math.min(Math.max(1, limit), 5);
        try {
            var request = restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/api/v1/internal/orders/recent")
                            .queryParam("limit", effectiveLimit)
                            .build())
                    .header("X-Internal-Service-Key", internalServiceKey)
                    .accept(MediaType.APPLICATION_JSON);

            if (customerJwt != null && !customerJwt.isBlank()) {
                request.header("Authorization", customerJwt.startsWith("Bearer ") ? customerJwt : "Bearer " + customerJwt);
            }

            OrderSummaryDto[] summaries = request
                    .retrieve()
                    .body(OrderSummaryDto[].class);

            return summaries != null ? List.of(summaries) : Collections.emptyList();
        } catch (HttpClientErrorException.NotFound nf) {
            log.debug("No recent orders found for customer");
            return Collections.emptyList();
        } catch (HttpClientErrorException ex) {
            if (ex.getStatusCode() == HttpStatus.NOT_FOUND || ex.getStatusCode() == HttpStatus.FORBIDDEN) {
                log.debug("Recent orders access forbidden or not found (status: {})", ex.getStatusCode());
                return Collections.emptyList();
            }
            log.error("Client error retrieving recent orders from Order Service at [{}]: status={}, message={}",
                    orderServiceUrl, ex.getStatusCode(), ex.getMessage());
            throw new OrderServiceClientException("Order service returned client error: " + ex.getMessage(), ex);
        } catch (Exception ex) {
            log.error("Error communicating with Order Service for recent orders at [{}]: {}", orderServiceUrl, ex.getMessage());
            throw new OrderServiceClientException("Failed to communicate with Order Service: " + ex.getMessage(), ex);
        }
    }

    public Optional<OrderSummaryDto> getLatestOrder(String customerJwt) {
        List<OrderSummaryDto> recent = getRecentOrders(1, customerJwt);
        return (recent != null && !recent.isEmpty()) ? Optional.of(recent.get(0)) : Optional.empty();
    }

    public Optional<AdminOrderMetricsDto> getAdminOrderMetrics(String adminJwt) {
        try {
            var request = restClient.get()
                    .uri("/api/v1/admin/orders/metrics")
                    .header("X-Internal-Service-Key", internalServiceKey)
                    .accept(MediaType.APPLICATION_JSON);

            if (adminJwt != null && !adminJwt.isBlank()) {
                request.header("Authorization", adminJwt.startsWith("Bearer ") ? adminJwt : "Bearer " + adminJwt);
            }

            AdminOrderMetricsDto metrics = request
                    .retrieve()
                    .body(AdminOrderMetricsDto.class);

            return Optional.ofNullable(metrics);
        } catch (HttpClientErrorException ex) {
            log.error("Client error retrieving order metrics from Order Service: status={}, message={}",
                    ex.getStatusCode(), ex.getMessage());
            throw new OrderServiceClientException("Order service returned client error: " + ex.getMessage(), ex);
        } catch (Exception ex) {
            log.error("Error communicating with Order Service for metrics at [{}]: {}", orderServiceUrl, ex.getMessage());
            throw new OrderServiceClientException("Failed to communicate with Order Service: " + ex.getMessage(), ex);
        }
    }

    public List<OrderSummaryDto> searchAdminOrders(String status, String query, int limit, String adminJwt) {
        int effectiveLimit = Math.min(Math.max(1, limit), 20);
        try {
            var request = restClient.get()
                    .uri(uriBuilder -> {
                        var builder = uriBuilder.path("/api/v1/admin/orders")
                                .queryParam("page", 0)
                                .queryParam("size", effectiveLimit)
                                .queryParam("sort", "createdAt,desc");
                        if (status != null && !status.isBlank()) {
                            builder.queryParam("status", status.trim().toUpperCase());
                        }
                        if (query != null && !query.isBlank()) {
                            builder.queryParam("q", query.trim());
                        }
                        return builder.build();
                    })
                    .header("X-Internal-Service-Key", internalServiceKey)
                    .accept(MediaType.APPLICATION_JSON);

            if (adminJwt != null && !adminJwt.isBlank()) {
                request.header("Authorization", adminJwt.startsWith("Bearer ") ? adminJwt : "Bearer " + adminJwt);
            }

            AdminPagedResponseDto<OrderSummaryDto> page = request
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {});

            return page != null ? page.content() : Collections.emptyList();
        } catch (HttpClientErrorException.NotFound nf) {
            return Collections.emptyList();
        } catch (HttpClientErrorException ex) {
            log.error("Client error searching orders from Order Service: status={}, message={}",
                    ex.getStatusCode(), ex.getMessage());
            throw new OrderServiceClientException("Order service returned client error: " + ex.getMessage(), ex);
        } catch (Exception ex) {
            log.error("Error communicating with Order Service searching orders at [{}]: {}", orderServiceUrl, ex.getMessage());
            throw new OrderServiceClientException("Failed to communicate with Order Service: " + ex.getMessage(), ex);
        }
    }

    public List<AdminSagaSummaryDto> getStuckSagas(int limit, String adminJwt) {
        int effectiveLimit = Math.min(Math.max(1, limit), 20);
        try {
            var request = restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/api/v1/admin/orders/sagas/stuck")
                            .queryParam("page", 0)
                            .queryParam("size", effectiveLimit)
                            .build())
                    .header("X-Internal-Service-Key", internalServiceKey)
                    .accept(MediaType.APPLICATION_JSON);

            if (adminJwt != null && !adminJwt.isBlank()) {
                request.header("Authorization", adminJwt.startsWith("Bearer ") ? adminJwt : "Bearer " + adminJwt);
            }

            AdminPagedResponseDto<AdminSagaSummaryDto> page = request
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {});

            return page != null ? page.content() : Collections.emptyList();
        } catch (HttpClientErrorException.NotFound nf) {
            return Collections.emptyList();
        } catch (HttpClientErrorException ex) {
            log.error("Client error retrieving stuck sagas from Order Service: status={}, message={}",
                    ex.getStatusCode(), ex.getMessage());
            throw new OrderServiceClientException("Order service returned client error: " + ex.getMessage(), ex);
        } catch (Exception ex) {
            log.error("Error communicating with Order Service retrieving stuck sagas at [{}]: {}", orderServiceUrl, ex.getMessage());
            throw new OrderServiceClientException("Failed to communicate with Order Service: " + ex.getMessage(), ex);
        }
    }

    public List<AdminRefundOutboxDto> getFailedRefunds(int limit, String adminJwt) {
        int effectiveLimit = Math.min(Math.max(1, limit), 20);
        try {
            var request = restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/api/v1/admin/orders/refunds/failed")
                            .queryParam("page", 0)
                            .queryParam("size", effectiveLimit)
                            .build())
                    .header("X-Internal-Service-Key", internalServiceKey)
                    .accept(MediaType.APPLICATION_JSON);

            if (adminJwt != null && !adminJwt.isBlank()) {
                request.header("Authorization", adminJwt.startsWith("Bearer ") ? adminJwt : "Bearer " + adminJwt);
            }

            AdminPagedResponseDto<AdminRefundOutboxDto> page = request
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {});

            return page != null ? page.content() : Collections.emptyList();
        } catch (HttpClientErrorException.NotFound nf) {
            return Collections.emptyList();
        } catch (HttpClientErrorException ex) {
            log.error("Client error retrieving failed refunds from Order Service: status={}, message={}",
                    ex.getStatusCode(), ex.getMessage());
            throw new OrderServiceClientException("Order service returned client error: " + ex.getMessage(), ex);
        } catch (Exception ex) {
            log.error("Error communicating with Order Service retrieving failed refunds at [{}]: {}", orderServiceUrl, ex.getMessage());
            throw new OrderServiceClientException("Failed to communicate with Order Service: " + ex.getMessage(), ex);
        }
    }

    public Optional<OrderDetailsDto> getAdminOrderDetail(String orderNumber, String adminJwt) {
        if (orderNumber == null || orderNumber.isBlank()) {
            return Optional.empty();
        }
        try {
            var request = restClient.get()
                    .uri("/api/v1/admin/orders/{orderNumber}", orderNumber.trim())
                    .header("X-Internal-Service-Key", internalServiceKey)
                    .accept(MediaType.APPLICATION_JSON);

            if (adminJwt != null && !adminJwt.isBlank()) {
                request.header("Authorization", adminJwt.startsWith("Bearer ") ? adminJwt : "Bearer " + adminJwt);
            }

            OrderDetailsDto dto = request
                    .retrieve()
                    .body(OrderDetailsDto.class);

            return Optional.ofNullable(dto);
        } catch (HttpClientErrorException.NotFound nf) {
            return Optional.empty();
        } catch (HttpClientErrorException ex) {
            log.error("Client error retrieving admin order detail for [{}] from Order Service: status={}, message={}",
                    orderNumber, ex.getStatusCode(), ex.getMessage());
            throw new OrderServiceClientException("Order service returned client error: " + ex.getMessage(), ex);
        } catch (Exception ex) {
            log.error("Error communicating with Order Service for order [{}] at [{}]: {}", orderNumber, orderServiceUrl, ex.getMessage());
            throw new OrderServiceClientException("Failed to communicate with Order Service: " + ex.getMessage(), ex);
        }
    }
}
