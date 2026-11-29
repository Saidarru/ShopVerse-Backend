package com.shopverse.productservice.service;

import com.shopverse.productservice.entity.ReservationStatus;
import com.shopverse.productservice.repository.ProductRepository;
import com.shopverse.productservice.repository.ProductReservationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InventoryPersistenceServiceTest {

    @Mock
    private ProductReservationRepository reservationRepository;

    @Mock
    private ProductRepository productRepository;

    private InventoryPersistenceService persistenceService;

    @BeforeEach
    void setUp() {
        persistenceService = new InventoryPersistenceService(reservationRepository, productRepository);
    }

    @Test
    @DisplayName("releaseExpiredReservationAtomic: CAS success increments stock and returns true")
    void testReleaseExpiredReservationAtomic_Success() {
        LocalDateTime now = LocalDateTime.now();
        when(reservationRepository.transitionToReleased(eq("RES-1"), eq(ReservationStatus.RELEASED), eq(java.util.List.of(ReservationStatus.RESERVED)), eq(now), eq("EXPIRED_TTL")))
                .thenReturn(1);

        boolean result = persistenceService.releaseExpiredReservationAtomic("RES-1", 100L, 2, now);

        assertThat(result).isTrue();
        verify(productRepository).incrementStock(100L, 2);
    }

    @Test
    @DisplayName("releaseExpiredReservationAtomic: CAS race lost (0 rows) skips stock increment and returns false")
    void testReleaseExpiredReservationAtomic_RaceLost() {
        LocalDateTime now = LocalDateTime.now();
        when(reservationRepository.transitionToReleased(eq("RES-1"), eq(ReservationStatus.RELEASED), eq(java.util.List.of(ReservationStatus.RESERVED)), eq(now), eq("EXPIRED_TTL")))
                .thenReturn(0);

        boolean result = persistenceService.releaseExpiredReservationAtomic("RES-1", 100L, 2, now);

        assertThat(result).isFalse();
        verify(productRepository, never()).incrementStock(any(), any());
    }

    @Test
    @DisplayName("releaseExpiredReservationAtomic: stock increment failure propagates exception for transaction rollback")
    void testReleaseExpiredReservationAtomic_StockIncrementFails_PropagatesException() {
        LocalDateTime now = LocalDateTime.now();
        when(reservationRepository.transitionToReleased(eq("RES-1"), eq(ReservationStatus.RELEASED), eq(java.util.List.of(ReservationStatus.RESERVED)), eq(now), eq("EXPIRED_TTL")))
                .thenReturn(1);
        when(productRepository.incrementStock(100L, 2))
                .thenThrow(new RuntimeException("Simulated database failure during stock increment"));

        assertThatThrownBy(() -> persistenceService.releaseExpiredReservationAtomic("RES-1", 100L, 2, now))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("Simulated database failure during stock increment");

        verify(reservationRepository).transitionToReleased(eq("RES-1"), eq(ReservationStatus.RELEASED), eq(java.util.List.of(ReservationStatus.RESERVED)), eq(now), eq("EXPIRED_TTL"));
        verify(productRepository).incrementStock(100L, 2);
    }

    @Test
    @DisplayName("releaseExpiredReservationAtomic: zero restored rows for existing product throws IllegalStateException")
    void testReleaseExpiredReservationAtomic_ExistingProductZeroRowsThrows() {
        LocalDateTime now = LocalDateTime.now();
        when(reservationRepository.transitionToReleased(eq("RES-2"), eq(ReservationStatus.RELEASED), eq(java.util.List.of(ReservationStatus.RESERVED)), eq(now), eq("EXPIRED_TTL")))
                .thenReturn(1);
        when(productRepository.incrementStock(101L, 3)).thenReturn(0);
        when(productRepository.existsById(101L)).thenReturn(true);

        assertThatThrownBy(() -> persistenceService.releaseExpiredReservationAtomic("RES-2", 101L, 3, now))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("existing productId=101");
    }
}
