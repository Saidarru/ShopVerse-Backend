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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InventoryServiceTest {

    @Mock
    private ProductRepository productRepository;

    @Mock
    private ProductReservationRepository reservationRepository;

    private InventoryServiceImpl inventoryService;

    @BeforeEach
    void setUp() {
        InventoryPersistenceService persistenceService = new InventoryPersistenceService(reservationRepository, productRepository);
        inventoryService = new InventoryServiceImpl(productRepository, reservationRepository, persistenceService, 15);
    }

    private Product createSampleProduct(Long id, int stock, ProductStatus status) {
        return new Product(
                id,
                "Test Product",
                "Description",
                "SKU-100",
                new BigDecimal("99.99"),
                stock,
                "Electronics",
                status,
                "admin",
                LocalDateTime.now(),
                LocalDateTime.now()
        );
    }

    @Test
    @DisplayName("reserve: successfully decrements stock and creates reservation")
    void testReserveSuccess() {
        Product product = createSampleProduct(1L, 10, ProductStatus.ACTIVE);
        ReservationRequest request = new ReservationRequest("RES-1", "ORD-1", 1L, 2, 15);

        when(reservationRepository.findByReservationId("RES-1")).thenReturn(Optional.empty());
        when(productRepository.findById(1L)).thenReturn(Optional.of(product));
        when(productRepository.decrementStockIfAvailable(1L, 2)).thenReturn(1);
        when(reservationRepository.save(any(ProductReservation.class))).thenAnswer(i -> i.getArgument(0));

        ReservationResponse response = inventoryService.reserve(request);

        assertThat(response).isNotNull();
        assertThat(response.reservationId()).isEqualTo("RES-1");
        assertThat(response.quantity()).isEqualTo(2);
        assertThat(response.status()).isEqualTo(ReservationStatus.RESERVED);
        assertThat(response.unitPrice()).isEqualTo(new BigDecimal("99.99"));
        verify(productRepository).decrementStockIfAvailable(1L, 2);
        verify(reservationRepository).save(any(ProductReservation.class));
    }

    @Test
    @DisplayName("reserve: throws 404 if product does not exist")
    void testReserveProductNotFound() {
        ReservationRequest request = new ReservationRequest("RES-1", "ORD-1", 999L, 2, 15);

        when(reservationRepository.findByReservationId("RES-1")).thenReturn(Optional.empty());
        when(productRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> inventoryService.reserve(request))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Product with ID 999 not found");
        verify(productRepository, never()).decrementStockIfAvailable(any(), any());
    }

    @Test
    @DisplayName("reserve: throws 400 if product is not ACTIVE")
    void testReserveProductInactive() {
        Product product = createSampleProduct(1L, 10, ProductStatus.INACTIVE);
        ReservationRequest request = new ReservationRequest("RES-1", "ORD-1", 1L, 2, 15);

        when(reservationRepository.findByReservationId("RES-1")).thenReturn(Optional.empty());
        when(productRepository.findById(1L)).thenReturn(Optional.of(product));

        assertThatThrownBy(() -> inventoryService.reserve(request))
                .isInstanceOf(InvalidProductOperationException.class)
                .hasMessageContaining("is not active");
        verify(productRepository, never()).decrementStockIfAvailable(any(), any());
    }

    @Test
    @DisplayName("reserve: throws 409 if stock is insufficient")
    void testReserveInsufficientStock() {
        Product product = createSampleProduct(1L, 1, ProductStatus.ACTIVE);
        ReservationRequest request = new ReservationRequest("RES-1", "ORD-1", 1L, 5, 15);

        when(reservationRepository.findByReservationId("RES-1")).thenReturn(Optional.empty());
        when(productRepository.findById(1L)).thenReturn(Optional.of(product));
        when(productRepository.decrementStockIfAvailable(1L, 5)).thenReturn(0);

        assertThatThrownBy(() -> inventoryService.reserve(request))
                .isInstanceOf(InsufficientStockException.class)
                .hasMessageContaining("Insufficient stock");
        verify(reservationRepository, never()).save(any());
    }

    @Test
    @DisplayName("reserve: duplicate request with same key returns existing reservation without re-decrementing")
    void testReserveDuplicateIdempotent() {
        Product product = createSampleProduct(1L, 10, ProductStatus.ACTIVE);
        ProductReservation existing = ProductReservation.create("RES-1", "ORD-1", product, 2,
                new BigDecimal("99.99"), "Test Product", "SKU-100", LocalDateTime.now().plusMinutes(15));
        ReservationRequest request = new ReservationRequest("RES-1", "ORD-1", 1L, 2, 15);

        when(reservationRepository.findByReservationId("RES-1")).thenReturn(Optional.of(existing));

        ReservationResponse response = inventoryService.reserve(request);

        assertThat(response.reservationId()).isEqualTo("RES-1");
        verify(productRepository, never()).decrementStockIfAvailable(any(), any());
        verify(reservationRepository, never()).save(any());
    }

    @Test
    @DisplayName("reserve: conflicting key reuse for different order/product throws 400")
    void testReserveConflictingKeyReuse() {
        Product product = createSampleProduct(1L, 10, ProductStatus.ACTIVE);
        ProductReservation existing = ProductReservation.create("RES-1", "ORD-1", product, 2,
                new BigDecimal("99.99"), "Test Product", "SKU-100", LocalDateTime.now().plusMinutes(15));
        ReservationRequest request = new ReservationRequest("RES-1", "ORD-DIFFERENT", 1L, 2, 15);

        when(reservationRepository.findByReservationId("RES-1")).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> inventoryService.reserve(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("already exists for a different order or product");
    }

    @Test
    @DisplayName("confirm: successfully confirms active reservation")
    void testConfirmSuccess() {
        Product product = createSampleProduct(1L, 10, ProductStatus.ACTIVE);
        ProductReservation reservation = ProductReservation.create("RES-1", "ORD-1", product, 2,
                new BigDecimal("99.99"), "Test Product", "SKU-100", LocalDateTime.now().plusMinutes(15));

        when(reservationRepository.findByReservationId("RES-1")).thenReturn(Optional.of(reservation));
        when(reservationRepository.transitionToConfirmed(any(), any(), any(), any())).thenReturn(1);

        ReservationResponse response = inventoryService.confirm("RES-1");

        assertThat(response.status()).isEqualTo(ReservationStatus.CONFIRMED);
        assertThat(response.confirmedAt()).isNotNull();
    }

    @Test
    @DisplayName("confirm: repeated confirmation is idempotent")
    void testConfirmRepeatedIdempotent() {
        Product product = createSampleProduct(1L, 10, ProductStatus.ACTIVE);
        ProductReservation reservation = ProductReservation.create("RES-1", "ORD-1", product, 2,
                new BigDecimal("99.99"), "Test Product", "SKU-100", LocalDateTime.now().plusMinutes(15));
        reservation.confirm();

        when(reservationRepository.findByReservationId("RES-1")).thenReturn(Optional.of(reservation));

        ReservationResponse response = inventoryService.confirm("RES-1");

        assertThat(response.status()).isEqualTo(ReservationStatus.CONFIRMED);
        verify(reservationRepository, never()).save(any());
    }

    @Test
    @DisplayName("confirm: throws 409 if reservation was already released")
    void testConfirmAfterReleaseFails() {
        Product product = createSampleProduct(1L, 10, ProductStatus.ACTIVE);
        ProductReservation reservation = ProductReservation.create("RES-1", "ORD-1", product, 2,
                new BigDecimal("99.99"), "Test Product", "SKU-100", LocalDateTime.now().plusMinutes(15));
        reservation.release("CANCELLED");

        when(reservationRepository.findByReservationId("RES-1")).thenReturn(Optional.of(reservation));

        assertThatThrownBy(() -> inventoryService.confirm("RES-1"))
                .isInstanceOf(InvalidReservationStateException.class)
                .hasMessageContaining("already been released");
    }

    @Test
    @DisplayName("release: increments stock and marks reservation RELEASED")
    void testReleaseSuccess() {
        Product product = createSampleProduct(1L, 10, ProductStatus.ACTIVE);
        ProductReservation reservation = ProductReservation.create("RES-1", "ORD-1", product, 2,
                new BigDecimal("99.99"), "Test Product", "SKU-100", LocalDateTime.now().plusMinutes(15));

        when(reservationRepository.findByReservationId("RES-1")).thenReturn(Optional.of(reservation));
        when(reservationRepository.transitionToReleased(any(), any(), any(), any(), any())).thenReturn(1);

        ReservationResponse response = inventoryService.release("RES-1", new ReservationReleaseRequest("ORDER_CANCELLED"));

        assertThat(response.status()).isEqualTo(ReservationStatus.RELEASED);
        verify(productRepository).incrementStock(1L, 2);
    }

    @Test
    @DisplayName("release: successfully releases CONFIRMED reservation and restores stock on order cancellation")
    void testReleaseConfirmedReservationRestoresStock() {
        Product product = createSampleProduct(1L, 10, ProductStatus.ACTIVE);
        ProductReservation reservation = ProductReservation.create("RES-CONFIRMED", "ORD-100", product, 2,
                new BigDecimal("99.99"), "Test Product", "SKU-100", LocalDateTime.now().plusMinutes(15));
        reservation.confirm();
        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.CONFIRMED);

        when(reservationRepository.findByReservationId("RES-CONFIRMED")).thenReturn(Optional.of(reservation));
        when(reservationRepository.transitionToReleased(
                eq("RES-CONFIRMED"),
                eq(ReservationStatus.RELEASED),
                eq(List.of(ReservationStatus.RESERVED, ReservationStatus.CONFIRMED)),
                any(),
                eq("ORDER_CANCELLED"))).thenReturn(1);

        ReservationResponse response = inventoryService.release("RES-CONFIRMED", new ReservationReleaseRequest("ORDER_CANCELLED"));

        assertThat(response.status()).isEqualTo(ReservationStatus.RELEASED);
        verify(productRepository).incrementStock(1L, 2);
    }

    @Test
    @DisplayName("release: repeated release is idempotent and NEVER increments stock twice")
    void testReleaseRepeatedNeverDoubleRestores() {
        Product product = createSampleProduct(1L, 10, ProductStatus.ACTIVE);
        ProductReservation reservation = ProductReservation.create("RES-1", "ORD-1", product, 2,
                new BigDecimal("99.99"), "Test Product", "SKU-100", LocalDateTime.now().plusMinutes(15));
        reservation.release("FIRST_RELEASE");

        when(reservationRepository.findByReservationId("RES-1")).thenReturn(Optional.of(reservation));

        ReservationResponse response = inventoryService.release("RES-1", new ReservationReleaseRequest("SECOND_RELEASE"));

        assertThat(response.status()).isEqualTo(ReservationStatus.RELEASED);
        verify(productRepository, never()).incrementStock(any(), any());
        verify(reservationRepository, never()).save(any());
    }

    @Test
    @DisplayName("releaseExpiredReservations: releases only RESERVED status and restores stock once")
    void testReleaseExpiredReservationsSuccess() {
        Product product = createSampleProduct(1L, 10, ProductStatus.ACTIVE);
        ProductReservation expiredRes = ProductReservation.create("RES-EXPIRED", "ORD-1", product, 2,
                new BigDecimal("99.99"), "Test Product", "SKU-100", LocalDateTime.now().minusMinutes(5));

        when(reservationRepository.findExpiredReservations(eq(ReservationStatus.RESERVED), any()))
                .thenReturn(List.of(expiredRes));
        when(reservationRepository.transitionToReleased(eq("RES-EXPIRED"), eq(ReservationStatus.RELEASED), eq(List.of(ReservationStatus.RESERVED)), any(), eq("EXPIRED_TTL")))
                .thenReturn(1);

        int released = inventoryService.releaseExpiredReservations();

        assertThat(released).isEqualTo(1);
        verify(reservationRepository).transitionToReleased(eq("RES-EXPIRED"), eq(ReservationStatus.RELEASED), eq(List.of(ReservationStatus.RESERVED)), any(), eq("EXPIRED_TTL"));
        verify(productRepository).incrementStock(1L, 2);
    }

    @Test
    @DisplayName("releaseExpiredReservations: skips stock increment if reservation was transitioned concurrently")
    void testReleaseExpiredReservations_SkipsWhenAlreadyTransitionedConcurrently() {
        Product product = createSampleProduct(1L, 10, ProductStatus.ACTIVE);
        ProductReservation expiredRes = ProductReservation.create("RES-RACE", "ORD-1", product, 2,
                new BigDecimal("99.99"), "Test Product", "SKU-100", LocalDateTime.now().minusMinutes(5));

        when(reservationRepository.findExpiredReservations(eq(ReservationStatus.RESERVED), any()))
                .thenReturn(List.of(expiredRes));
        // transitionToReleased returns 0 because another thread already released or confirmed it
        when(reservationRepository.transitionToReleased(eq("RES-RACE"), eq(ReservationStatus.RELEASED), eq(List.of(ReservationStatus.RESERVED)), any(), eq("EXPIRED_TTL")))
                .thenReturn(0);

        int released = inventoryService.releaseExpiredReservations();

        assertThat(released).isEqualTo(0);
        verify(productRepository, never()).incrementStock(any(), any());
    }

    @Test
    @DisplayName("releaseExpiredReservations: returns 0 when no expired reservations exist")
    void testReleaseExpiredReservations_EmptyListReturnsZero() {
        when(reservationRepository.findExpiredReservations(eq(ReservationStatus.RESERVED), any()))
                .thenReturn(List.of());

        int released = inventoryService.releaseExpiredReservations();

        assertThat(released).isEqualTo(0);
        verify(reservationRepository, never()).transitionToReleased(any(), any(), any(), any(), any());
        verify(productRepository, never()).incrementStock(any(), any());
    }

    @Test
    @DisplayName("release: missing product marks reservation RELEASED safely without failing")
    void testReleaseWhenProductMissingCompletesWithoutException() {
        Product product = createSampleProduct(77L, 5, ProductStatus.ACTIVE);
        ProductReservation reservation = ProductReservation.create("RES-MISSING-PROD", "ORD-77", product, 2,
                new BigDecimal("49.99"), "Discontinued Item", "SKU-77", LocalDateTime.now().plusMinutes(15));

        when(reservationRepository.findByReservationId("RES-MISSING-PROD")).thenReturn(Optional.of(reservation));
        when(reservationRepository.transitionToReleased(any(), any(), any(), any(), any())).thenReturn(1);
        when(productRepository.incrementStock(77L, 2)).thenReturn(0);
        when(productRepository.existsById(77L)).thenReturn(false);

        ReservationResponse response = inventoryService.release("RES-MISSING-PROD", new ReservationReleaseRequest("COMPENSATION"));

        assertThat(response.status()).isEqualTo(ReservationStatus.RELEASED);
        assertThat(response.productId()).isEqualTo(77L);
    }

    @Test
    @DisplayName("release: existing product with zero increment rows throws IllegalStateException for rollback")
    void testReleaseWhenExistingProductZeroRowsThrowsForRollback() {
        Product product = createSampleProduct(78L, 5, ProductStatus.ACTIVE);
        ProductReservation reservation = ProductReservation.create("RES-ERR-PROD", "ORD-78", product, 2,
                new BigDecimal("49.99"), "Item", "SKU-78", LocalDateTime.now().plusMinutes(15));

        when(reservationRepository.findByReservationId("RES-ERR-PROD")).thenReturn(Optional.of(reservation));
        when(reservationRepository.transitionToReleased(any(), any(), any(), any(), any())).thenReturn(1);
        when(productRepository.incrementStock(78L, 2)).thenReturn(0);
        when(productRepository.existsById(78L)).thenReturn(true);

        assertThatThrownBy(() -> inventoryService.release("RES-ERR-PROD", new ReservationReleaseRequest("COMPENSATION")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("existing productId=78");
    }
}

