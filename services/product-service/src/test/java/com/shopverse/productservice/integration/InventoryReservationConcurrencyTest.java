package com.shopverse.productservice.integration;

import com.shopverse.productservice.dto.ReservationReleaseRequest;
import com.shopverse.productservice.dto.ReservationRequest;
import com.shopverse.productservice.dto.ReservationResponse;
import com.shopverse.productservice.entity.Product;
import com.shopverse.productservice.entity.ProductReservation;
import com.shopverse.productservice.entity.ProductStatus;
import com.shopverse.productservice.entity.ReservationStatus;
import com.shopverse.productservice.exception.InsufficientStockException;
import com.shopverse.productservice.exception.InvalidReservationStateException;
import com.shopverse.productservice.repository.ProductRepository;
import com.shopverse.productservice.repository.ProductReservationRepository;
import com.shopverse.productservice.service.InventoryService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class InventoryReservationConcurrencyTest {

    @Autowired
    private InventoryService inventoryService;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private ProductReservationRepository reservationRepository;

    private Long testProductId;

    @BeforeEach
    void setUp() {
        reservationRepository.deleteAll();
        productRepository.deleteAll();

        Product product = Product.createNew(
                "Limited Edition Smartphone",
                "Only 1 in stock for concurrency test",
                "SKU-LIMITED-1",
                new BigDecimal("999.99"),
                1,
                "Smartphones",
                "test-admin"
        );
        Product saved = productRepository.save(product);
        testProductId = saved.getId();
    }

    @AfterEach
    void tearDown() {
        reservationRepository.deleteAll();
        productRepository.deleteAll();
    }

    @Test
    @DisplayName("Critical Concurrency Acceptance Test: Two simultaneous reservation requests for stock = 1 -> Exactly 1 succeeds, 1 fails with 409, final stock is 0")
    void testConcurrentReservationsForFinalUnit() throws Exception {
        int threads = 2;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch readyLatch = new CountDownLatch(threads);
        CountDownLatch startLatch = new CountDownLatch(1);

        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger conflictCount = new AtomicInteger(0);

        Runnable task1 = () -> {
            readyLatch.countDown();
            try {
                startLatch.await();
                ReservationRequest req = new ReservationRequest("RES-RACE-1", "ORD-RACE-1", testProductId, 1, 15);
                ReservationResponse res = inventoryService.reserve(req);
                if (res != null && res.status() == ReservationStatus.RESERVED) {
                    successCount.incrementAndGet();
                }
            } catch (InsufficientStockException ex) {
                conflictCount.incrementAndGet();
            } catch (Exception ex) {
                // Unexpected error
            }
        };

        Runnable task2 = () -> {
            readyLatch.countDown();
            try {
                startLatch.await();
                ReservationRequest req = new ReservationRequest("RES-RACE-2", "ORD-RACE-2", testProductId, 1, 15);
                ReservationResponse res = inventoryService.reserve(req);
                if (res != null && res.status() == ReservationStatus.RESERVED) {
                    successCount.incrementAndGet();
                }
            } catch (InsufficientStockException ex) {
                conflictCount.incrementAndGet();
            } catch (Exception ex) {
                // Unexpected error
            }
        };

        Future<?> f1 = executor.submit(task1);
        Future<?> f2 = executor.submit(task2);

        // Wait until both threads are primed and waiting on startLatch
        boolean ready = readyLatch.await(5, TimeUnit.SECONDS);
        assertThat(ready).isTrue();

        // Release both threads simultaneously
        startLatch.countDown();

        f1.get(10, TimeUnit.SECONDS);
        f2.get(10, TimeUnit.SECONDS);
        executor.shutdown();

        // Assert exactly one winner and one conflict
        assertThat(successCount.get()).isEqualTo(1);
        assertThat(conflictCount.get()).isEqualTo(1);

        // Verify database state: stock must be EXACTLY zero (never negative)
        Product finalProduct = productRepository.findById(testProductId).orElseThrow();
        assertThat(finalProduct.getStockQuantity()).isEqualTo(0);

        // Verify reservation records: exactly one valid reservation
        List<ProductReservation> reservations = reservationRepository.findAll();
        assertThat(reservations).hasSize(1);
        assertThat(reservations.get(0).getStatus()).isEqualTo(ReservationStatus.RESERVED);
        assertThat(reservations.get(0).getQuantity()).isEqualTo(1);
    }

    @Test
    @DisplayName("Idempotency: Repeated release call NEVER increments stock twice")
    void testRepeatedReleaseNeverDoubleRestores() {
        // Reserve the single unit
        ReservationRequest req = new ReservationRequest("RES-DOUBLE-REL", "ORD-1", testProductId, 1, 15);
        ReservationResponse reserved = inventoryService.reserve(req);
        assertThat(reserved.status()).isEqualTo(ReservationStatus.RESERVED);

        Product stockAfterReserve = productRepository.findById(testProductId).orElseThrow();
        assertThat(stockAfterReserve.getStockQuantity()).isEqualTo(0);

        // First release: stock goes back to 1
        ReservationResponse release1 = inventoryService.release("RES-DOUBLE-REL", new ReservationReleaseRequest("CANCEL_1"));
        assertThat(release1.status()).isEqualTo(ReservationStatus.RELEASED);

        Product stockAfterRelease1 = productRepository.findById(testProductId).orElseThrow();
        assertThat(stockAfterRelease1.getStockQuantity()).isEqualTo(1);

        // Second release: must be idempotent, stock remains 1
        ReservationResponse release2 = inventoryService.release("RES-DOUBLE-REL", new ReservationReleaseRequest("CANCEL_2"));
        assertThat(release2.status()).isEqualTo(ReservationStatus.RELEASED);

        Product stockAfterRelease2 = productRepository.findById(testProductId).orElseThrow();
        assertThat(stockAfterRelease2.getStockQuantity()).isEqualTo(1);
    }

    @Test
    @DisplayName("State Enforcement: Confirming a released reservation throws 409 Conflict")
    void testConfirmAfterReleaseFails() {
        ReservationRequest req = new ReservationRequest("RES-CONF-AFTER-REL", "ORD-1", testProductId, 1, 15);
        inventoryService.reserve(req);
        inventoryService.release("RES-CONF-AFTER-REL", new ReservationReleaseRequest("USER_CANCELLED"));

        assertThatThrownBy(() -> inventoryService.confirm("RES-CONF-AFTER-REL"))
                .isInstanceOf(InvalidReservationStateException.class)
                .hasMessageContaining("already been released");
    }

    @Test
    @DisplayName("Idempotency: Repeated confirm call is an idempotent no-op")
    void testRepeatedConfirmIsIdempotent() {
        ReservationRequest req = new ReservationRequest("RES-DOUBLE-CONF", "ORD-1", testProductId, 1, 15);
        inventoryService.reserve(req);

        ReservationResponse conf1 = inventoryService.confirm("RES-DOUBLE-CONF");
        assertThat(conf1.status()).isEqualTo(ReservationStatus.CONFIRMED);

        ReservationResponse conf2 = inventoryService.confirm("RES-DOUBLE-CONF");
        assertThat(conf2.status()).isEqualTo(ReservationStatus.CONFIRMED);

        Product product = productRepository.findById(testProductId).orElseThrow();
        assertThat(product.getStockQuantity()).isEqualTo(0);
    }

    @Test
    @DisplayName("Concurrency: Stock = 10, 20 simultaneous checkout attempts -> Exactly 10 succeed, 10 fail with 409, final stock is 0 (never negative)")
    void testConcurrentReservations_Stock10_20Attempts_NeverNegative() throws Exception {
        // Create product with stock = 10
        Product product = Product.createNew(
                "Popular Headphones",
                "10 in stock",
                "SKU-HEADPHONE-10",
                new BigDecimal("199.99"),
                10,
                "Electronics",
                "admin"
        );
        Product saved = productRepository.save(product);
        Long productId = saved.getId();

        int threads = 20;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch readyLatch = new CountDownLatch(threads);
        CountDownLatch startLatch = new CountDownLatch(1);

        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger conflictCount = new AtomicInteger(0);

        for (int i = 0; i < threads; i++) {
            final int index = i;
            executor.submit(() -> {
                readyLatch.countDown();
                try {
                    startLatch.await();
                    ReservationRequest req = new ReservationRequest(
                            "RES-RACE-20-" + index,
                            "ORD-20-" + index,
                            productId,
                            1,
                            15
                    );
                    ReservationResponse res = inventoryService.reserve(req);
                    if (res != null && res.status() == ReservationStatus.RESERVED) {
                        successCount.incrementAndGet();
                    }
                } catch (InsufficientStockException ex) {
                    conflictCount.incrementAndGet();
                } catch (Exception ex) {
                    // unexpected
                }
            });
        }

        readyLatch.await(5, TimeUnit.SECONDS);
        startLatch.countDown();
        executor.shutdown();
        executor.awaitTermination(15, TimeUnit.SECONDS);

        assertThat(successCount.get()).isEqualTo(10);
        assertThat(conflictCount.get()).isEqualTo(10);

        Product finalProduct = productRepository.findById(productId).orElseThrow();
        assertThat(finalProduct.getStockQuantity()).isEqualTo(0);
    }

    @Test
    @DisplayName("Idempotency: Repeated reservation calls with identical idempotency key return existing reservation without double deduction")
    void testRepeatedReservation_SameIdempotencyKey_NeverDoubleDecrements() throws Exception {
        String key = "RES-IDEMPOTENT-REPEAT";
        ReservationRequest req = new ReservationRequest(key, "ORD-REPEAT", testProductId, 1, 15);

        // Submit first reservation
        ReservationResponse first = inventoryService.reserve(req);
        assertThat(first.status()).isEqualTo(ReservationStatus.RESERVED);

        // Submit concurrent identical requests
        int threads = 5;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch readyLatch = new CountDownLatch(threads);
        CountDownLatch startLatch = new CountDownLatch(1);
        AtomicInteger matchCount = new AtomicInteger(0);

        for (int i = 0; i < threads; i++) {
            executor.submit(() -> {
                readyLatch.countDown();
                try {
                    startLatch.await();
                    ReservationResponse res = inventoryService.reserve(req);
                    if (res.reservationId().equals(key) && res.status() == ReservationStatus.RESERVED) {
                        matchCount.incrementAndGet();
                    }
                } catch (Exception ignored) {
                }
            });
        }

        readyLatch.await(5, TimeUnit.SECONDS);
        startLatch.countDown();
        executor.shutdown();
        executor.awaitTermination(10, TimeUnit.SECONDS);

        assertThat(matchCount.get()).isEqualTo(5);

        // Stock was 1, decremented once -> MUST be 0, not negative
        Product finalProduct = productRepository.findById(testProductId).orElseThrow();
        assertThat(finalProduct.getStockQuantity()).isEqualTo(0);
    }

    @Test
    @DisplayName("Idempotency: Concurrent release calls for the same reservation restore stock EXACTLY once")
    void testConcurrentReleaseAttempts_RestoreStockExactlyOnce() throws Exception {
        // Product starts with stock = 1, reserve it
        String resId = "RES-CONCURRENT-REL";
        inventoryService.reserve(new ReservationRequest(resId, "ORD-CONC-REL", testProductId, 1, 15));

        Product stockAfterReserve = productRepository.findById(testProductId).orElseThrow();
        assertThat(stockAfterReserve.getStockQuantity()).isEqualTo(0);

        int threads = 10;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch readyLatch = new CountDownLatch(threads);
        CountDownLatch startLatch = new CountDownLatch(1);
        AtomicInteger successCount = new AtomicInteger(0);

        for (int i = 0; i < threads; i++) {
            final int index = i;
            executor.submit(() -> {
                readyLatch.countDown();
                try {
                    startLatch.await();
                    ReservationResponse res = inventoryService.release(resId, new ReservationReleaseRequest("REASON_" + index));
                    if (res.status() == ReservationStatus.RELEASED) {
                        successCount.incrementAndGet();
                    }
                } catch (Exception ignored) {
                }
            });
        }

        readyLatch.await(5, TimeUnit.SECONDS);
        startLatch.countDown();
        executor.shutdown();
        executor.awaitTermination(10, TimeUnit.SECONDS);

        assertThat(successCount.get()).isEqualTo(10);

        // Crucial invariant: Stock must be restored EXACTLY once to 1 (never 2, 3, 10!)
        Product finalProduct = productRepository.findById(testProductId).orElseThrow();
        assertThat(finalProduct.getStockQuantity()).isEqualTo(1);
    }

    @Test
    @DisplayName("Invariants: Confirm and Release racing for the same reservation maintains consistent terminal state")
    void testRacingConfirmAndRelease_MaintainsConsistentState() throws Exception {
        // Product starts with stock = 1, reserve it -> stock is 0
        String resId = "RES-RACE-CONF-REL";
        inventoryService.reserve(new ReservationRequest(resId, "ORD-RACE", testProductId, 1, 15));

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch readyLatch = new CountDownLatch(2);
        CountDownLatch startLatch = new CountDownLatch(1);

        executor.submit(() -> {
            readyLatch.countDown();
            try {
                startLatch.await();
                inventoryService.confirm(resId);
            } catch (Exception ignored) {
            }
        });

        executor.submit(() -> {
            readyLatch.countDown();
            try {
                startLatch.await();
                inventoryService.release(resId, new ReservationReleaseRequest("CANCELLED"));
            } catch (Exception ignored) {
            }
        });

        readyLatch.await(5, TimeUnit.SECONDS);
        startLatch.countDown();
        executor.shutdown();
        executor.awaitTermination(10, TimeUnit.SECONDS);

        // Verification of invariant:
        ProductReservation res = reservationRepository.findByReservationId(resId).orElseThrow();
        Product product = productRepository.findById(testProductId).orElseThrow();

        if (res.getStatus() == ReservationStatus.RELEASED) {
            // Stock must be restored to 1
            assertThat(product.getStockQuantity()).isEqualTo(1);
        } else if (res.getStatus() == ReservationStatus.CONFIRMED) {
            // Stock remains consumed (0)
            assertThat(product.getStockQuantity()).isEqualTo(0);
        }
        assertThat(product.getStockQuantity()).isGreaterThanOrEqualTo(0);
    }

    @Test
    @DisplayName("Invariants: Concurrent manual release and expiry sweeper restore stock EXACTLY once")
    void testConcurrentManualReleaseAndExpirySweeper_RestoreStockExactlyOnce() throws Exception {
        // Product starts with stock = 1, reserve it -> stock is 0
        String resId = "RES-RACE-MAN-EXP";
        inventoryService.reserve(new ReservationRequest(resId, "ORD-RACE-EXP", testProductId, 1, 15));

        Product stockAfterReserve = productRepository.findById(testProductId).orElseThrow();
        assertThat(stockAfterReserve.getStockQuantity()).isEqualTo(0);

        // Manually backdate expiresAt so the sweeper considers it expired
        ProductReservation reservation = reservationRepository.findByReservationId(resId).orElseThrow();
        reservation.setExpiresAt(LocalDateTime.now().minusMinutes(10));
        reservationRepository.saveAndFlush(reservation);

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch readyLatch = new CountDownLatch(2);
        CountDownLatch startLatch = new CountDownLatch(1);

        executor.submit(() -> {
            readyLatch.countDown();
            try {
                startLatch.await();
                inventoryService.release(resId, new ReservationReleaseRequest("MANUAL_CANCEL"));
            } catch (Exception ignored) {
            }
        });

        executor.submit(() -> {
            readyLatch.countDown();
            try {
                startLatch.await();
                inventoryService.releaseExpiredReservations();
            } catch (Exception ignored) {
            }
        });

        readyLatch.await(5, TimeUnit.SECONDS);
        startLatch.countDown();
        executor.shutdown();
        executor.awaitTermination(10, TimeUnit.SECONDS);

        // Verification of invariant: stock restored to 1 (EXACTLY ONCE, NEVER 2!)
        Product finalProduct = productRepository.findById(testProductId).orElseThrow();
        assertThat(finalProduct.getStockQuantity()).isEqualTo(1);

        ProductReservation finalRes = reservationRepository.findByReservationId(resId).orElseThrow();
        assertThat(finalRes.getStatus()).isEqualTo(ReservationStatus.RELEASED);
    }

    @Test
    @DisplayName("Invariants: Expiry sweeper against CONFIRMED reservation never restores stock")
    void testExpirySweeperAgainstConfirmedReservation_NeverRestoresStock() {
        String resId = "RES-CONF-EXP";
        inventoryService.reserve(new ReservationRequest(resId, "ORD-CONF-EXP", testProductId, 1, 15));
        inventoryService.confirm(resId);

        Product stockAfterConfirm = productRepository.findById(testProductId).orElseThrow();
        assertThat(stockAfterConfirm.getStockQuantity()).isEqualTo(0);

        // Backdate expiresAt
        ProductReservation reservation = reservationRepository.findByReservationId(resId).orElseThrow();
        reservation.setExpiresAt(LocalDateTime.now().minusMinutes(10));
        reservationRepository.saveAndFlush(reservation);

        // Run sweeper
        int releasedCount = inventoryService.releaseExpiredReservations();

        assertThat(releasedCount).isEqualTo(0);

        // Stock MUST remain 0
        Product finalProduct = productRepository.findById(testProductId).orElseThrow();
        assertThat(finalProduct.getStockQuantity()).isEqualTo(0);

        ProductReservation finalRes = reservationRepository.findByReservationId(resId).orElseThrow();
        assertThat(finalRes.getStatus()).isEqualTo(ReservationStatus.CONFIRMED);
    }
}

