package com.shopverse.productservice.service;

import com.shopverse.productservice.entity.ReservationStatus;
import com.shopverse.productservice.repository.ProductRepository;
import com.shopverse.productservice.repository.ProductReservationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * Spring-managed persistence service dedicated to atomic database transactions for inventory reservations.
 * <p>
 * Separating transactional reservation state transitions into this dedicated bean ensures that
 * invocations from the background expiry sweeper pass through Spring's AOP transaction proxy,
 * guaranteeing that each reservation's CAS update and stock increment execute within an isolated,
 * independent transaction ({@link Propagation#REQUIRES_NEW}).
 * </p>
 * <p>
 * If physical stock increment fails for a given reservation, that reservation's transaction rolls back
 * completely (restoring the reservation to RESERVED status and leaving physical stock unchanged),
 * while allowing subsequent reservations to be processed in their own isolated transactions.
 * </p>
 */
@Service
public class InventoryPersistenceService {

    private static final Logger log = LoggerFactory.getLogger(InventoryPersistenceService.class);

    private final ProductReservationRepository reservationRepository;
    private final ProductRepository productRepository;

    public InventoryPersistenceService(
            ProductReservationRepository reservationRepository,
            ProductRepository productRepository) {
        this.reservationRepository = reservationRepository;
        this.productRepository = productRepository;
    }

    /**
     * Atomically transitions a single expired reservation to RELEASED and increments product stock
     * within an isolated database transaction.
     *
     * @param reservationId the unique ID of the reservation to release
     * @param productId     the product ID whose stock will be incremented
     * @param quantity      the quantity to restore
     * @param now           the transition timestamp
     * @return true if the reservation was transitioned and stock restored; false if race was lost
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean releaseExpiredReservationAtomic(String reservationId, Long productId, Integer quantity, LocalDateTime now) {
        int rowsAffected = reservationRepository.transitionToReleased(
                reservationId,
                ReservationStatus.RELEASED,
                java.util.List.of(ReservationStatus.RESERVED),
                now,
                "EXPIRED_TTL"
        );

        if (rowsAffected > 0) {
            int restored = productId != null ? productRepository.incrementStock(productId, quantity) : 0;
            if (restored > 0) {
                log.debug("Successfully transitioned expired reservation {} and restored stock for product {}",
                        reservationId, productId);
            } else if (productId != null && productRepository.existsById(productId)) {
                throw new IllegalStateException("Failed to restore inventory stock for existing productId=" + productId);
            } else {
                log.warn("Expired reservation {} marked RELEASED without stock restoration because productId={} no longer exists",
                        reservationId, productId);
            }
            return true;
        }

        log.debug("Skipped expired reservation {}: CAS transition affected 0 rows", reservationId);
        return false;
    }
}
