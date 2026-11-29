package com.shopverse.paymentservice.repository;

import com.shopverse.paymentservice.entity.PaymentOutbox;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface PaymentOutboxRepository extends JpaRepository<PaymentOutbox, Long> {

    List<PaymentOutbox> findTop50ByStatusAndNextRetryAtBeforeOrderByCreatedAtAsc(String status, LocalDateTime cutoff);

    @Query("SELECT p.id FROM PaymentOutbox p WHERE (p.status = 'PENDING' OR (p.status = 'PROCESSING' AND p.nextRetryAt <= :staleThreshold)) AND p.nextRetryAt <= :now ORDER BY p.createdAt ASC")
    List<Long> findReadyForDispatch(
            @Param("now") LocalDateTime now,
            @Param("staleThreshold") LocalDateTime staleThreshold,
            Pageable pageable
    );

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE PaymentOutbox p SET p.status = 'PROCESSING', p.nextRetryAt = :processingDeadline WHERE p.id = :id AND (p.status = 'PENDING' OR (p.status = 'PROCESSING' AND p.nextRetryAt <= :now))")
    int claimRecord(
            @Param("id") Long id,
            @Param("now") LocalDateTime now,
            @Param("processingDeadline") LocalDateTime processingDeadline
    );
}
