package com.shopverse.aiservice.service;

import com.shopverse.aiservice.config.AiBudgetProperties;
import com.shopverse.aiservice.exception.AiQuotaExceededException;
import com.shopverse.aiservice.repository.TokenUsageRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AiBudgetServiceTest {

    @Mock
    private TokenUsageRepository tokenUsageRepository;

    private AiBudgetProperties budgetProperties;
    private AiBudgetService budgetService;

    @BeforeEach
    void setUp() {
        budgetProperties = new AiBudgetProperties();
        budgetProperties.setEnabled(true);
        budgetProperties.setCustomerDailyTokenLimit(5000L);
        budgetProperties.setAdminDailyTokenLimit(20000L);
        budgetProperties.setEstimatedTurnTokens(1000);
        budgetService = new AiBudgetService(budgetProperties, tokenUsageRepository);
    }

    @Test
    @DisplayName("Disabled budget enforcement allows unrestricted quota reservation")
    void testDisabledBudgetAllowsUnrestricted() {
        budgetProperties.setEnabled(false);

        var reservation = budgetService.checkAndReserveQuota("user-1", "CUSTOMER");

        assertThat(reservation.active()).isFalse();
        assertThat(reservation.userId()).isEqualTo("user-1");
    }

    @Test
    @DisplayName("Allows quota reservation when current usage is well below configured daily limit")
    void testAllowsQuotaWithinLimit() {
        when(tokenUsageRepository.sumTotalTokensByUserIdSince(eq("user-1"), any(Instant.class))).thenReturn(2000L);

        var reservation = budgetService.checkAndReserveQuota("user-1", "CUSTOMER");

        assertThat(reservation.active()).isTrue();
        assertThat(reservation.reservedTokens()).isEqualTo(1000);
    }

    @Test
    @DisplayName("Rejects reservation when user daily token limit would be exceeded")
    void testRejectsWhenUserTokenLimitExceeded() {
        // Limit is 5000, current DB is 4500. Attempting to reserve 1000 would result in 5500 > 5000
        when(tokenUsageRepository.sumTotalTokensByUserIdSince(eq("user-1"), any(Instant.class))).thenReturn(4500L);

        assertThatThrownBy(() -> budgetService.checkAndReserveQuota("user-1", "CUSTOMER"))
                .isInstanceOf(AiQuotaExceededException.class)
                .hasMessageContaining("Daily AI token quota exceeded")
                .matches(ex -> "USER_TOKEN_QUOTA_EXCEEDED".equals(((AiQuotaExceededException) ex).getQuotaType()));
    }

    @Test
    @DisplayName("Separate customer and admin limits: customer is rejected while admin is permitted under higher quota")
    void testSeparateCustomerAndAdminLimits() {
        when(tokenUsageRepository.sumTotalTokensByUserIdSince(eq("user-admin"), any(Instant.class))).thenReturn(15000L);

        // Under CUSTOMER quota (5000), 15000 + 1000 > 5000 -> fails
        assertThatThrownBy(() -> budgetService.checkAndReserveQuota("user-admin", "CUSTOMER"))
                .isInstanceOf(AiQuotaExceededException.class);

        // Under ADMIN_OPS quota (20000), 15000 + 1000 <= 20000 -> succeeds
        var adminReservation = budgetService.checkAndReserveQuota("user-admin", "ADMIN_OPS");
        assertThat(adminReservation.active()).isTrue();
    }

    @Test
    @DisplayName("Rejects reservation when user daily cost limit is reached")
    void testRejectsWhenUserCostLimitReached() {
        budgetProperties.setCustomerDailyCostLimit(new BigDecimal("2.00"));
        when(tokenUsageRepository.sumCostByUserIdSince(eq("user-1"), any(Instant.class)))
                .thenReturn(new BigDecimal("2.50"));

        assertThatThrownBy(() -> budgetService.checkAndReserveQuota("user-1", "CUSTOMER"))
                .isInstanceOf(AiQuotaExceededException.class)
                .hasMessageContaining("Daily AI usage cost limit exceeded")
                .matches(ex -> "USER_COST_QUOTA_EXCEEDED".equals(((AiQuotaExceededException) ex).getQuotaType()));
    }

    @Test
    @DisplayName("Rejects reservation when global daily platform cost budget is reached")
    void testRejectsWhenGlobalCostBudgetReached() {
        budgetProperties.setGlobalDailyCostBudget(new BigDecimal("100.00"));
        when(tokenUsageRepository.sumGlobalCostSince(any(Instant.class)))
                .thenReturn(new BigDecimal("105.00"));

        assertThatThrownBy(() -> budgetService.checkAndReserveQuota("user-1", "CUSTOMER"))
                .isInstanceOf(AiQuotaExceededException.class)
                .hasMessageContaining("ShopVerse AI is temporarily unavailable")
                .matches(ex -> "GLOBAL_COST_BUDGET_EXCEEDED".equals(((AiQuotaExceededException) ex).getQuotaType()));
    }

    @Test
    @DisplayName("Releasing quota reservation decrements active reservation counter")
    void testReleaseQuotaReservation() {
        when(tokenUsageRepository.sumTotalTokensByUserIdSince(eq("user-1"), any(Instant.class))).thenReturn(3500L);

        // First reservation: 3500 + 1000 = 4500 (allowed)
        var res1 = budgetService.checkAndReserveQuota("user-1", "CUSTOMER");
        assertThat(res1.active()).isTrue();

        // Second reservation without release: 3500 + 1000 (res1) + 1000 = 5500 > 5000 (rejected)
        assertThatThrownBy(() -> budgetService.checkAndReserveQuota("user-1", "CUSTOMER"))
                .isInstanceOf(AiQuotaExceededException.class);

        // Release first reservation
        budgetService.releaseQuotaReservation(res1);

        // Now a new reservation succeeds: 3500 + 1000 = 4500 <= 5000
        var res2 = budgetService.checkAndReserveQuota("user-1", "CUSTOMER");
        assertThat(res2.active()).isTrue();
    }

    @Test
    @DisplayName("Concurrent reservations cannot exceed configured limit through race conditions")
    void testConcurrentReservationsCannotOverrun() throws InterruptedException {
        // Limit is 5000, DB is 0, each turn reserves 1000. Exactly 5 threads should succeed, 5 should fail.
        when(tokenUsageRepository.sumTotalTokensByUserIdSince(eq("concurrent-user"), any(Instant.class))).thenReturn(0L);

        int threadCount = 10;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch startGate = new CountDownLatch(1);
        CountDownLatch endGate = new CountDownLatch(threadCount);

        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger rejectionCount = new AtomicInteger(0);

        for (int i = 0; i < threadCount; i++) {
            executor.submit(() -> {
                try {
                    startGate.await();
                    budgetService.checkAndReserveQuota("concurrent-user", "CUSTOMER");
                    successCount.incrementAndGet();
                } catch (AiQuotaExceededException e) {
                    rejectionCount.incrementAndGet();
                } catch (Exception e) {
                    // unexpected
                } finally {
                    endGate.countDown();
                }
                return null;
            });
        }

        startGate.countDown();
        boolean finished = endGate.await(5, java.util.concurrent.TimeUnit.SECONDS);
        executor.shutdown();

        assertThat(finished).isTrue();
        assertThat(successCount.get()).isEqualTo(5);
        assertThat(rejectionCount.get()).isEqualTo(5);
    }
}
