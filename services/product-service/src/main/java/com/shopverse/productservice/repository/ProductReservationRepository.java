package com.shopverse.productservice.repository;

import com.shopverse.productservice.entity.ProductReservation;
import com.shopverse.productservice.entity.ReservationStatus;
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
public interface ProductReservationRepository extends JpaRepository<ProductReservation, Long> {

    Optional<ProductReservation> findByReservationId(String reservationId);

    List<ProductReservation> findByOrderNumber(String orderNumber);

    @Query("SELECT r FROM ProductReservation r LEFT JOIN FETCH r.product WHERE r.status = :status AND r.expiresAt < :now")
    List<ProductReservation> findExpiredReservations(@Param("status") ReservationStatus status, @Param("now") LocalDateTime now);

    @Transactional
    @Modifying(clearAutomatically = true)
    @Query("UPDATE ProductReservation r SET r.status = :newStatus, r.confirmedAt = :confirmedAt, r.updatedAt = :confirmedAt WHERE r.reservationId = :reservationId AND r.status = :expectedStatus")
    int transitionToConfirmed(
            @Param("reservationId") String reservationId,
            @Param("newStatus") ReservationStatus newStatus,
            @Param("expectedStatus") ReservationStatus expectedStatus,
            @Param("confirmedAt") LocalDateTime confirmedAt
    );

    // Retired: single expectedStatus only allowed RESERVED, causing CONFIRMED reservations on cancelled orders to fail release and leak stock.
    // @Transactional
    // @Modifying(clearAutomatically = true)
    // @Query("UPDATE ProductReservation r SET r.status = :newStatus, r.releasedAt = :releasedAt, r.releaseReason = :reason, r.updatedAt = :releasedAt WHERE r.reservationId = :reservationId AND r.status = :expectedStatus")
    // int transitionToReleased(@Param("reservationId") String reservationId, @Param("newStatus") ReservationStatus newStatus, @Param("expectedStatus") ReservationStatus expectedStatus, @Param("releasedAt") LocalDateTime releasedAt, @Param("reason") String reason);
    // Replacement below: allow releasing reservations matching any of the expected statuses (e.g. RESERVED and CONFIRMED)
    @Transactional
    @Modifying(clearAutomatically = true)
    @Query("UPDATE ProductReservation r SET r.status = :newStatus, r.releasedAt = :releasedAt, r.releaseReason = :reason, r.updatedAt = :releasedAt WHERE r.reservationId = :reservationId AND r.status IN (:expectedStatuses)")
    int transitionToReleased(
            @Param("reservationId") String reservationId,
            @Param("newStatus") ReservationStatus newStatus,
            @Param("expectedStatuses") java.util.Collection<ReservationStatus> expectedStatuses,
            @Param("releasedAt") LocalDateTime releasedAt,
            @Param("reason") String reason
    );

    @Query("SELECT COALESCE(SUM(r.quantity), 0) FROM ProductReservation r WHERE r.status = com.shopverse.productservice.entity.ReservationStatus.RESERVED AND r.expiresAt > :now")
    long countActiveReservedUnits(@Param("now") LocalDateTime now);
}
