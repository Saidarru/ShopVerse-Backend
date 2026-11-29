package com.shopverse.orderservice.repository;

import com.shopverse.orderservice.entity.OrderInventoryReleaseOutbox;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface OrderInventoryReleaseOutboxRepository extends JpaRepository<OrderInventoryReleaseOutbox, Long> {

    Optional<OrderInventoryReleaseOutbox> findByReleaseIdempotencyKey(String releaseIdempotencyKey);

    boolean existsByReleaseIdempotencyKey(String releaseIdempotencyKey);

    List<OrderInventoryReleaseOutbox> findByOrderNumber(String orderNumber);

    Optional<OrderInventoryReleaseOutbox> findByReservationId(String reservationId);

    List<OrderInventoryReleaseOutbox> findByStatusOrderByCreatedAtDesc(String status);

    @Query("SELECT r FROM OrderInventoryReleaseOutbox r WHERE (r.status = 'PENDING' OR (r.status = 'PROCESSING' AND r.nextRetryAt < :staleThreshold)) AND r.nextRetryAt <= :now ORDER BY r.createdAt ASC")
    List<OrderInventoryReleaseOutbox> findReadyForDispatch(
            @Param("now") LocalDateTime now,
            @Param("staleThreshold") LocalDateTime staleThreshold,
            Pageable pageable
    );

    @org.springframework.transaction.annotation.Transactional
    @Modifying(clearAutomatically = true)
    @Query("UPDATE OrderInventoryReleaseOutbox r SET r.status = 'PROCESSING', r.nextRetryAt = :processingDeadline WHERE r.id = :id AND (r.status = 'PENDING' OR (r.status = 'PROCESSING' AND r.nextRetryAt < :now))")
    int claimRecord(
            @Param("id") Long id,
            @Param("now") LocalDateTime now,
            @Param("processingDeadline") LocalDateTime processingDeadline
    );
}

