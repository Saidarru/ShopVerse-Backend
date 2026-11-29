package com.shopverse.notificationservice.repository;

import com.shopverse.notificationservice.entity.NotificationProcessedEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface NotificationProcessedEventRepository extends JpaRepository<NotificationProcessedEvent, Long> {

    Optional<NotificationProcessedEvent> findByEventId(String eventId);

    boolean existsByEventId(String eventId);

    boolean existsByEventIdAndStatus(String eventId, String status);

    @org.springframework.transaction.annotation.Transactional
    @Modifying(clearAutomatically = true)
    @Query("UPDATE NotificationProcessedEvent e SET e.status = 'PROCESSING', e.lastError = null WHERE e.eventId = :eventId AND e.status = 'FAILED'")
    int reclaimFailedEvent(@Param("eventId") String eventId);
}

