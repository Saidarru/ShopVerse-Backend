package com.shopverse.orderservice.repository;

import com.shopverse.orderservice.entity.OrderOutbox;
import com.shopverse.orderservice.entity.OutboxStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface OrderOutboxRepository extends JpaRepository<OrderOutbox, Long> {

    Optional<OrderOutbox> findByEventId(String eventId);

    boolean existsByAggregateIdAndEventType(String aggregateId, String eventType);

    @Query("SELECT o FROM OrderOutbox o WHERE o.status = :status AND o.nextAttemptAt <= :now ORDER BY o.id ASC")
    List<OrderOutbox> findPendingEvents(@Param("status") OutboxStatus status, @Param("now") LocalDateTime now, Pageable pageable);
}
