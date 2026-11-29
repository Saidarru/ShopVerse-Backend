package com.shopverse.paymentservice.repository;

import com.shopverse.paymentservice.entity.PaymentWebhookEvent;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface PaymentWebhookEventRepository extends JpaRepository<PaymentWebhookEvent, Long> {

    Optional<PaymentWebhookEvent> findByEventId(String eventId);

    boolean existsByEventId(String eventId);

    @Query("SELECT e FROM PaymentWebhookEvent e WHERE (e.status = 'PENDING' AND e.nextRetryAt <= :now) " +
           "OR (e.status = 'PROCESSING' AND e.nextRetryAt < :staleThreshold) " +
           "ORDER BY e.nextRetryAt ASC, e.id ASC")
    List<PaymentWebhookEvent> findReadyForRetry(
            @Param("now") LocalDateTime now,
            @Param("staleThreshold") LocalDateTime staleThreshold,
            Pageable pageable
    );

    @Modifying
    @Transactional
    @Query("UPDATE PaymentWebhookEvent e SET e.status = 'PROCESSING', e.nextRetryAt = :processingDeadline " +
           "WHERE e.id = :id AND (e.status = 'PENDING' OR (e.status = 'PROCESSING' AND e.nextRetryAt < :now))")
    int claimRecord(
            @Param("id") Long id,
            @Param("now") LocalDateTime now,
            @Param("processingDeadline") LocalDateTime processingDeadline
    );
}
