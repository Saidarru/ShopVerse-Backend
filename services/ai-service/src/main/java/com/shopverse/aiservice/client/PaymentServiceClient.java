package com.shopverse.aiservice.client;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.aiservice.client.dto.AdminPagedResponseDto;
import com.shopverse.aiservice.client.dto.AdminPaymentMetricsDto;
import com.shopverse.aiservice.client.dto.AdminPaymentSummaryDto;
import com.shopverse.aiservice.exception.PaymentServiceClientException;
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
public class PaymentServiceClient {

    private static final Logger log = LoggerFactory.getLogger(PaymentServiceClient.class);

    private final RestClient restClient;
    private final String paymentServiceUrl;
    private final String internalServiceKey;

    @org.springframework.beans.factory.annotation.Autowired
    public PaymentServiceClient(
            @Value("${shopverse.payment-service.url:http://localhost:8086}") String paymentServiceUrl,
            @Value("${app.service.internal-key:shopverse-internal-dev-key}") String internalServiceKey,
            @Value("${shopverse.payment-service.connect-timeout-seconds:3}") int connectTimeoutSeconds,
            @Value("${shopverse.payment-service.read-timeout-seconds:5}") int readTimeoutSeconds,
            ObjectProvider<RestClient.Builder> builderProvider) {
        this.paymentServiceUrl = paymentServiceUrl;
        this.internalServiceKey = internalServiceKey;

        org.springframework.http.client.SimpleClientHttpRequestFactory requestFactory =
                new org.springframework.http.client.SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(java.time.Duration.ofSeconds(Math.max(1, connectTimeoutSeconds)));
        requestFactory.setReadTimeout(java.time.Duration.ofSeconds(Math.max(1, readTimeoutSeconds)));

        RestClient.Builder builder = builderProvider.getIfAvailable(RestClient::builder);
        this.restClient = builder
                .baseUrl(paymentServiceUrl)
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

    public PaymentServiceClient(
            String paymentServiceUrl,
            String internalServiceKey,
            ObjectProvider<RestClient.Builder> builderProvider) {
        this.paymentServiceUrl = paymentServiceUrl;
        this.internalServiceKey = internalServiceKey;
        RestClient.Builder builder = builderProvider.getIfAvailable(RestClient::builder);
        this.restClient = builder
                .baseUrl(paymentServiceUrl)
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

    public Optional<AdminPaymentMetricsDto> getPaymentMetrics(String adminJwt) {
        try {
            var request = restClient.get()
                    .uri("/api/v1/admin/payments/metrics")
                    .header("X-Internal-Service-Key", internalServiceKey)
                    .accept(MediaType.APPLICATION_JSON);

            if (adminJwt != null && !adminJwt.isBlank()) {
                request.header("Authorization", adminJwt.startsWith("Bearer ") ? adminJwt : "Bearer " + adminJwt);
            }

            AdminPaymentMetricsDto metrics = request
                    .retrieve()
                    .body(AdminPaymentMetricsDto.class);

            return Optional.ofNullable(metrics);
        } catch (HttpClientErrorException ex) {
            log.error("Client error retrieving payment metrics from Payment Service: status={}, message={}",
                    ex.getStatusCode(), ex.getMessage());
            throw new PaymentServiceClientException("Payment service returned client error: " + ex.getMessage(), ex);
        } catch (Exception ex) {
            log.error("Error communicating with Payment Service at [{}]: {}", paymentServiceUrl, ex.getMessage());
            throw new PaymentServiceClientException("Failed to communicate with Payment Service: " + ex.getMessage(), ex);
        }
    }

    public List<AdminPaymentSummaryDto> searchPayments(String status, int limit, String adminJwt) {
        int effectiveLimit = Math.min(Math.max(1, limit), 20);
        try {
            var request = restClient.get()
                    .uri(uriBuilder -> {
                        var builder = uriBuilder.path("/api/v1/admin/payments")
                                .queryParam("page", 0)
                                .queryParam("size", effectiveLimit)
                                .queryParam("sort", "createdAt,desc");
                        if (status != null && !status.isBlank()) {
                            builder.queryParam("status", status.trim().toUpperCase());
                        }
                        return builder.build();
                    })
                    .header("X-Internal-Service-Key", internalServiceKey)
                    .accept(MediaType.APPLICATION_JSON);

            if (adminJwt != null && !adminJwt.isBlank()) {
                request.header("Authorization", adminJwt.startsWith("Bearer ") ? adminJwt : "Bearer " + adminJwt);
            }

            AdminPagedResponseDto<AdminPaymentSummaryDto> page = request
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {});

            return page != null ? page.content() : Collections.emptyList();
        } catch (HttpClientErrorException.NotFound nf) {
            return Collections.emptyList();
        } catch (HttpClientErrorException ex) {
            log.error("Client error searching payments from Payment Service: status={}, message={}",
                    ex.getStatusCode(), ex.getMessage());
            throw new PaymentServiceClientException("Payment service returned client error: " + ex.getMessage(), ex);
        } catch (Exception ex) {
            log.error("Error communicating with Payment Service searching payments: {}", ex.getMessage());
            throw new PaymentServiceClientException("Failed to communicate with Payment Service: " + ex.getMessage(), ex);
        }
    }

    public List<AdminPaymentSummaryDto> getPendingRefunds(int limit, String adminJwt) {
        int effectiveLimit = Math.min(Math.max(1, limit), 20);
        try {
            var request = restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/api/v1/admin/payments/refunds/pending")
                            .queryParam("page", 0)
                            .queryParam("size", effectiveLimit)
                            .build())
                    .header("X-Internal-Service-Key", internalServiceKey)
                    .accept(MediaType.APPLICATION_JSON);

            if (adminJwt != null && !adminJwt.isBlank()) {
                request.header("Authorization", adminJwt.startsWith("Bearer ") ? adminJwt : "Bearer " + adminJwt);
            }

            AdminPagedResponseDto<AdminPaymentSummaryDto> page = request
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {});

            return page != null ? page.content() : Collections.emptyList();
        } catch (HttpClientErrorException.NotFound nf) {
            return Collections.emptyList();
        } catch (HttpClientErrorException ex) {
            log.error("Client error retrieving pending refunds from Payment Service: status={}, message={}",
                    ex.getStatusCode(), ex.getMessage());
            throw new PaymentServiceClientException("Payment service returned client error: " + ex.getMessage(), ex);
        } catch (Exception ex) {
            log.error("Error communicating with Payment Service retrieving pending refunds: {}", ex.getMessage());
            throw new PaymentServiceClientException("Failed to communicate with Payment Service: " + ex.getMessage(), ex);
        }
    }
}
