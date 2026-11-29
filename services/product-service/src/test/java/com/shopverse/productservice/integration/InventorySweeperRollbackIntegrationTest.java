package com.shopverse.productservice.integration;

import com.shopverse.productservice.dto.ReservationRequest;
import com.shopverse.productservice.dto.ReservationResponse;
import com.shopverse.productservice.entity.Product;
import com.shopverse.productservice.entity.ProductReservation;
import com.shopverse.productservice.entity.ReservationStatus;
import com.shopverse.productservice.repository.ProductRepository;
import com.shopverse.productservice.repository.ProductReservationRepository;
import com.shopverse.productservice.service.InventoryPersistenceService;
import com.shopverse.productservice.service.InventoryService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

/**
 * Integration test verifying transactional rollback invariants during background expiry sweeping.
 * <p>
 * Database Engine: In-memory H2 (PostgreSQL compatibility mode).
 * </p>
 */
@SpringBootTest
@ActiveProfiles("test")
class InventorySweeperRollbackIntegrationTest {

    @Autowired
    private InventoryService inventoryService;

    @Autowired
    private InventoryPersistenceService inventoryPersistenceService;

    @Autowired
    private ProductReservationRepository reservationRepository;

    @MockitoSpyBean
    private ProductRepository productRepository;

    private Long testProductId;

    @BeforeEach
    void setUp() {
        reservationRepository.deleteAll();
        productRepository.deleteAll();

        Product product = Product.createNew(
                "Rollback Test Product",
                "Product for rollback verification",
                "SKU-ROLLBACK-1",
                new BigDecimal("199.99"),
                10,
                "ELECTRONICS",
                "SYSTEM"
        );
        Product saved = productRepository.save(product);
        testProductId = saved.getId();
    }

    @AfterEach
    void tearDown() {
        reset(productRepository);
        reservationRepository.deleteAll();
        productRepository.deleteAll();
    }

    @Test
    @DisplayName("H2 Integration: Stock increment failure rolls back reservation CAS transition to RESERVED")
    void testStockIncrementFailureRollsBackReservationTransition_H2() {
        // 1. Reserve 2 units from initial stock 10 -> stock becomes 8
        String resId = "RES-TX-ROLLBACK-001";
        ReservationResponse response = inventoryService.reserve(
                new ReservationRequest(resId, "ORD-TX-001", testProductId, 2, 15)
        );
        assertThat(response.status()).isEqualTo(ReservationStatus.RESERVED);

        Product productAfterReserve = productRepository.findById(testProductId).orElseThrow();
        assertThat(productAfterReserve.getStockQuantity()).isEqualTo(8);

        // 2. Backdate reservation expiresAt to simulate expired TTL
        ProductReservation reservation = reservationRepository.findByReservationId(resId).orElseThrow();
        reservation.setExpiresAt(LocalDateTime.now().minusMinutes(10));
        reservationRepository.saveAndFlush(reservation);

        // 3. Spy productRepository.incrementStock to deliberately fail on this product
        doThrow(new RuntimeException("Simulated database failure during physical stock increment"))
                .when(productRepository).incrementStock(eq(testProductId), eq(2));

        // 4. Run the sweeper: it catches the error for this reservation and continues
        int releasedCount = inventoryService.releaseExpiredReservations();

        // 5. Verification of required invariants:
        // - Sweeper counted 0 releases because this transaction rolled back
        assertThat(releasedCount).isEqualTo(0);

        // - Reservation transition ROLLED BACK: status in database MUST STILL BE RESERVED (never RELEASED!)
        ProductReservation reservationAfterRollback = reservationRepository.findByReservationId(resId).orElseThrow();
        assertThat(reservationAfterRollback.getStatus()).isEqualTo(ReservationStatus.RESERVED);
        assertThat(reservationAfterRollback.getReleasedAt()).isNull();
        assertThat(reservationAfterRollback.getReleaseReason()).isNull();

        // - Physical stock ROLLED BACK: physical stock in database MUST REMAIN 8 (never 10, never corrupted!)
        Product productAfterRollback = productRepository.findById(testProductId).orElseThrow();
        assertThat(productAfterRollback.getStockQuantity()).isEqualTo(8);
    }

    @Test
    @DisplayName("H2 Integration: Failure on one reservation does not corrupt or abort subsequent reservations")
    void testPartialFailureDoesNotCorruptSubsequentReservations_H2() {
        // Create 2 reservations: res1 and res2
        String resId1 = "RES-MULTI-FAIL-1";
        String resId2 = "RES-MULTI-SUCCESS-2";

        inventoryService.reserve(new ReservationRequest(resId1, "ORD-MULTI-1", testProductId, 2, 15));
        inventoryService.reserve(new ReservationRequest(resId2, "ORD-MULTI-2", testProductId, 3, 15));

        // Initial stock was 10, reserved 2 + 3 = 5 -> current stock is 5
        Product productAfterReserves = productRepository.findById(testProductId).orElseThrow();
        assertThat(productAfterReserves.getStockQuantity()).isEqualTo(5);

        // Backdate both reservations
        ProductReservation r1 = reservationRepository.findByReservationId(resId1).orElseThrow();
        r1.setExpiresAt(LocalDateTime.now().minusMinutes(10));
        reservationRepository.save(r1);

        ProductReservation r2 = reservationRepository.findByReservationId(resId2).orElseThrow();
        r2.setExpiresAt(LocalDateTime.now().minusMinutes(10));
        reservationRepository.saveAndFlush(r2);

        // Make incrementStock fail ONLY for quantity = 2 (res1), but succeed for quantity = 3 (res2)
        doThrow(new RuntimeException("Simulated failure on Res 1"))
                .when(productRepository).incrementStock(eq(testProductId), eq(2));

        // Run sweeper
        int releasedCount = inventoryService.releaseExpiredReservations();

        // Exactly 1 reservation (res2) was released; res1 failed and rolled back
        assertThat(releasedCount).isEqualTo(1);

        // Res 1 rolled back and remains RESERVED
        ProductReservation r1After = reservationRepository.findByReservationId(resId1).orElseThrow();
        assertThat(r1After.getStatus()).isEqualTo(ReservationStatus.RESERVED);

        // Res 2 committed and is RELEASED
        ProductReservation r2After = reservationRepository.findByReservationId(resId2).orElseThrow();
        assertThat(r2After.getStatus()).isEqualTo(ReservationStatus.RELEASED);

        // Final stock = 5 + 3 (from res2) = 8
        Product finalProduct = productRepository.findById(testProductId).orElseThrow();
        assertThat(finalProduct.getStockQuantity()).isEqualTo(8);
    }
}
