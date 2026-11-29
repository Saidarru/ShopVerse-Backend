package com.shopverse.userservice.repository;

import com.shopverse.userservice.entity.UserOutbox;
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
public interface UserOutboxRepository extends JpaRepository<UserOutbox, Long> {

    Optional<UserOutbox> findByEventId(String eventId);

    boolean existsByAggregateIdAndEventType(String aggregateId, String eventType);

    List<UserOutbox> findByStatusOrderByCreatedAtDesc(String status);

    @Query("SELECT u FROM UserOutbox u WHERE (u.status = 'PENDING' OR (u.status = 'PROCESSING' AND u.nextAttemptAt < :staleThreshold)) AND u.nextAttemptAt <= :now ORDER BY u.createdAt ASC")
    List<UserOutbox> findReadyForDispatch(
            @Param("now") LocalDateTime now,
            @Param("staleThreshold") LocalDateTime staleThreshold,
            Pageable pageable
    );

    @org.springframework.transaction.annotation.Transactional
    @Modifying(clearAutomatically = true)
    @Query("UPDATE UserOutbox u SET u.status = 'PROCESSING', u.nextAttemptAt = :leaseDeadline WHERE u.id = :id AND (u.status = 'PENDING' OR (u.status = 'PROCESSING' AND u.nextAttemptAt < :now))")
    int claimRecord(
            @Param("id") Long id,
            @Param("now") LocalDateTime now,
            @Param("leaseDeadline") LocalDateTime leaseDeadline
    );
}

