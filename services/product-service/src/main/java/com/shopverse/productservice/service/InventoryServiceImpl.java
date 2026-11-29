package com.shopverse.productservice.service;

import com.shopverse.productservice.dto.ReservationReleaseRequest;
import com.shopverse.productservice.dto.ReservationRequest;
import com.shopverse.productservice.dto.ReservationResponse;
import com.shopverse.productservice.entity.Product;
import com.shopverse.productservice.entity.ProductReservation;
import com.shopverse.productservice.entity.ProductStatus;
import com.shopverse.productservice.entity.ReservationStatus;
import com.shopverse.productservice.exception.InsufficientStockException;
import com.shopverse.productservice.exception.InvalidProductOperationException;
import com.shopverse.productservice.exception.InvalidReservationStateException;
import com.shopverse.productservice.exception.ResourceNotFoundException;
import com.shopverse.productservice.repository.ProductRepository;
import com.shopverse.productservice.repository.ProductReservationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Service
public class InventoryServiceImpl implements InventoryService {

    private static final Logger log = LoggerFactory.getLogger(InventoryServiceImpl.class);

    private final ProductRepository productRepository;
    private final ProductReservationRepository reservationRepository;
    private final InventoryPersistenceService inventoryPersistenceService;
    private final int defaultTtlMinutes;

    public InventoryServiceImpl(
            ProductRepository productRepository,
            ProductReservationRepository reservationRepository,
            InventoryPersistenceService inventoryPersistenceService,
            @Value("${app.inventory.reservation-ttl-minutes:15}") int defaultTtlMinutes) {
        this.productRepository = productRepository;
        this.reservationRepository = reservationRepository;
        this.inventoryPersistenceService = inventoryPersistenceService;
        this.defaultTtlMinutes = defaultTtlMinutes;
    }

    @Override
    @Transactional
    public ReservationResponse reserve(ReservationRequest request) {
        String reservationId = request.reservationId().trim();
        log.info("Processing reservation request: reservationId={}, orderNumber={}, productId={}, quantity={}",
                reservationId, request.orderNumber(), request.productId(), request.quantity());

        // 1. Idempotency Check
        Optional<ProductReservation> existingOpt = reservationRepository.findByReservationId(reservationId);
        if (existingOpt.isPresent()) {
            ProductReservation existing = existingOpt.get();
            if (!existing.getOrderNumber().equals(request.orderNumber().trim())
                    || !existing.getProduct().getId().equals(request.productId())) {
                log.warn("Conflicting reservation key reuse: reservationId={} already associated with order={}, product={}",
                        reservationId, existing.getOrderNumber(), existing.getProduct().getId());
                throw new IllegalArgumentException("Reservation ID '" + reservationId + "' already exists for a different order or product");
            }
            if (existing.getStatus() == ReservationStatus.RELEASED) {
                log.warn("Attempt to re-reserve previously released reservation: reservationId={}", reservationId);
                throw new InvalidReservationStateException("Reservation '" + reservationId + "' has already been released and cannot be re-reserved");
            }
            log.info("Idempotent reservation request recognized: reservationId={}, status={}", reservationId, existing.getStatus());
            return ReservationResponse.fromEntity(existing);
        }

        // 2. Validate quantity
        if (request.quantity() == null || request.quantity() <= 0) {
            throw new IllegalArgumentException("Reservation quantity must be greater than zero");
        }

        // 3. Product existence & status validation
        Product product = productRepository.findById(request.productId())
                .orElseThrow(() -> new ResourceNotFoundException("Product with ID " + request.productId() + " not found"));

        if (product.getStatus() != ProductStatus.ACTIVE) {
            log.warn("Product is not ACTIVE: productId={}, status={}", product.getId(), product.getStatus());
            throw new InvalidProductOperationException("Product '" + product.getName() + "' (ID: " + product.getId() + ") is not active for ordering (status: " + product.getStatus() + ")");
        }

        // 4. Atomic conditional stock deduction in database
        int rowsAffected = productRepository.decrementStockIfAvailable(request.productId(), request.quantity());
        if (rowsAffected == 0) {
            Product freshProduct = productRepository.findById(request.productId()).orElse(product);
            log.warn("Insufficient stock for productId={}: requested={}, available={}",
                    product.getId(), request.quantity(), freshProduct.getStockQuantity());
            throw new InsufficientStockException("Insufficient stock for product '" + product.getName() + "' (SKU: " + product.getSku() + "). Requested: " + request.quantity() + ", Available: " + freshProduct.getStockQuantity());
        }

        // 5. Persist reservation record in the SAME local database transaction
        int ttl = (request.ttlMinutes() != null && request.ttlMinutes() > 0) ? request.ttlMinutes() : defaultTtlMinutes;
        LocalDateTime expiresAt = LocalDateTime.now().plusMinutes(ttl);

        ProductReservation reservation = ProductReservation.create(
                reservationId,
                request.orderNumber().trim(),
                product,
                request.quantity(),
                product.getPrice(),
                product.getName(),
                product.getSku(),
                expiresAt
        );

        try {
            ProductReservation saved = reservationRepository.save(reservation);
            log.info("Inventory reserved successfully: reservationId={}, productId={}, quantity={}, unitPrice={}, expiresAt={}",
                    saved.getReservationId(), product.getId(), saved.getQuantity(), saved.getUnitPrice(), saved.getExpiresAt());
            return ReservationResponse.fromEntity(saved);
        } catch (DataIntegrityViolationException ex) {
            // Concurrent race on same reservationId: check if another thread already inserted it
            Optional<ProductReservation> racedOpt = reservationRepository.findByReservationId(reservationId);
            if (racedOpt.isPresent()) {
                return ReservationResponse.fromEntity(racedOpt.get());
            }
            throw ex;
        }
    }

    @Override
    @Transactional
    public ReservationResponse confirm(String reservationId) {
        String normalizedId = reservationId.trim();
        log.info("Processing confirmation request: reservationId={}", normalizedId);

        ProductReservation reservation = reservationRepository.findByReservationId(normalizedId)
                .orElseThrow(() -> new ResourceNotFoundException("Reservation with ID '" + normalizedId + "' not found"));

        if (reservation.getStatus() == ReservationStatus.CONFIRMED) {
            log.info("Idempotent confirmation: reservationId={} already CONFIRMED", normalizedId);
            return ReservationResponse.fromEntity(reservation);
        }

        if (reservation.getStatus() == ReservationStatus.RELEASED) {
            log.warn("Cannot confirm released reservation: reservationId={}", normalizedId);
            throw new InvalidReservationStateException("Cannot confirm reservation '" + normalizedId + "' because it has already been released");
        }

        if (reservation.getExpiresAt().isBefore(LocalDateTime.now())) {
            log.warn("Cannot confirm expired reservation: reservationId={}, expiresAt={}", normalizedId, reservation.getExpiresAt());
            throw new InvalidReservationStateException("Cannot confirm reservation '" + normalizedId + "' because it expired at " + reservation.getExpiresAt());
        }

        LocalDateTime now = LocalDateTime.now();
        int rowsAffected = reservationRepository.transitionToConfirmed(
                normalizedId, ReservationStatus.CONFIRMED, ReservationStatus.RESERVED, now);

        if (rowsAffected > 0) {
            reservation.confirm();
            log.info("Reservation confirmed successfully: reservationId={}", normalizedId);
            return ReservationResponse.fromEntity(reservation);
        } else {
            ProductReservation fresh = reservationRepository.findByReservationId(normalizedId).orElse(reservation);
            if (fresh.getStatus() == ReservationStatus.CONFIRMED) {
                return ReservationResponse.fromEntity(fresh);
            }
            if (fresh.getStatus() == ReservationStatus.RELEASED) {
                throw new InvalidReservationStateException("Cannot confirm reservation '" + normalizedId + "' because it has already been released");
            }
            throw new InvalidReservationStateException("Cannot confirm reservation '" + normalizedId + "' due to concurrent state change");
        }
    }

    @Override
    @Transactional
    public ReservationResponse release(String reservationId, ReservationReleaseRequest request) {
        String normalizedId = reservationId.trim();
        String reason = (request != null && request.reason() != null && !request.reason().isBlank())
                ? request.reason().trim() : "UNSPECIFIED";
        log.info("Processing release request: reservationId={}, reason={}", normalizedId, reason);

        ProductReservation reservation = reservationRepository.findByReservationId(normalizedId)
                .orElseThrow(() -> new ResourceNotFoundException("Reservation with ID '" + normalizedId + "' not found"));

        if (reservation.getStatus() == ReservationStatus.RELEASED) {
            log.info("Idempotent release: reservationId={} already RELEASED. Stock will not be modified again.", normalizedId);
            return ReservationResponse.fromEntity(reservation);
        }

        // Atomic conditional transition in database guarantees exactly-once stock restoration under concurrency
        LocalDateTime now = LocalDateTime.now();
        // Retired: only passed ReservationStatus.RESERVED, causing CONFIRMED reservations on cancelled orders to fail release and leak stock.
        // int rowsAffected = reservationRepository.transitionToReleased(normalizedId, ReservationStatus.RELEASED, ReservationStatus.RESERVED, now, reason);
        // Replacement below: allow releasing both RESERVED and CONFIRMED reservations on order cancellation / compensation
        int rowsAffected = reservationRepository.transitionToReleased(
                normalizedId,
                ReservationStatus.RELEASED,
                List.of(ReservationStatus.RESERVED, ReservationStatus.CONFIRMED),
                now,
                reason);

        if (rowsAffected > 0) {
            // Increment stock back strictly once
            Long productId = reservation.resolveProductId();
            int restored = productId != null
                    ? productRepository.incrementStock(productId, reservation.getQuantity())
                    : 0;
            reservation.release(reason);
            if (restored > 0) {
                log.info("Reservation released and stock restored: reservationId={}, productId={}, quantity={}, reason={}",
                        normalizedId, productId, reservation.getQuantity(), reason);
            } else if (productId != null && productRepository.existsById(productId)) {
                throw new IllegalStateException("Failed to restore inventory stock for existing productId=" + productId);
            } else {
                log.warn("Reservation marked RELEASED without stock restoration because productId={} no longer exists: reservationId={}, quantity={}, reason={}",
                        productId, normalizedId, reservation.getQuantity(), reason);
            }
            return ReservationResponse.fromEntity(reservation);
        } else {
            ProductReservation fresh = reservationRepository.findByReservationId(normalizedId).orElse(reservation);
            if (fresh.getStatus() == ReservationStatus.RELEASED) {
                log.info("Concurrent release race lost: reservationId={} already transitioned to RELEASED by another thread.", normalizedId);
                return ReservationResponse.fromEntity(fresh);
            }
            log.error("Failed to release reservation {}: current status is {} which cannot be transitioned to RELEASED",
                    normalizedId, fresh.getStatus());
            throw new InvalidReservationStateException("Reservation " + normalizedId + " in status " + fresh.getStatus() + " cannot be released");
        }
    }

    @Override
    @Transactional(readOnly = true)
    public ReservationResponse getReservation(String reservationId) {
        String normalizedId = reservationId.trim();
        log.debug("Fetching reservation status: reservationId={}", normalizedId);
        return reservationRepository.findByReservationId(normalizedId)
                .map(ReservationResponse::fromEntity)
                .orElseThrow(() -> new ResourceNotFoundException("Reservation with ID '" + normalizedId + "' not found"));
    }

    @Override
    @Scheduled(fixedDelayString = "${app.inventory.expiry-sweeper-interval-ms:60000}", initialDelay = 30000)
    public int releaseExpiredReservations() {
        LocalDateTime now = LocalDateTime.now();
        List<ProductReservation> expiredReservations = reservationRepository.findExpiredReservations(ReservationStatus.RESERVED, now);
        if (expiredReservations.isEmpty()) {
            return 0;
        }

        int releasedCount = 0;
        log.info("Running reservation expiry sweeper: found {} expired reservations to release", expiredReservations.size());
        for (ProductReservation res : expiredReservations) {
            try {
                // Each reservation executes in its own isolated transaction (REQUIRES_NEW) via Spring AOP proxy.
                // If stock increment fails, that reservation's transaction rolls back completely (leaving it RESERVED
                // with unchanged stock), without aborting other reservations in the loop.
                Long productId = res.resolveProductId();
                boolean released = inventoryPersistenceService.releaseExpiredReservationAtomic(
                        res.getReservationId(),
                        productId,
                        res.getQuantity(),
                        now
                );

                if (released) {
                    releasedCount++;
                    log.info("Released expired reservation: reservationId={}, productId={}, quantity={}",
                            res.getReservationId(), productId, res.getQuantity());
                } else {
                    log.info("Skipped expired reservation {}: status was already transitioned concurrently",
                            res.getReservationId());
                }
            } catch (Exception ex) {
                log.error("Failed to release expired reservation {}: transaction rolled back safely",
                        res.getReservationId(), ex);
            }
        }
        return releasedCount;
    }
}

