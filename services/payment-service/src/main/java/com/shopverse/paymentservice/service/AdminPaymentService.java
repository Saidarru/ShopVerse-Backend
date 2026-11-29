package com.shopverse.paymentservice.service;

import com.shopverse.paymentservice.dto.AdminCurrencyPaymentMetricsDto;
import com.shopverse.paymentservice.dto.AdminPaymentMetricsResponse;
import com.shopverse.paymentservice.dto.PagedResponse;
import com.shopverse.paymentservice.dto.PaymentResponse;
import com.shopverse.paymentservice.entity.Payment;
import com.shopverse.paymentservice.entity.PaymentStatus;
import com.shopverse.paymentservice.repository.PaymentRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class AdminPaymentService {

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "id", "paymentId", "orderNumber", "userId", "amount", "currency", "status", "paymentMethod", "createdAt", "updatedAt"
    );

    private final PaymentRepository paymentRepository;

    public AdminPaymentService(PaymentRepository paymentRepository) {
        this.paymentRepository = paymentRepository;
    }

    @Transactional(readOnly = true)
    public PagedResponse<PaymentResponse> searchPayments(
            int page,
            int size,
            String sort,
            String q,
            PaymentStatus status,
            String paymentMethod,
            LocalDateTime from,
            LocalDateTime to) {
        if (page < 0) {
            throw new IllegalArgumentException("Page index must not be negative");
        }
        if (size < 1 || size > 100) {
            throw new IllegalArgumentException("Page size must be between 1 and 100");
        }

        Pageable pageable = PageRequest.of(page, size, parseSort(sort));

        Specification<Payment> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (q != null && !q.isBlank()) {
                String pattern = "%" + q.trim().toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("paymentId")), pattern),
                        cb.like(cb.lower(root.get("orderNumber")), pattern),
                        cb.like(cb.lower(root.get("gatewayOrderId")), pattern),
                        cb.like(cb.lower(root.get("providerTransactionId")), pattern)
                ));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (paymentMethod != null && !paymentMethod.isBlank()) {
                predicates.add(cb.equal(cb.upper(root.get("paymentMethod")), paymentMethod.trim().toUpperCase()));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), to));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<PaymentResponse> result = paymentRepository.findAll(spec, pageable).map(PaymentResponse::fromEntity);
        return PagedResponse.fromPage(result);
    }

    @Transactional(readOnly = true)
    public PagedResponse<PaymentResponse> getPendingOrFailedRefunds(int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "updatedAt", "id"));
        Page<PaymentResponse> result = paymentRepository
                .findByStatusIn(List.of(PaymentStatus.REFUND_PENDING, PaymentStatus.REFUND_FAILED), pageable)
                .map(PaymentResponse::fromEntity);
        return PagedResponse.fromPage(result);
    }

    @Transactional(readOnly = true)
    public AdminPaymentMetricsResponse getMetrics() {
        List<Object[]> rows = paymentRepository.summarizeByCurrencyAndStatus();
        long total = 0;
        Map<PaymentStatus, Long> statusCounts = new LinkedHashMap<>();
        Map<String, CurrencyAccumulator> byCurrency = new LinkedHashMap<>();

        for (Object[] row : rows) {
            String currency = row[0] != null ? row[0].toString().toUpperCase() : "USD";
            PaymentStatus st = (PaymentStatus) row[1];
            long count = ((Number) row[2]).longValue();
            BigDecimal sum = toBigDecimal(row[3]);

            total += count;
            statusCounts.merge(st, count, Long::sum);

            CurrencyAccumulator acc = byCurrency.computeIfAbsent(currency, ignored -> new CurrencyAccumulator());
            acc.paymentCount += count;
            if (st == PaymentStatus.SUCCESS || st == PaymentStatus.REFUND_PENDING || st == PaymentStatus.REFUND_FAILED) {
                acc.capturedVolume = acc.capturedVolume.add(sum);
            }
            if (st == PaymentStatus.REFUNDED) {
                acc.refundedVolume = acc.refundedVolume.add(sum);
            }
        }

        List<AdminCurrencyPaymentMetricsDto> totalsByCurrency = byCurrency.entrySet().stream()
                .map(e -> new AdminCurrencyPaymentMetricsDto(
                        e.getKey(),
                        e.getValue().paymentCount,
                        e.getValue().capturedVolume,
                        e.getValue().refundedVolume
                ))
                .toList();

        return new AdminPaymentMetricsResponse(
                total,
                statusCounts.getOrDefault(PaymentStatus.SUCCESS, 0L),
                statusCounts.getOrDefault(PaymentStatus.PENDING, 0L) + statusCounts.getOrDefault(PaymentStatus.CREATED, 0L),
                statusCounts.getOrDefault(PaymentStatus.DECLINED, 0L),
                statusCounts.getOrDefault(PaymentStatus.REFUND_PENDING, 0L),
                statusCounts.getOrDefault(PaymentStatus.REFUND_FAILED, 0L),
                statusCounts.getOrDefault(PaymentStatus.REFUNDED, 0L),
                totalsByCurrency
        );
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
        long paymentCount = 0;
        BigDecimal capturedVolume = BigDecimal.ZERO;
        BigDecimal refundedVolume = BigDecimal.ZERO;
    }
}
