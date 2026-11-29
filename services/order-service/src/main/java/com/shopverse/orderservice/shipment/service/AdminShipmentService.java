package com.shopverse.orderservice.shipment.service;

import com.shopverse.orderservice.dto.AdminShipmentMetricsResponse;
import com.shopverse.orderservice.dto.PagedResponse;
import com.shopverse.orderservice.shipment.dto.ShipmentResponse;
import com.shopverse.orderservice.shipment.entity.Shipment;
import com.shopverse.orderservice.shipment.entity.ShipmentStatus;
import com.shopverse.orderservice.shipment.repository.ShipmentRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class AdminShipmentService {

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "id", "shipmentNumber", "orderNumber", "trackingNumber", "carrier", "status", "createdAt", "updatedAt"
    );

    private final ShipmentRepository shipmentRepository;

    public AdminShipmentService(ShipmentRepository shipmentRepository) {
        this.shipmentRepository = shipmentRepository;
    }

    @Transactional(readOnly = true)
    public PagedResponse<ShipmentResponse> searchShipments(
            int page,
            int size,
            String sort,
            String q,
            ShipmentStatus status,
            String carrier) {
        if (page < 0) {
            throw new IllegalArgumentException("Page index must not be negative");
        }
        if (size < 1 || size > 100) {
            throw new IllegalArgumentException("Page size must be between 1 and 100");
        }

        Pageable pageable = PageRequest.of(page, size, parseSort(sort));

        Specification<Shipment> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (q != null && !q.isBlank()) {
                String pattern = "%" + q.trim().toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("shipmentNumber")), pattern),
                        cb.like(cb.lower(root.get("orderNumber")), pattern),
                        cb.like(cb.lower(root.get("trackingNumber")), pattern),
                        cb.like(cb.lower(root.get("recipientName")), pattern)
                ));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (carrier != null && !carrier.isBlank()) {
                predicates.add(cb.equal(cb.upper(root.get("carrier")), carrier.trim().toUpperCase()));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<ShipmentResponse> result = shipmentRepository.findAll(spec, pageable).map(ShipmentResponse::fromEntity);
        return PagedResponse.fromPage(result);
    }

    @Transactional(readOnly = true)
    public AdminShipmentMetricsResponse getMetrics() {
        long total = shipmentRepository.count();
        long createdPending = shipmentRepository.countByStatus(ShipmentStatus.PENDING)
                + shipmentRepository.countByStatus(ShipmentStatus.READY_FOR_PICKUP)
                + shipmentRepository.countByStatus(ShipmentStatus.PICKED_UP);
        long inTransit = shipmentRepository.countByStatus(ShipmentStatus.IN_TRANSIT);
        long outForDelivery = shipmentRepository.countByStatus(ShipmentStatus.OUT_FOR_DELIVERY);
        long delivered = shipmentRepository.countByStatus(ShipmentStatus.DELIVERED);
        long failedDelivery = shipmentRepository.countByStatus(ShipmentStatus.DELIVERY_FAILED);
        long cancelled = shipmentRepository.countByStatus(ShipmentStatus.CANCELLED);

        Map<String, Long> countByCarrier = new LinkedHashMap<>();
        for (Object[] row : shipmentRepository.summarizeByCarrier()) {
            String carrierName = row[0] != null ? row[0].toString() : "UNKNOWN";
            long count = ((Number) row[1]).longValue();
            countByCarrier.put(carrierName, count);
        }

        return new AdminShipmentMetricsResponse(
                total,
                createdPending,
                inTransit,
                outForDelivery,
                delivered,
                failedDelivery,
                cancelled,
                countByCarrier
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
}
