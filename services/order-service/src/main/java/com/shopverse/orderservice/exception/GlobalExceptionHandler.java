package com.shopverse.orderservice.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(PricingConflictException.class)
    public ProblemDetail handlePricingConflict(PricingConflictException ex) {
        log.warn("Checkout pricing conflict: errorCode={}, expectedTotal={}, actualTotal={}, currency={}, changedItemsCount={}",
                ex.getErrorCode(), ex.getExpectedTotalAmount(), ex.getActualTotalAmount(), ex.getCurrency(), ex.getChangedItems().size());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.CONFLICT,
                ex.getMessage()
        );
        problem.setTitle("Checkout Pricing Conflict");
        problem.setType(URI.create("https://api.shopverse.com/errors/pricing-conflict"));
        problem.setProperty("errorCode", ex.getErrorCode());
        if (ex.getExpectedTotalAmount() != null) {
            problem.setProperty("expectedTotalAmount", ex.getExpectedTotalAmount());
        }
        if (ex.getActualTotalAmount() != null) {
            problem.setProperty("actualTotalAmount", ex.getActualTotalAmount());
        }
        if (ex.getCurrency() != null) {
            problem.setProperty("currency", ex.getCurrency());
        }
        problem.setProperty("changedItems", ex.getChangedItems());
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }

    @ExceptionHandler(PaymentDeclinedException.class)
    public ProblemDetail handlePaymentDeclinedException(PaymentDeclinedException ex) {
        log.warn("Payment declined: {}", ex.getMessage());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.PAYMENT_REQUIRED,
                ex.getMessage()
        );
        problem.setTitle("Payment Required");
        problem.setType(URI.create("https://api.shopverse.com/errors/payment-declined"));
        problem.setProperty("reason", ex.getReason());
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleValidationException(MethodArgumentNotValidException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST,
                "Validation failed for one or more fields"
        );
        problem.setTitle("Bad Request");
        problem.setType(URI.create("https://api.shopverse.com/errors/validation-failed"));

        Map<String, String> errors = new HashMap<>();
        for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
            errors.put(fieldError.getField(), fieldError.getDefaultMessage());
        }
        problem.setProperty("errors", errors);
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ProblemDetail handleResponseStatusException(ResponseStatusException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                ex.getStatusCode(),
                ex.getReason() != null ? ex.getReason() : ex.getMessage()
        );
        problem.setTitle(ex.getStatusCode().toString());
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }

    @ExceptionHandler(OrderNotFoundException.class)
    public ProblemDetail handleOrderNotFound(OrderNotFoundException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.NOT_FOUND,
                ex.getMessage()
        );
        problem.setTitle("Order Not Found");
        problem.setType(URI.create("https://api.shopverse.com/errors/order-not-found"));
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }

    @ExceptionHandler(AddressNotFoundException.class)
    public ProblemDetail handleAddressNotFound(AddressNotFoundException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.NOT_FOUND,
                ex.getMessage()
        );
        problem.setTitle("Address Not Found");
        problem.setType(URI.create("https://api.shopverse.com/errors/address-not-found"));
        if (ex.getAddressId() != null) {
            problem.setProperty("addressId", ex.getAddressId());
        }
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }

    @ExceptionHandler(UserServiceUnavailableException.class)
    public ProblemDetail handleUserServiceUnavailable(UserServiceUnavailableException ex) {
        log.warn("User service unavailable during order address resolution: {}", ex.getMessage());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.SERVICE_UNAVAILABLE,
                ex.getMessage()
        );
        problem.setTitle("User Service Unavailable");
        problem.setType(URI.create("https://api.shopverse.com/errors/user-service-unavailable"));
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }

    @ExceptionHandler(com.shopverse.orderservice.shipment.exception.ShipmentNotFoundException.class)
    public ProblemDetail handleShipmentNotFound(com.shopverse.orderservice.shipment.exception.ShipmentNotFoundException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.NOT_FOUND,
                ex.getMessage()
        );
        problem.setTitle("Shipment Not Found");
        problem.setType(URI.create("https://api.shopverse.com/errors/shipment-not-found"));
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }

    @ExceptionHandler(com.shopverse.orderservice.shipment.exception.ShipmentAccessDeniedException.class)
    public ProblemDetail handleShipmentAccessDenied(com.shopverse.orderservice.shipment.exception.ShipmentAccessDeniedException ex) {
        log.warn("Shipment access denied: {}", ex.getMessage());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.FORBIDDEN,
                ex.getMessage()
        );
        problem.setTitle("Forbidden");
        problem.setType(URI.create("https://api.shopverse.com/errors/forbidden"));
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }

    @ExceptionHandler(com.shopverse.orderservice.shipment.exception.InvalidShipmentStateException.class)
    public ProblemDetail handleInvalidShipmentState(com.shopverse.orderservice.shipment.exception.InvalidShipmentStateException ex) {
        log.warn("Invalid shipment state transition: {}", ex.getMessage());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.CONFLICT,
                ex.getMessage()
        );
        problem.setTitle("Invalid Shipment State");
        problem.setType(URI.create("https://api.shopverse.com/errors/invalid-shipment-state"));
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }

    @ExceptionHandler(OrderAccessDeniedException.class)
    public ProblemDetail handleOrderAccessDenied(OrderAccessDeniedException ex) {
        log.warn("Access denied: {}", ex.getMessage());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.FORBIDDEN,
                ex.getMessage()
        );
        problem.setTitle("Forbidden");
        problem.setType(URI.create("https://api.shopverse.com/errors/forbidden"));
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail handleAccessDenied(AccessDeniedException ex) {
        log.warn("Access denied: {}", ex.getMessage());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.FORBIDDEN,
                "Access denied. You do not have permission to perform this action."
        );
        problem.setTitle("Forbidden");
        problem.setType(URI.create("https://api.shopverse.com/errors/forbidden"));
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }

    @ExceptionHandler(InventoryAllocationException.class)
    public ProblemDetail handleInventoryAllocation(InventoryAllocationException ex) {
        log.warn("Inventory reservation failure: {}", ex.getMessage());
        // Retired: ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage()); which leaked raw JSON string
        // Replacement below: return clean user-facing detail and structured properties (availableStock, requestedQuantity)
        String detailMessage = (ex.getCleanDetail() != null && !ex.getCleanDetail().isBlank())
                ? ex.getCleanDetail()
                : (ex.getReason() != null && !ex.getReason().isBlank() && !ex.getReason().startsWith("{"))
                ? ex.getReason()
                : "Insufficient stock available for the requested product. Please return to your cart to update quantity.";

        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.CONFLICT,
                detailMessage
        );
        problem.setTitle("Inventory Reservation Failed");
        problem.setType(URI.create("https://api.shopverse.com/errors/insufficient-stock"));
        if (ex.getProductId() != null) {
            problem.setProperty("productId", ex.getProductId());
        }
        if (ex.getAvailableStock() != null) {
            problem.setProperty("availableStock", ex.getAvailableStock());
        }
        if (ex.getRequestedQuantity() != null) {
            problem.setProperty("requestedQuantity", ex.getRequestedQuantity());
        }
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }

    @ExceptionHandler(IdempotencyConflictException.class)
    public ProblemDetail handleIdempotencyConflict(IdempotencyConflictException ex) {
        log.warn("Idempotency conflict: {}", ex.getMessage());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.CONFLICT,
                ex.getMessage()
        );
        problem.setTitle("Idempotency Key Conflict");
        problem.setType(URI.create("https://api.shopverse.com/errors/idempotency-conflict"));
        problem.setProperty("idempotencyKey", ex.getIdempotencyKey());
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }

    @ExceptionHandler(InvalidOrderStateException.class)
    public ProblemDetail handleInvalidOrderState(InvalidOrderStateException ex) {
        log.warn("Invalid order state transition: {}", ex.getMessage());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST,
                ex.getMessage()
        );
        problem.setTitle("Invalid Order State");
        problem.setType(URI.create("https://api.shopverse.com/errors/invalid-order-state"));
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }

    @ExceptionHandler(OrderConflictException.class)
    public ProblemDetail handleOrderConflict(OrderConflictException ex) {
        log.warn("Order operation conflict: {}", ex.getMessage());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.CONFLICT,
                ex.getMessage()
        );
        problem.setTitle("Conflict");
        problem.setType(URI.create("https://api.shopverse.com/errors/conflict"));
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ProblemDetail handleIllegalArgument(IllegalArgumentException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST,
                ex.getMessage()
        );
        problem.setTitle("Bad Request");
        problem.setType(URI.create("https://api.shopverse.com/errors/bad-request"));
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }

    @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
    public ProblemDetail handleHttpMessageNotReadable(org.springframework.http.converter.HttpMessageNotReadableException ex) {
        log.warn("Malformed JSON or invalid request payload in Order Service: {}", ex.getMessage());
        Throwable cause = ex.getMostSpecificCause();
        String message = cause != null && cause.getMessage() != null ? cause.getMessage() : "Invalid or unreadable request payload";
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST,
                message
        );
        problem.setTitle("Bad Request");
        problem.setType(URI.create("https://api.shopverse.com/errors/bad-request"));
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail handleGeneralException(Exception ex) {
        log.error("Unhandled internal server error occurred", ex);
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "An unexpected internal error occurred. Please contact support."
        );
        problem.setTitle("Internal Server Error");
        problem.setType(URI.create("https://api.shopverse.com/errors/internal-error"));
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }
}

