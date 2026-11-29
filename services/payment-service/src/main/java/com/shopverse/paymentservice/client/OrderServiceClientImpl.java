package com.shopverse.paymentservice.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.paymentservice.client.dto.InternalOrderDto;
import com.shopverse.paymentservice.exception.PaymentAccessDeniedException;
import com.shopverse.paymentservice.exception.PaymentAuthenticationException;
import com.shopverse.paymentservice.exception.PaymentNotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@Component
public class OrderServiceClientImpl implements OrderServiceClient {

    private static final Logger log = LoggerFactory.getLogger(OrderServiceClientImpl.class);

    private final RestTemplate restTemplate;
    private final String orderServiceUrl;
    private final String internalServiceKey;
    private final ObjectMapper objectMapper;

    public OrderServiceClientImpl(
            RestTemplate restTemplate,
            @Value("${app.services.order-service.url:http://localhost:8084}") String orderServiceUrl,
            @Value("${app.service.internal-key:}") String internalServiceKey) {
        this(restTemplate, orderServiceUrl, internalServiceKey, new ObjectMapper());
    }

    @org.springframework.beans.factory.annotation.Autowired
    public OrderServiceClientImpl(
            RestTemplate restTemplate,
            @Value("${app.services.order-service.url:http://localhost:8084}") String orderServiceUrl,
            @Value("${app.service.internal-key:}") String internalServiceKey,
            ObjectMapper objectMapper) {
        this.restTemplate = restTemplate;
        this.orderServiceUrl = orderServiceUrl;
        this.internalServiceKey = internalServiceKey;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
    }

    @Override
    public InternalOrderDto getOrderDetails(String orderNumber) {
        return getOrderDetails(orderNumber, null);
    }

    @Override
    public InternalOrderDto getOrderDetails(String orderNumber, String customerJwt) {
        if (orderNumber == null || orderNumber.isBlank()) {
            throw new IllegalArgumentException("Order number cannot be null or blank");
        }

        String url = orderServiceUrl + "/api/v1/internal/orders/" + orderNumber.trim();
        HttpHeaders headers = new HttpHeaders();

        // 1. Service-to-service internal authentication key
        if (internalServiceKey != null && !internalServiceKey.isBlank()) {
            headers.set("X-Internal-Service-Key", internalServiceKey);
        }

        // 2. Customer Bearer JWT forwarding (from explicit param or authenticated SecurityContext)
        String resolvedToken = resolveCustomerJwt(customerJwt);
        if (resolvedToken != null && !resolvedToken.isBlank()) {
            String bearerToken = resolvedToken.startsWith("Bearer ") ? resolvedToken : "Bearer " + resolvedToken;
            headers.set(HttpHeaders.AUTHORIZATION, bearerToken);
        }

        HttpEntity<Void> entity = new HttpEntity<>(headers);

        try {
            log.info("Fetching authoritative order details for {} from {}", orderNumber, url);
            ResponseEntity<InternalOrderDto> response = restTemplate.exchange(
                    url,
                    HttpMethod.GET,
                    entity,
                    InternalOrderDto.class
            );
            return response.getBody();
        } catch (HttpClientErrorException.NotFound ex) {
            log.warn("Order {} not found in Order Service", orderNumber);
            throw new PaymentNotFoundException("Order " + orderNumber + " not found");
        } catch (HttpClientErrorException.Unauthorized ex) {
            log.warn("Unauthorized order lookup for [{}]: Order Service rejected authentication", orderNumber);
            String detail = extractDetail(ex.getResponseBodyAsString(), "Invalid or expired customer authentication token");
            throw new PaymentAuthenticationException(detail);
        } catch (HttpClientErrorException.Forbidden ex) {
            log.warn("Forbidden order lookup for [{}]: Order Service denied access", orderNumber);
            String detail = extractDetail(ex.getResponseBodyAsString(), "Access denied for order lookup: customer does not own this order or token is missing");
            throw new PaymentAccessDeniedException(detail);
        } catch (ResourceAccessException ex) {
            log.error("Order Service at [{}] is unavailable for order {}: {}", orderServiceUrl, orderNumber, ex.getMessage());
            throw new IllegalStateException("Order Service unavailable: " + ex.getMessage(), ex);
        } catch (Exception ex) {
            log.error("Failed to fetch order details for {} from Order Service: {}", orderNumber, ex.getMessage());
            throw new IllegalStateException("Failed to communicate with Order Service: " + ex.getMessage(), ex);
        }
    }

    private String resolveCustomerJwt(String explicitJwt) {
        if (explicitJwt != null && !explicitJwt.isBlank()) {
            return explicitJwt.trim();
        }

        // Fallback 1: SecurityContextHolder
        try {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth != null) {
                if (auth.getPrincipal() instanceof Jwt jwt && jwt.getTokenValue() != null) {
                    return jwt.getTokenValue().trim();
                } else if (auth instanceof JwtAuthenticationToken jat && jat.getToken() != null) {
                    return jat.getToken().getTokenValue().trim();
                } else if (auth.getCredentials() instanceof String cred && !cred.isBlank() && !"n/a".equalsIgnoreCase(cred)) {
                    return cred.trim();
                }
            }
        } catch (Exception ex) {
            log.debug("Could not resolve JWT from SecurityContextHolder: {}", ex.getMessage());
        }

        // Fallback 2: RequestContextHolder (Authorization header)
        try {
            RequestAttributes reqAttrs = RequestContextHolder.getRequestAttributes();
            if (reqAttrs instanceof ServletRequestAttributes servletAttrs) {
                HttpServletRequest req = servletAttrs.getRequest();
                String authHeader = req.getHeader(HttpHeaders.AUTHORIZATION);
                if (authHeader != null && !authHeader.isBlank()) {
                    return authHeader.startsWith("Bearer ") ? authHeader.substring(7).trim() : authHeader.trim();
                }
            }
        } catch (Exception ex) {
            log.debug("Could not resolve JWT from RequestContextHolder: {}", ex.getMessage());
        }

        return null;
    }

    private String extractDetail(String responseBody, String defaultMessage) {
        if (responseBody == null || responseBody.isBlank()) {
            return defaultMessage;
        }
        try {
            JsonNode root = objectMapper.readTree(responseBody);
            if (root.has("detail") && !root.get("detail").isNull()) {
                String detail = root.get("detail").asText();
                if (detail != null && !detail.isBlank()) {
                    return detail;
                }
            }
            if (root.has("message") && !root.get("message").isNull()) {
                String msg = root.get("message").asText();
                if (msg != null && !msg.isBlank()) {
                    return msg;
                }
            }
        } catch (Exception ignored) {
        }
        return defaultMessage;
    }
}
