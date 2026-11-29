package com.shopverse.orderservice.service;

import com.shopverse.orderservice.client.PaymentServiceClient;
import com.shopverse.orderservice.client.dto.PaymentResponseDto;
import com.shopverse.orderservice.dto.AdminCurrencyRevenueDto;
import com.shopverse.orderservice.dto.AdminOrderDetailResponse;
import com.shopverse.orderservice.dto.AdminOrderMetricsResponse;
import com.shopverse.orderservice.dto.AdminReasonRequest;
import com.shopverse.orderservice.dto.AdminRefundOutboxDto;
import com.shopverse.orderservice.dto.AdminSagaSummaryDto;
import com.shopverse.orderservice.dto.OrderResponse;
import com.shopverse.orderservice.dto.PagedResponse;
import com.shopverse.orderservice.entity.Order;
import com.shopverse.orderservice.entity.OrderRefundOutbox;
import com.shopverse.orderservice.entity.OrderStatus;
import com.shopverse.orderservice.entity.SagaState;
import com.shopverse.orderservice.exception.OrderConflictException;
import com.shopverse.orderservice.exception.OrderNotFoundException;
import com.shopverse.orderservice.repository.OrderRefundOutboxRepository;
import com.shopverse.orderservice.repository.OrderRepository;
import com.shopverse.orderservice.repository.OrderSagaRepository;
import com.shopverse.orderservice.shipment.dto.ShipmentResponse;
import com.shopverse.orderservice.shipment.repository.ShipmentRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class AdminOrderService {

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "id", "orderNumber", "userId", "status", "totalAmount", "currency", "createdAt", "updatedAt"
    );

    private static final List<SagaState> STUCK_SAGA_STATES = List.of(
            SagaState.COMPENSATION_FAILED,
            SagaState.MANUAL_INTERVENTION,
            SagaState.COMPENSATING,
            SagaState.CONFIRMING
    );

    private static final Set<String> GROSS_REVENUE_STATUSES = Set.of(
            "CONFIRMED", "PROCESSING", "SHIPPED", "DELIVERED"
    );

    private static final Set<String> REFUNDED_STATUSES = Set.of(
            "REFUNDED", "REFUND_PENDING"
    );

    private final OrderRepository orderRepository;
    private final OrderSagaRepository orderSagaRepository;
    private final OrderRefundOutboxRepository refundOutboxRepository;
    private final ShipmentRepository shipmentRepository;
    private final PaymentServiceClient paymentServiceClient;
    private final AdminAuditLogService auditLogService;
    private final TransactionTemplate transactionTemplate;

    public AdminOrderService(
            OrderRepository orderRepository,
            OrderSagaRepository orderSagaRepository,
            OrderRefundOutboxRepository refundOutboxRepository,
            ShipmentRepository shipmentRepository,
            PaymentServiceClient paymentServiceClient,
            AdminAuditLogService auditLogService,
            TransactionTemplate transactionTemplate) {
        this.orderRepository = orderRepository;
        this.orderSagaRepository = orderSagaRepository;
        this.refundOutboxRepository = refundOutboxRepository;
        this.shipmentRepository = shipmentRepository;
        this.paymentServiceClient = paymentServiceClient;
        this.auditLogService = auditLogService;
        this.transactionTemplate = transactionTemplate;
    }

    public PagedResponse<OrderResponse> searchOrders(
            int page,
            int size,
            String sort,
            String q,
            OrderStatus status,
            Long userId,
            LocalDateTime from,
            LocalDateTime to) {
        if (page < 0) {
            throw new IllegalArgumentException("Page index must not be negative");
        }
        if (size < 1 || size > 100) {
            throw new IllegalArgumentException("Page size must be between 1 and 100");
        }

        Pageable pageable = PageRequest.of(page, size, parseSort(sort));

        return transactionTemplate.execute(txStatus -> {
            Specification<Order> spec = (root, query, cb) -> {
                List<Predicate> predicates = new ArrayList<>();
                if (q != null && !q.isBlank()) {
                    String pattern = "%" + q.trim().toLowerCase() + "%";
                    predicates.add(cb.or(
                            cb.like(cb.lower(root.get("orderNumber")), pattern),
                            cb.like(cb.lower(root.get("customerEmail")), pattern),
                            cb.like(cb.lower(root.get("paymentId")), pattern)
                    ));
                }
                if (status != null) {
                    predicates.add(cb.equal(root.get("status"), status));
                }
                if (userId != null) {
                    predicates.add(cb.equal(root.get("userId"), userId));
                }
                if (from != null) {
                    predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), from));
                }
                if (to != null) {
                    predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), to));
                }
                return cb.and(predicates.toArray(new Predicate[0]));
            };

            Page<OrderResponse> result = orderRepository.findAll(spec, pageable).map(OrderResponse::fromEntity);
            return PagedResponse.fromPage(result);
        });
    }

    public AdminOrderDetailResponse getOrderDetail(String orderNumber) {
        return transactionTemplate.execute(txStatus -> {
            Order order = orderRepository.findByOrderNumberWithItems(orderNumber)
                    .orElseThrow(() -> new OrderNotFoundException("orderNumber " + orderNumber));

            AdminSagaSummaryDto saga = orderSagaRepository.findByOrderNumber(orderNumber)
                    .map(AdminSagaSummaryDto::fromEntity)
                    .orElse(null);

            ShipmentResponse shipment = shipmentRepository.findByOrderNumber(orderNumber)
                    .map(ShipmentResponse::fromEntity)
                    .orElse(null);

            List<AdminRefundOutboxDto> refunds = refundOutboxRepository.findByOrderNumber(orderNumber).stream()
                    .map(AdminRefundOutboxDto::fromEntity)
                    .toList();

            return new AdminOrderDetailResponse(
                    OrderResponse.fromEntity(order),
                    saga,
                    shipment,
                    refunds
            );
        });
    }

    public AdminOrderMetricsResponse getOrderMetrics() {
        return transactionTemplate.execute(txStatus -> {
            List<Object[]> rows = orderRepository.summarizeByCurrencyAndStatus();
            long totalOrders = 0;
            Map<String, Long> countsByStatus = new LinkedHashMap<>();
            Map<String, CurrencyAccumulator> byCurrency = new LinkedHashMap<>();

            for (Object[] row : rows) {
                String currency = row[0] != null ? row[0].toString().toUpperCase() : "USD";
                String statusName = row[1] != null ? row[1].toString() : "UNKNOWN";
                long count = ((Number) row[2]).longValue();
                BigDecimal amount = toBigDecimal(row[3]);

                totalOrders += count;
                countsByStatus.merge(statusName, count, Long::sum);

                CurrencyAccumulator acc = byCurrency.computeIfAbsent(currency, ignored -> new CurrencyAccumulator());
                acc.orderCount += count;
                if (GROSS_REVENUE_STATUSES.contains(statusName)) {
                    acc.grossVolume = acc.grossVolume.add(amount);
                }
                if (REFUNDED_STATUSES.contains(statusName)) {
                    acc.refundedVolume = acc.refundedVolume.add(amount);
                }
            }

            List<AdminCurrencyRevenueDto> revenueByCurrency = byCurrency.entrySet().stream()
                    .map(e -> new AdminCurrencyRevenueDto(
                            e.getKey(),
                            e.getValue().orderCount,
                            e.getValue().grossVolume,
                            e.getValue().refundedVolume
                    ))
                    .toList();

            long stuckSagaCount = orderSagaRepository.countByStateIn(
                    List.of(SagaState.COMPENSATION_FAILED, SagaState.MANUAL_INTERVENTION)
            );
            long failedRefundCount = refundOutboxRepository.countByStatus("FAILED");

            return new AdminOrderMetricsResponse(
                    totalOrders,
                    countsByStatus.getOrDefault("PENDING_PAYMENT", 0L),
                    countsByStatus.getOrDefault("CONFIRMED", 0L),
                    countsByStatus.getOrDefault("SHIPPED", 0L),
                    countsByStatus.getOrDefault("DELIVERED", 0L),
                    countsByStatus.getOrDefault("CANCELLED", 0L),
                    countsByStatus.getOrDefault("FAILED", 0L),
                    stuckSagaCount,
                    failedRefundCount,
                    revenueByCurrency
            );
        });
    }

    public PagedResponse<AdminSagaSummaryDto> getStuckSagas(int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        Pageable pageable = PageRequest.of(safePage, safeSize);
        return transactionTemplate.execute(txStatus ->
                PagedResponse.fromPage(
                        orderSagaRepository.findByStateIn(STUCK_SAGA_STATES, pageable)
                                .map(AdminSagaSummaryDto::fromEntity)
                )
        );
    }

    public PagedResponse<AdminRefundOutboxDto> getFailedRefunds(int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        Pageable pageable = PageRequest.of(safePage, safeSize);
        return transactionTemplate.execute(txStatus ->
                PagedResponse.fromPage(
                        refundOutboxRepository.findByStatusOrderByCreatedAtDesc("FAILED", pageable)
                                .map(AdminRefundOutboxDto::fromEntity)
                )
        );
    }

    public AdminRefundOutboxDto retryFailedRefund(Long outboxId, AdminReasonRequest request) {
        ClaimedRefundContext claimed = transactionTemplate.execute(txStatus -> {
            OrderRefundOutbox existing = refundOutboxRepository.findById(outboxId)
                    .orElseThrow(() -> new OrderNotFoundException("Refund outbox id " + outboxId));

            String previousStatus = existing.getStatus();
            if ("SENT".equalsIgnoreCase(previousStatus)) {
                throw new OrderConflictException("Refund outbox " + outboxId + " has already been processed (status=SENT)");
            }
            if ("PROCESSING".equalsIgnoreCase(previousStatus)) {
                throw new OrderConflictException("Refund outbox " + outboxId + " is currently being processed");
            }

            int updated = refundOutboxRepository.claimForManualRetry(outboxId, LocalDateTime.now().plusSeconds(30));
            if (updated == 0) {
                throw new OrderConflictException("Refund outbox " + outboxId + " could not be claimed for manual retry");
            }

            OrderRefundOutbox locked = refundOutboxRepository.findById(outboxId)
                    .orElseThrow(() -> new OrderNotFoundException("Refund outbox id " + outboxId));

            return new ClaimedRefundContext(
                    locked.getId(),
                    locked.getOrderNumber(),
                    locked.getPaymentId(),
                    locked.getRefundIdempotencyKey(),
                    locked.getAmount(),
                    locked.getCurrency(),
                    previousStatus
            );
        });

        // Dispatch downstream idempotent refund outside long database transaction lock
        String errorMessage = null;
        boolean refunded = false;
        try {
            PaymentResponseDto response = paymentServiceClient.executeInternalRefund(
                    claimed.paymentId(),
                    claimed.refundIdempotencyKey(),
                    claimed.orderNumber(),
                    claimed.amount(),
                    claimed.currency(),
                    request.reason()
            );
            if (response != null && "REFUNDED".equalsIgnoreCase(response.status())) {
                refunded = true;
            } else {
                String returnedStatus = response != null ? response.status() : "UNKNOWN";
                errorMessage = "Payment service returned status " + returnedStatus + " during manual retry";
            }
        } catch (Exception ex) {
            errorMessage = ex.getMessage() != null ? ex.getMessage() : "Error invoking payment service refund";
        }

        final boolean finalRefunded = refunded;
        final String finalError = errorMessage;

        return transactionTemplate.execute(txStatus -> {
            OrderRefundOutbox item = refundOutboxRepository.findById(claimed.outboxId())
                    .orElseThrow(() -> new OrderNotFoundException("Refund outbox id " + claimed.outboxId()));

            if (finalRefunded) {
                item.markSent();
                refundOutboxRepository.save(item);
                auditLogService.record(
                        "ORDER_REFUND_RETRIED",
                        "ORDER",
                        "REFUND_OUTBOX",
                        String.valueOf(claimed.outboxId()),
                        "status=" + claimed.previousStatus(),
                        "status=SENT,key=" + claimed.refundIdempotencyKey(),
                        request.reason()
                );
            } else {
                item.recordFailure(finalError, 15);
                refundOutboxRepository.save(item);
                auditLogService.record(
                        "ORDER_REFUND_RETRY_FAILED",
                        "ORDER",
                        "REFUND_OUTBOX",
                        String.valueOf(claimed.outboxId()),
                        "status=" + claimed.previousStatus(),
                        "status=" + item.getStatus() + ",error=" + finalError,
                        request.reason()
                );
            }
            return AdminRefundOutboxDto.fromEntity(item);
        });
    }

    private Sort parseSort(String sortParam) {
        if (sortParam == null || sortParam.isBlank()) {
            return Sort.by(Sort.Direction.DESC, "createdAt", "id");
        }
        String[] parts = sortParam.split(",");
        String property = parts[0].trim();
        if (!ALLOWED_SORT_FIELDS.contains(property)) {
            throw new IllegalArgumentException("Invalid sort property: " + property);
        }
        Sort.Direction direction = Sort.Direction.DESC;
        if (parts.length > 1) {
            String dir = parts[1].trim().toUpperCase();
            if ("ASC".equals(dir)) {
                direction = Sort.Direction.ASC;
            } else if (!"DESC".equals(dir)) {
                throw new IllegalArgumentException("Invalid sort direction: " + parts[1]);
            }
        }
        return Sort.by(direction, property);
    }

    private static BigDecimal toBigDecimal(Object val) {
        if (val == null) {
            return BigDecimal.ZERO;
        }
        if (val instanceof BigDecimal bd) {
            return bd;
        }
        return new BigDecimal(val.toString());
    }

    private static final class CurrencyAccumulator {
        long orderCount = 0;
        BigDecimal grossVolume = BigDecimal.ZERO;
        BigDecimal refundedVolume = BigDecimal.ZERO;
    }

    private record ClaimedRefundContext(
            Long outboxId,
            String orderNumber,
            String paymentId,
            String refundIdempotencyKey,
            BigDecimal amount,
            String currency,
            String previousStatus
    ) {
    }
}
