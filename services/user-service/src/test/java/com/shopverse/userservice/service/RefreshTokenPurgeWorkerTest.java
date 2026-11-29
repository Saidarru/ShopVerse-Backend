package com.shopverse.userservice.service;

import com.shopverse.userservice.repository.RefreshTokenRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RefreshTokenPurgeWorkerTest {

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    private RefreshTokenPurgeWorker worker;

    @BeforeEach
    void setUp() {
        worker = new RefreshTokenPurgeWorker(refreshTokenRepository, 14, 500);
    }

    @Test
    @DisplayName("purgeExpiredAndRevokedTokens: Bounded batches processed correctly with 14-day cutoff")
    void purgeExpiredAndRevokedTokens_ProcessesBatchesUntilComplete() {
        List<Long> batch1 = LongStream.rangeClosed(1, 500).boxed().toList();
        List<Long> batch2 = LongStream.rangeClosed(501, 550).boxed().toList();

        when(refreshTokenRepository.findExpiredOrRevokedIdsBefore(any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(batch1)
                .thenReturn(batch2);

        when(refreshTokenRepository.deleteByIds(batch1)).thenReturn(500);
        when(refreshTokenRepository.deleteByIds(batch2)).thenReturn(50);

        int purgedCount = worker.purgeExpiredAndRevokedTokens();

        assertThat(purgedCount).isEqualTo(550);

        ArgumentCaptor<LocalDateTime> cutoffCaptor = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(refreshTokenRepository, times(2)).findExpiredOrRevokedIdsBefore(cutoffCaptor.capture(), any(Pageable.class));

        LocalDateTime cutoff = cutoffCaptor.getValue();
        LocalDateTime now = LocalDateTime.now();

        assertThat(cutoff).isBefore(now);
        assertThat(java.time.Duration.between(cutoff, now).toDays()).isEqualTo(14);

        verify(refreshTokenRepository).deleteByIds(batch1);
        verify(refreshTokenRepository).deleteByIds(batch2);
    }

    @Test
    @DisplayName("purgeExpiredAndRevokedTokens: No eligible records returns 0 without delete query")
    void purgeExpiredAndRevokedTokens_NoRecords_ReturnsZero() {
        when(refreshTokenRepository.findExpiredOrRevokedIdsBefore(any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(Collections.emptyList());

        int purgedCount = worker.purgeExpiredAndRevokedTokens();

        assertThat(purgedCount).isZero();
        verify(refreshTokenRepository, times(0)).deleteByIds(any());
    }

    @Test
    @DisplayName("purgeExpiredAndRevokedTokens: Database failure is caught safely and does not break execution")
    void purgeExpiredAndRevokedTokens_DatabaseFailure_CaughtSafely() {
        doThrow(new RuntimeException("Database connection timeout"))
                .when(refreshTokenRepository)
                .findExpiredOrRevokedIdsBefore(any(LocalDateTime.class), any(Pageable.class));

        int purgedCount = worker.purgeExpiredAndRevokedTokens();

        assertThat(purgedCount).isZero();
    }
}

