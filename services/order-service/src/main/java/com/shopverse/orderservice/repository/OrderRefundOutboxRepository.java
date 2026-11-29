package com.shopverse.orderservice.repository;

import com.shopverse.orderservice.entity.OrderRefundOutbox;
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
public interface OrderRefundOutboxRepository extends JpaRepository<OrderRefundOutbox, Long> {

    Optional<OrderRefundOutbox> findByRefundIdempotencyKey(String refundIdempotencyKey);

    boolean existsByRefundIdempotencyKey(String refundIdempotencyKey);

    List<OrderRefundOutbox> findByOrderNumber(String orderNumber);

    List<OrderRefundOutbox> findByStatusOrderByCreatedAtDesc(String status);

    org.springframework.data.domain.Page<OrderRefundOutbox> findByStatusOrderByCreatedAtDesc(String status, Pageable pageable);

    long countByStatus(String status);

    @org.springframework.transaction.annotation.Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE OrderRefundOutbox r SET r.status = 'PROCESSING', r.nextRetryAt = :leaseDeadline, r.lastError = NULL WHERE r.id = :id AND r.status IN ('FAILED', 'PENDING')")
    int claimForManualRetry(
            @Param("id") Long id,
            @Param("leaseDeadline") LocalDateTime leaseDeadline
    );

    @Query("SELECT r FROM OrderRefundOutbox r WHERE (r.status = 'PENDING' OR (r.status = 'PROCESSING' AND r.nextRetryAt < :staleThreshold)) AND r.nextRetryAt <= :now ORDER BY r.createdAt ASC")
    List<OrderRefundOutbox> findReadyForDispatch(
            @Param("now") LocalDateTime now,
            @Param("staleThreshold") LocalDateTime staleThreshold,
            Pageable pageable
    );

    @org.springframework.transaction.annotation.Transactional
    @Modifying(clearAutomatically = true)
    @Query("UPDATE OrderRefundOutbox r SET r.status = 'PROCESSING', r.nextRetryAt = :processingDeadline WHERE r.id = :id AND (r.status = 'PENDING' OR (r.status = 'PROCESSING' AND r.nextRetryAt < :now))")
    int claimRecord(
            @Param("id") Long id,
            @Param("now") LocalDateTime now,
            @Param("processingDeadline") LocalDateTime processingDeadline
    );

    @org.springframework.transaction.annotation.Transactional
    @Modifying(clearAutomatically = true)
    @Query("UPDATE OrderRefundOutbox r SET r.status = 'PROCESSING', r.nextRetryAt = :processingDeadline WHERE r.id IN :ids AND (r.status = 'PENDING' OR (r.status = 'PROCESSING' AND r.nextRetryAt < :now))")
    int claimBatch(
            @Param("ids") List<Long> ids,
            @Param("now") LocalDateTime now,
            @Param("processingDeadline") LocalDateTime processingDeadline
    );
}
