package com.shopverse.userservice.integration;

import com.shopverse.userservice.dto.AuthResponse;
import com.shopverse.userservice.dto.LoginRequest;
import com.shopverse.userservice.entity.RefreshToken;
import com.shopverse.userservice.entity.Role;
import com.shopverse.userservice.entity.User;
import com.shopverse.userservice.entity.UserStatus;
import com.shopverse.userservice.exception.InvalidTokenException;
import com.shopverse.userservice.repository.RefreshTokenRepository;
import com.shopverse.userservice.repository.UserRepository;
import com.shopverse.userservice.service.AuthService;
import com.shopverse.userservice.service.RefreshTokenPurgeWorker;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.Callable;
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
@TestPropertySource(properties = "app.auth.cleanup.enabled=true")
class AuthSessionHardeningIntegrationTest {

    @Autowired
    private AuthService authService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private RefreshTokenPurgeWorker purgeWorker;

    private User testUser;

    @BeforeEach
    void setUp() {
        refreshTokenRepository.deleteAll();
        userRepository.deleteAll();

        testUser = new User(
                null,
                "Concurrent Tester",
                "concurrent@shopverse.com",
                "+1-555-9999",
                passwordEncoder.encode("Password@123"),
                Role.USER,
                UserStatus.ACTIVE,
                "SYSTEM",
                LocalDateTime.now(),
                LocalDateTime.now()
        );
        testUser = userRepository.save(testUser);
    }

    @AfterEach
    void tearDown() {
        refreshTokenRepository.deleteAll();
        userRepository.deleteAll();
    }

    private String hashToken(String raw) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    @DisplayName("Parallel Refresh: 5 concurrent threads with same token result in exactly 1 rotation and 4 duplicate rejections without account lockout")
    void concurrentRefresh_SucceedsWithoutAccountLockout() throws Exception {
        // 1. Initial login to obtain valid refresh token
        AuthResponse loginResponse = authService.login(new LoginRequest("concurrent@shopverse.com", "Password@123"));
        String originalRefreshToken = loginResponse.refreshToken();

        // Also create a pre-existing second active session (e.g. mobile device) to verify it remains untouched
        RefreshToken mobileSession = new RefreshToken(
                null,
                testUser,
                hashToken("existing-mobile-session-token"),
                LocalDateTime.now().plusDays(5),
                false
        );
        refreshTokenRepository.save(mobileSession);

        int threadCount = 5;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch startGate = new CountDownLatch(1);
        CountDownLatch endGate = new CountDownLatch(threadCount);
        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger failureCount = new AtomicInteger(0);
        List<AuthResponse> responses = new ArrayList<>();

        List<Callable<AuthResponse>> tasks = new ArrayList<>();
        for (int i = 0; i < threadCount; i++) {
            tasks.add(() -> {
                startGate.await(5, TimeUnit.SECONDS);
                try {
                    AuthResponse res = authService.refreshToken(originalRefreshToken);
                    successCount.incrementAndGet();
                    return res;
                } catch (Exception e) {
                    failureCount.incrementAndGet();
                    throw e;
                } finally {
                    endGate.countDown();
                }
            });
        }

        List<Future<AuthResponse>> futures = new ArrayList<>();
        for (Callable<AuthResponse> task : tasks) {
            futures.add(executor.submit(task));
        }

        // Release all threads simultaneously
        startGate.countDown();
        boolean completed = endGate.await(10, TimeUnit.SECONDS);
        assertThat(completed).isTrue();
        executor.shutdown();

        for (Future<AuthResponse> future : futures) {
            try {
                responses.add(future.get());
            } catch (Exception ignored) {
            }
        }

        // Invariants:
        // 1. Exactly 1 thread successfully rotates the token!
        assertThat(successCount.get()).isEqualTo(1);
        // 2. The other 4 duplicate requests fail with InvalidTokenException!
        assertThat(failureCount.get()).isEqualTo(threadCount - 1);
        // 3. Exactly 1 new session pair was issued (no duplicate tokens minted)!
        assertThat(responses).hasSize(1);

        // 4. Crucial invariant: The user's unrelated mobile session AND the newly rotated session remain ACTIVE!
        List<RefreshToken> activeTokens = refreshTokenRepository.findAllByUserId(testUser.getId())
                .stream().filter(r -> !r.isRevoked()).toList();
        assertThat(activeTokens).hasSize(2);
    }

    @Test
    @DisplayName("Compromised Reuse Detection: Token rotated outside grace window triggers full account session revocation")
    void compromisedReuse_BeyondGraceWindow_RevokesAllSessions() {
        // Create an active token and a stale revoked token (revoked 10 seconds ago)
        String staleRawToken = "stale-compromised-token";
        RefreshToken staleToken = new RefreshToken(
                null,
                testUser,
                hashToken(staleRawToken),
                LocalDateTime.now().plusDays(5),
                true,
                LocalDateTime.now().minusSeconds(10),
                LocalDateTime.now().minusSeconds(10)
        );
        refreshTokenRepository.save(staleToken);

        // Also create a second active session (e.g. mobile device)
        RefreshToken activeSession = new RefreshToken(
                null,
                testUser,
                hashToken("active-mobile-session"),
                LocalDateTime.now().plusDays(5),
                false
        );
        refreshTokenRepository.save(activeSession);

        // Attempting to refresh with the stale token beyond 5s grace window triggers security alarm
        assertThatThrownBy(() -> authService.refreshToken(staleRawToken))
                .isInstanceOf(InvalidTokenException.class)
                .hasMessageContaining("already revoked. Potential token theft detected");

        // Verify that ALL sessions for the user were revoked
        List<RefreshToken> allSessions = refreshTokenRepository.findAllByUserId(testUser.getId());
        assertThat(allSessions).allMatch(RefreshToken::isRevoked);
    }

    @Test
    @DisplayName("Logout-All: Revokes all active sessions for authenticated user only; another user's sessions remain untouched")
    void logoutAll_RevokesAllUserSessions() {
        // Create a second independent user
        User otherUser = new User(
                null,
                "Other User",
                "other.user@shopverse.com",
                "+1-555-8888",
                passwordEncoder.encode("Password@123"),
                Role.USER,
                UserStatus.ACTIVE,
                "SYSTEM",
                LocalDateTime.now(),
                LocalDateTime.now()
        );
        otherUser = userRepository.save(otherUser);

        // Create 3 active sessions for testUser (laptop, phone, tablet)
        for (int i = 1; i <= 3; i++) {
            refreshTokenRepository.save(new RefreshToken(
                    null,
                    testUser,
                    hashToken("device-token-" + i),
                    LocalDateTime.now().plusDays(5),
                    false
            ));
        }

        // Create 2 active sessions for otherUser
        for (int i = 1; i <= 2; i++) {
            refreshTokenRepository.save(new RefreshToken(
                    null,
                    otherUser,
                    hashToken("other-user-token-" + i),
                    LocalDateTime.now().plusDays(5),
                    false
            ));
        }

        List<RefreshToken> initialSessions = refreshTokenRepository.findAllByUserId(testUser.getId());
        assertThat(initialSessions).hasSize(3).allMatch(r -> !r.isRevoked());

        List<RefreshToken> otherUserInitialSessions = refreshTokenRepository.findAllByUserId(otherUser.getId());
        assertThat(otherUserInitialSessions).hasSize(2).allMatch(r -> !r.isRevoked());

        // Call logoutAll for testUser only
        authService.logoutAll(testUser.getId());

        // All 3 sessions for testUser must now be revoked
        List<RefreshToken> updatedSessions = refreshTokenRepository.findAllByUserId(testUser.getId());
        assertThat(updatedSessions).hasSize(3).allMatch(RefreshToken::isRevoked);

        // Crucial isolation invariant: otherUser's sessions remain untouched and ACTIVE!
        List<RefreshToken> otherUserUpdatedSessions = refreshTokenRepository.findAllByUserId(otherUser.getId());
        assertThat(otherUserUpdatedSessions).hasSize(2).allMatch(r -> !r.isRevoked());
    }

    @Test
    @DisplayName("Purge Worker: Deletes tokens expired/revoked > 14 days while retaining recent records and active unexpired tokens")
    void purgeWorker_DeletesOldTokensAndRetainsRecent() {
        LocalDateTime now = LocalDateTime.now();

        // 1. Expired 20 days ago, never revoked (revoked = false) -> MUST BE PURGED
        RefreshToken oldExpiredNeverRevoked = new RefreshToken(
                null,
                testUser,
                hashToken("h2-expired-never-revoked"),
                now.minusDays(20),
                false,
                now.minusDays(25),
                now.minusDays(20)
        );
        refreshTokenRepository.save(oldExpiredNeverRevoked);

        // 2. Expired 20 days ago, revoked 2 days ago (revoked = true, updatedAt = now - 2d) -> MUST BE RETAINED
        RefreshToken oldExpiredRevokedRecently = new RefreshToken(
                null,
                testUser,
                hashToken("h2-expired-revoked-recently"),
                now.minusDays(20),
                true,
                now.minusDays(25),
                now.minusDays(2)
        );
        refreshTokenRepository.save(oldExpiredRevokedRecently);

        // 3. Expired 20 days ago, revoked 20 days ago (revoked = true, updatedAt = now - 20d) -> MUST BE PURGED
        RefreshToken oldExpiredRevokedLongAgo = new RefreshToken(
                null,
                testUser,
                hashToken("h2-expired-revoked-long-ago"),
                now.minusDays(20),
                true,
                now.minusDays(25),
                now.minusDays(20)
        );
        refreshTokenRepository.save(oldExpiredRevokedLongAgo);

        // 4. Original expiry still in the future, but revoked > 14 days ago (revoked = true, updatedAt = now - 20d) -> MUST BE PURGED
        RefreshToken futureExpiryRevokedLongAgo = new RefreshToken(
                null,
                testUser,
                hashToken("h2-future-expiry-revoked-long-ago"),
                now.plusDays(15),
                true,
                now.minusDays(25),
                now.minusDays(20)
        );
        refreshTokenRepository.save(futureExpiryRevokedLongAgo);

        // 5. Original expiry in the future, but revoked recently (revoked = true, updatedAt = now - 2d) -> MUST BE RETAINED
        RefreshToken futureExpiryRevokedRecently = new RefreshToken(
                null,
                testUser,
                hashToken("h2-future-expiry-revoked-recently"),
                now.plusDays(15),
                true,
                now.minusDays(5),
                now.minusDays(2)
        );
        refreshTokenRepository.save(futureExpiryRevokedRecently);

        // 6. Recently expired token (2 days ago, revoked = false) -> MUST BE RETAINED (within 14-day retention)
        RefreshToken recentlyExpired = new RefreshToken(
                null,
                testUser,
                hashToken("h2-recently-expired-token"),
                now.minusDays(2),
                false,
                now.minusDays(5),
                now.minusDays(2)
        );
        refreshTokenRepository.save(recentlyExpired);

        // 7. Active unexpired token (valid for 5 days) -> MUST BE RETAINED
        RefreshToken activeToken = new RefreshToken(
                null,
                testUser,
                hashToken("h2-active-unexpired-token"),
                now.plusDays(5),
                false,
                now.minusDays(1),
                now.minusDays(1)
        );
        refreshTokenRepository.save(activeToken);

        // Execute purge worker
        int deleted = purgeWorker.purgeExpiredAndRevokedTokens();
        assertThat(deleted).isEqualTo(3);

        List<RefreshToken> remaining = refreshTokenRepository.findAllByUserId(testUser.getId());
        assertThat(remaining).hasSize(4);
        assertThat(remaining.stream().map(RefreshToken::getTokenHash))
                .containsExactlyInAnyOrder(
                        hashToken("h2-expired-revoked-recently"),
                        hashToken("h2-future-expiry-revoked-recently"),
                        hashToken("h2-recently-expired-token"),
                        hashToken("h2-active-unexpired-token"));
    }
}

