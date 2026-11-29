package com.shopverse.apigateway.exception;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.apigateway.filter.CorrelationIdGlobalFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.server.WebExceptionHandler;
import org.springframework.cloud.gateway.support.NotFoundException;
import org.springframework.cloud.gateway.support.TimeoutException;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.net.ConnectException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Global reactive error handler converting downstream communication failures,
 * timeouts, and routing errors into standardized RFC 7807 ProblemDetail JSON responses.
 */
@Component
public class GlobalGatewayExceptionHandler implements WebExceptionHandler, Ordered {

    private static final Logger log = LoggerFactory.getLogger(GlobalGatewayExceptionHandler.class);
    private final ObjectMapper objectMapper;

    public GlobalGatewayExceptionHandler(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, Throwable ex) {
        ServerHttpResponse response = exchange.getResponse();

        if (response.isCommitted()) {
            return Mono.error(ex);
        }

        HttpStatusCode statusCode = resolveStatusCode(ex);
        String title = resolveTitle(statusCode);
        String detail = resolveDetail(ex, statusCode);

        String correlationId = exchange.getAttributeOrDefault(
                CorrelationIdGlobalFilter.CORRELATION_ID_ATTR,
                "unknown"
        );

        log.error("Gateway error [corrId={}, status={}, path={}]: {}",
                correlationId, statusCode.value(), exchange.getRequest().getURI().getRawPath(), ex.getMessage());

        response.setStatusCode(statusCode);
        response.getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);
        response.getHeaders().set(CorrelationIdGlobalFilter.CORRELATION_ID_HEADER, correlationId);

        Map<String, Object> errorBody = new LinkedHashMap<>();
        errorBody.put("type", "about:blank");
        errorBody.put("title", title);
        errorBody.put("status", statusCode.value());
        errorBody.put("detail", detail);
        errorBody.put("instance", exchange.getRequest().getURI().getRawPath());
        errorBody.put("timestamp", Instant.now().toString());
        errorBody.put("correlationId", correlationId);

        byte[] bytes;
        try {
            bytes = objectMapper.writeValueAsBytes(errorBody);
        } catch (JsonProcessingException e) {
            bytes = ("{\"status\":" + statusCode.value() + ",\"title\":\"" + title + "\"}").getBytes(StandardCharsets.UTF_8);
        }

        DataBuffer buffer = response.bufferFactory().wrap(bytes);
        return response.writeWith(Mono.just(buffer));
    }

    private HttpStatusCode resolveStatusCode(Throwable ex) {
        if (ex instanceof ResponseStatusException rse) {
            return rse.getStatusCode();
        }
        if (ex instanceof NotFoundException) {
            return HttpStatus.NOT_FOUND;
        }
        if (ex instanceof TimeoutException || ex instanceof java.util.concurrent.TimeoutException) {
            return HttpStatus.GATEWAY_TIMEOUT;
        }
        if (ex instanceof ConnectException) {
            return HttpStatus.SERVICE_UNAVAILABLE;
        }
        return HttpStatus.BAD_GATEWAY;
    }

    private String resolveTitle(HttpStatusCode status) {
        if (status instanceof HttpStatus httpStatus) {
            return httpStatus.getReasonPhrase();
        }
        return "Gateway Error";
    }

    private String resolveDetail(Throwable ex, HttpStatusCode status) {
        if (status.equals(HttpStatus.NOT_FOUND)) {
            return "The requested downstream resource or service was not found";
        }
        if (status.equals(HttpStatus.GATEWAY_TIMEOUT)) {
            return "The downstream microservice did not respond within the configured timeout";
        }
        if (status.equals(HttpStatus.SERVICE_UNAVAILABLE)) {
            return "The downstream microservice is currently unavailable or unreachable";
        }
        return "An error occurred while routing the request to downstream service";
    }

    @Override
    public int getOrder() {
        // Higher precedence than Spring Boot's DefaultErrorWebExceptionHandler (-1)
        return -2;
    }
}

