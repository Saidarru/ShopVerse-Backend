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
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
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

/**
 * Real Microsoft SQL Server Concurrency and Hardening Integration Test Suite.
 *
 * Verifies Package 6.4 security invariants directly against live Microsoft SQL Server:
 * 1. 5 simultaneous refresh requests with same active token.
 * 2. Exactly 1 successful rotation.
 * 3. Duplicate requests do not receive newly minted sessions.
 * 4. Genuine replay triggers reuse detection: revokes ALL sessions of compromised user (including newly rotated and other devices); other users untouched.
 * 5. Unrelated sessions remain valid after legitimate concurrent duplicate within heuristic window.
 * 6. Logout-all revokes sessions belonging to one user only; other users untouched.
 * 7. Cleanup retention and bounded-batch behavior: retains recently expired and recently revoked records, deletes older than 14 days.
 * 8. Database failure does not leave inconsistent refresh-token state.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application-test.properties", properties = {
        "spring.datasource.url=${SHOPVERSE_DB_URL}",
        "spring.datasource.driver-class-name=com.microsoft.sqlserver.jdbc.SQLServerDriver",
        "spring.datasource.username=${SHOPVERSE_DB_USERNAME:}",
        "spring.datasource.password=${SHOPVERSE_DB_PASSWORD:}",
        "shopverse.auth.concurrent-duplicate-window-seconds=1",
        "app.auth.cleanup.enabled=true",
        "app.auth.cleanup.batch-size=500"
})
@EnabledIfEnvironmentVariable(named = "SHOPVERSE_DB_URL", matches = ".+",
        disabledReason = "Real SQL Server concurrency tests require SHOPVERSE_DB_URL environment variable to be configured")
class AuthSqlServerConcurrencyIntegrationTest {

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

    @Autowired
    private PlatformTransactionManager transactionManager;

    private User primaryUser;
    private User secondaryUser;

    private static final String PRIMARY_EMAIL = "sqlconcur_primary@shopverse.com";
    private static final String SECONDARY_EMAIL = "sqlconcur_secondary@shopverse.com";

    @BeforeEach
    void setUp() {
        cleanUpUserData();

        primaryUser = userRepository.save(new User(
                null,
                "SQL Server Concurrency User",
                PRIMARY_EMAIL,
                "+1-555-7001",
                passwordEncoder.encode("Password@123"),
                Role.USER,
                UserStatus.ACTIVE,
                "SYSTEM",
                LocalDateTime.now(),
                LocalDateTime.now()
        ));

        secondaryUser = userRepository.save(new User(
                null,
                "SQL Server Secondary User",
                SECONDARY_EMAIL,
                "+1-555-7002",
                passwordEncoder.encode("Password@123"),
                Role.USER,
                UserStatus.ACTIVE,
                "SYSTEM",
                LocalDateTime.now(),
                LocalDateTime.now()
        ));
    }

    @AfterEach
    void tearDown() {
        cleanUpUserData();
    }

    private void cleanUpUserData() {
        userRepository.findByEmail(PRIMARY_EMAIL).ifPresent(u -> {
            refreshTokenRepository.findAllByUserId(u.getId()).forEach(refreshTokenRepository::delete);
            userRepository.delete(u);
        });
        userRepository.findByEmail(SECONDARY_EMAIL).ifPresent(u -> {
            refreshTokenRepository.findAllByUserId(u.getId()).forEach(refreshTokenRepository::delete);
            userRepository.delete(u);
        });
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
    @DisplayName("Test 1 & 2 & 3: 5 simultaneous refresh requests with same active token -> exactly 1 rotates, duplicates fail with 401 without minted sessions")
    void test1_2_3_FiveSimultaneousRefresh_SingleActiveToken() throws Exception {
        // Setup: login primaryUser to obtain original refresh token
        AuthResponse loginResponse = authService.login(new LoginRequest(PRIMARY_EMAIL, "Password@123"));
        String originalRefreshToken = loginResponse.refreshToken();

        int initialSessionCount = refreshTokenRepository.findAllByUserId(primaryUser.getId()).size();
        assertThat(initialSessionCount).isEqualTo(1);

        int threadCount = 5;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch startGate = new CountDownLatch(1);
        CountDownLatch endGate = new CountDownLatch(threadCount);
        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger failureCount = new AtomicInteger(0);
        List<AuthResponse> responses = Collections.synchronizedList(new ArrayList<>());
        List<Exception> exceptions = Collections.synchronizedList(new ArrayList<>());

        List<Callable<Void>> tasks = new ArrayList<>();
        for (int i = 0; i < threadCount; i++) {
            tasks.add(() -> {
                startGate.await(5, TimeUnit.SECONDS);
                try {
                    AuthResponse res = authService.refreshToken(originalRefreshToken);
                    successCount.incrementAndGet();
                    responses.add(res);
                } catch (Exception e) {
                    failureCount.incrementAndGet();
                    exceptions.add(e);
                } finally {
                    endGate.countDown();
                }
                return null;
            });
        }

        List<Future<Void>> futures = new ArrayList<>();
        for (Callable<Void> task : tasks) {
            futures.add(executor.submit(task));
        }

        // Release all 5 threads simultaneously against SQL Server
        startGate.countDown();
        boolean completed = endGate.await(15, TimeUnit.SECONDS);
        assertThat(completed).isTrue();
        executor.shutdown();

        // Invariant 1 (Test 1): All 5 simultaneous requests executed
        assertThat(successCount.get() + failureCount.get()).isEqualTo(threadCount);

        // Invariant 2 (Test 2): Exactly 1 successful rotation
        assertThat(successCount.get()).isEqualTo(1);
        assertThat(responses).hasSize(1);
        AuthResponse winnerResponse = responses.get(0);
        assertThat(winnerResponse.accessToken()).isNotBlank();
        assertThat(winnerResponse.refreshToken()).isNotBlank().isNotEqualTo(originalRefreshToken);

        // Invariant 3 (Test 3): Duplicate requests fail with 401; no extra sessions minted in SQL Server
        assertThat(failureCount.get()).isEqualTo(threadCount - 1);
        for (Exception ex : exceptions) {
            assertThat(ex).isInstanceOf(InvalidTokenException.class);
            assertThat(ex.getMessage()).contains("Refresh token has already been rotated. Please use the newly issued token.");
        }

        // Verify actual SQL Server state:
        // Exactly 2 records exist for primaryUser: original (revoked) + newly rotated (active).
        // Zero orphan or duplicate sessions were minted!
        List<RefreshToken> sqlServerTokens = refreshTokenRepository.findAllByUserId(primaryUser.getId());
        assertThat(sqlServerTokens).hasSize(2);
        long activeCount = sqlServerTokens.stream().filter(r -> !r.isRevoked()).count();
        long revokedCount = sqlServerTokens.stream().filter(RefreshToken::isRevoked).count();
        assertThat(activeCount).isEqualTo(1);
        assertThat(revokedCount).isEqualTo(1);
    }

    @Test
    @DisplayName("Test 4: Genuine replay of already rotated token beyond window triggers full account session revocation; other users remain active")
    void test4_GenuineReplay_RevokesAllSessionsOfCompromisedUser_OtherUsersRemainActive() {
        // Setup:
        // 1. primaryUser has:
        //    a) stale token rotated 15 seconds ago (compromised credential)
        //    b) newly rotated active desktop session (issued when stale token was rotated)
        //    c) active mobile session (different device)
        String staleRawToken = "sqlserver-stale-compromised-token";
        RefreshToken staleToken = new RefreshToken(
                null,
                primaryUser,
                hashToken(staleRawToken),
                LocalDateTime.now().plusDays(5),
                true,
                LocalDateTime.now().minusSeconds(15),
                LocalDateTime.now().minusSeconds(15)
        );
        refreshTokenRepository.save(staleToken);

        RefreshToken desktopRotatedSession = new RefreshToken(
                null,
                primaryUser,
                hashToken("sqlserver-desktop-newly-rotated-session"),
                LocalDateTime.now().plusDays(5),
                false
        );
        refreshTokenRepository.save(desktopRotatedSession);

        RefreshToken mobileSession = new RefreshToken(
                null,
                primaryUser,
                hashToken("sqlserver-mobile-session-for-primary"),
                LocalDateTime.now().plusDays(5),
                false
        );
        refreshTokenRepository.save(mobileSession);

        // 2. secondaryUser has 2 active sessions (laptop and phone)
        for (int i = 1; i <= 2; i++) {
            refreshTokenRepository.save(new RefreshToken(
                    null,
                    secondaryUser,
                    hashToken("sqlserver-secondary-device-" + i),
                    LocalDateTime.now().plusDays(5),
                    false
            ));
        }

        // Verify pre-conditions in live SQL Server
        List<RefreshToken> primaryPre = refreshTokenRepository.findAllByUserId(primaryUser.getId());
        List<RefreshToken> secondaryPre = refreshTokenRepository.findAllByUserId(secondaryUser.getId());
        assertThat(primaryPre.stream().filter(r -> !r.isRevoked())).hasSize(2);
        assertThat(secondaryPre.stream().filter(r -> !r.isRevoked())).hasSize(2);

        // Action: Adversary attempts to refresh using the stale token rotated 15s ago (> 1s window)
        assertThatThrownBy(() -> authService.refreshToken(staleRawToken))
                .isInstanceOf(InvalidTokenException.class)
                .hasMessageContaining("already revoked. Potential token theft detected. All sessions terminated.");

        // Invariant 4 Database Assertions against Microsoft SQL Server:
        // 1. ALL active refresh tokens belonging to primaryUser MUST be revoked (including newly rotated session & mobile session)
        List<RefreshToken> primaryPost = refreshTokenRepository.findAllByUserId(primaryUser.getId());
        assertThat(primaryPost).isNotEmpty().allMatch(RefreshToken::isRevoked);
        assertThat(primaryPost.stream().filter(r -> !r.isRevoked())).isEmpty();

        // 2. Unrelated sessions belonging to secondaryUser MUST REMAIN ACTIVE and untouched!
        List<RefreshToken> secondaryPost = refreshTokenRepository.findAllByUserId(secondaryUser.getId());
        assertThat(secondaryPost).hasSize(2).allMatch(r -> !r.isRevoked());
    }

    @Test
    @DisplayName("Test 5: Unrelated sessions remain valid after legitimate concurrent duplicate within heuristic window")
    void test5_UnrelatedSessionsRemainValidAfterLegitimateConcurrentDuplicate() throws Exception {
        // Setup:
        // 1. primaryUser has original token + active mobile session
        AuthResponse loginResponse = authService.login(new LoginRequest(PRIMARY_EMAIL, "Password@123"));
        String originalRefreshToken = loginResponse.refreshToken();

        RefreshToken mobileSession = new RefreshToken(
                null,
                primaryUser,
                hashToken("sqlserver-active-mobile-session-for-dup-test"),
                LocalDateTime.now().plusDays(5),
                false
        );
        refreshTokenRepository.save(mobileSession);

        // 2. secondaryUser has 2 active sessions
        for (int i = 1; i <= 2; i++) {
            refreshTokenRepository.save(new RefreshToken(
                    null,
                    secondaryUser,
                    hashToken("sqlserver-secondary-active-" + i),
                    LocalDateTime.now().plusDays(5),
                    false
            ));
        }

        // Action: 2 concurrent requests with originalRefreshToken
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch startGate = new CountDownLatch(1);
        CountDownLatch endGate = new CountDownLatch(2);
        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger duplicateCount = new AtomicInteger(0);

        for (int i = 0; i < 2; i++) {
            executor.submit(() -> {
                try {
                    startGate.await(5, TimeUnit.SECONDS);
                    authService.refreshToken(originalRefreshToken);
                    successCount.incrementAndGet();
                } catch (InvalidTokenException e) {
                    if (e.getMessage().contains("already been rotated")) {
                        duplicateCount.incrementAndGet();
                    }
                } catch (Exception ignored) {
                } finally {
                    endGate.countDown();
                }
            });
        }

        startGate.countDown();
        boolean completed = endGate.await(10, TimeUnit.SECONDS);
        assertThat(completed).isTrue();
        executor.shutdown();

        assertThat(successCount.get()).isEqualTo(1);
        assertThat(duplicateCount.get()).isEqualTo(1);

        // Invariant 5 Database Assertions against Microsoft SQL Server:
        // 1. primaryUser's mobile session AND newly rotated desktop session remain ACTIVE!
        List<RefreshToken> primaryActive = refreshTokenRepository.findAllByUserId(primaryUser.getId())
                .stream().filter(r -> !r.isRevoked()).toList();
        assertThat(primaryActive).hasSize(2);
        assertThat(primaryActive.stream().map(RefreshToken::getTokenHash))
                .contains(hashToken("sqlserver-active-mobile-session-for-dup-test"));

        // 2. secondaryUser's sessions remain untouched and ACTIVE!
        List<RefreshToken> secondaryActive = refreshTokenRepository.findAllByUserId(secondaryUser.getId())
                .stream().filter(r -> !r.isRevoked()).toList();
        assertThat(secondaryActive).hasSize(2);
    }

    @Test
    @DisplayName("Test 6: Logout-all revokes sessions belonging to one user only; other users untouched")
    void test6_LogoutAllRevokesOnlyAuthenticatedUserOnSqlServer() {
        // Create 3 active sessions for primaryUser
        for (int i = 1; i <= 3; i++) {
            refreshTokenRepository.save(new RefreshToken(
                    null,
                    primaryUser,
                    hashToken("primary-device-token-" + i),
                    LocalDateTime.now().plusDays(5),
                    false
            ));
        }

        // Create 2 active sessions for secondaryUser
        for (int i = 1; i <= 2; i++) {
            refreshTokenRepository.save(new RefreshToken(
                    null,
                    secondaryUser,
                    hashToken("secondary-device-token-" + i),
                    LocalDateTime.now().plusDays(5),
                    false
            ));
        }

        // Verify pre-conditions
        List<RefreshToken> primaryInitial = refreshTokenRepository.findAllByUserId(primaryUser.getId());
        List<RefreshToken> secondaryInitial = refreshTokenRepository.findAllByUserId(secondaryUser.getId());
        assertThat(primaryInitial).hasSize(3).allMatch(r -> !r.isRevoked());
        assertThat(secondaryInitial).hasSize(2).allMatch(r -> !r.isRevoked());

        // Execute logoutAll for primaryUser
        authService.logoutAll(primaryUser.getId());

        // Invariant 6 Database Assertions against Microsoft SQL Server:
        // All primaryUser sessions are revoked; all secondaryUser sessions remain untouched and ACTIVE!
        List<RefreshToken> primaryUpdated = refreshTokenRepository.findAllByUserId(primaryUser.getId());
        List<RefreshToken> secondaryUpdated = refreshTokenRepository.findAllByUserId(secondaryUser.getId());

        assertThat(primaryUpdated).hasSize(3).allMatch(RefreshToken::isRevoked);
        assertThat(secondaryUpdated).hasSize(2).allMatch(r -> !r.isRevoked());
    }

    @Test
    @DisplayName("Test 7: Cleanup retention and bounded-batch behavior deletes tokens > 14 days and retains unexpired active, recently revoked, and recently expired tokens")
    void test7_CleanupRetentionAndBoundedBatchOnSqlServer() {
        // Drain any pre-existing historical tokens so this test is completely isolated and deterministic
        purgeWorker.purgeExpiredAndRevokedTokens();

        LocalDateTime now = LocalDateTime.now();

        // 1. Expired 20 days ago, never revoked (revoked = false) -> MUST BE PURGED
        RefreshToken oldExpiredNeverRevoked = new RefreshToken(
                null,
                primaryUser,
                hashToken("sql-expired-never-revoked"),
                now.minusDays(20),
                false,
                now.minusDays(25),
                now.minusDays(20)
        );
        refreshTokenRepository.save(oldExpiredNeverRevoked);

        // 2. Expired 20 days ago, revoked 2 days ago (revoked = true, updatedAt = now - 2d) -> MUST BE RETAINED
        RefreshToken oldExpiredRevokedRecently = new RefreshToken(
                null,
                primaryUser,
                hashToken("sql-expired-revoked-recently"),
                now.minusDays(20),
                true,
                now.minusDays(25),
                now.minusDays(2)
        );
        refreshTokenRepository.save(oldExpiredRevokedRecently);

        // 3. Expired 20 days ago, revoked 20 days ago (revoked = true, updatedAt = now - 20d) -> MUST BE PURGED
        RefreshToken oldExpiredRevokedLongAgo = new RefreshToken(
                null,
                primaryUser,
                hashToken("sql-expired-revoked-long-ago"),
                now.minusDays(20),
                true,
                now.minusDays(25),
                now.minusDays(20)
        );
        refreshTokenRepository.save(oldExpiredRevokedLongAgo);

        // 4. Original expiry still in the future, but revoked > 14 days ago (revoked = true, updatedAt = now - 20d) -> MUST BE PURGED
        RefreshToken futureExpiryRevokedLongAgo = new RefreshToken(
                null,
                primaryUser,
                hashToken("sql-future-expiry-revoked-long-ago"),
                now.plusDays(15),
                true,
                now.minusDays(25),
                now.minusDays(20)
        );
        refreshTokenRepository.save(futureExpiryRevokedLongAgo);

        // 5. Original expiry in the future, but revoked recently (revoked = true, updatedAt = now - 2d) -> MUST BE RETAINED
        RefreshToken futureExpiryRevokedRecently = new RefreshToken(
                null,
                primaryUser,
                hashToken("sql-future-expiry-revoked-recently"),
                now.plusDays(15),
                true,
                now.minusDays(5),
                now.minusDays(2)
        );
        refreshTokenRepository.save(futureExpiryRevokedRecently);

        // 6. Recently expired token (2 days ago, revoked = false) -> MUST BE RETAINED (within 14-day retention)
        RefreshToken recentlyExpired = new RefreshToken(
                null,
                primaryUser,
                hashToken("sql-recently-expired-token"),
                now.minusDays(2),
                false,
                now.minusDays(5),
                now.minusDays(2)
        );
        refreshTokenRepository.save(recentlyExpired);

        // 7. Active unexpired token (valid for 5 days) -> MUST BE RETAINED
        RefreshToken activeToken = new RefreshToken(
                null,
                primaryUser,
                hashToken("sql-active-unexpired-token"),
                now.plusDays(5),
                false,
                now.minusDays(1),
                now.minusDays(1)
        );
        refreshTokenRepository.save(activeToken);

        // Execute purge worker (bounded by configured batch size)
        int deleted = purgeWorker.purgeExpiredAndRevokedTokens();
        assertThat(deleted).isEqualTo(3);

        // Invariant 7 Database Assertions against Microsoft SQL Server:
        // Exactly the 3 eligible records were deleted; recently revoked, recently expired, and active tokens remain!
        List<RefreshToken> remaining = refreshTokenRepository.findAllByUserId(primaryUser.getId());
        assertThat(remaining).hasSize(4);
        assertThat(remaining.stream().map(RefreshToken::getTokenHash))
                .containsExactlyInAnyOrder(
                        hashToken("sql-expired-revoked-recently"),
                        hashToken("sql-future-expiry-revoked-recently"),
                        hashToken("sql-recently-expired-token"),
                        hashToken("sql-active-unexpired-token"));
    }

    @Test
    @DisplayName("Test 8: Database failure / rollback does not leave inconsistent refresh-token state")
    void test8_DatabaseFailureDoesNotLeaveInconsistentState() {
        String rawToken = "atomic-rollback-token";
        String tokenHash = hashToken(rawToken);

        RefreshToken token = new RefreshToken(
                null,
                primaryUser,
                tokenHash,
                LocalDateTime.now().plusDays(5),
                false
        );
        token = refreshTokenRepository.save(token);
        Long originalId = token.getId();

        // Simulate transactional failure during a rotation flow
        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
        assertThatThrownBy(() -> {
            txTemplate.execute(status -> {
                RefreshToken lockedToken = refreshTokenRepository.findByTokenHashWithLock(tokenHash)
                        .orElseThrow();
                lockedToken.setRevoked(true);
                refreshTokenRepository.save(lockedToken);

                // Insert a new child token
                RefreshToken childToken = new RefreshToken(
                        null,
                        primaryUser,
                        hashToken("uncommitted-child-token"),
                        LocalDateTime.now().plusDays(5),
                        false
                );
                refreshTokenRepository.save(childToken);

                // Simulate downstream failure (e.g. DB crash, disk full, constraint violation)
                throw new RuntimeException("Simulated catastrophic database failure before commit");
            });
        }).isInstanceOf(RuntimeException.class)
          .hasMessageContaining("Simulated catastrophic database failure before commit");

        // Invariant 8 Database Assertions against Microsoft SQL Server:
        // The transaction rolled back cleanly. The original token is NOT revoked and the child token was NOT saved.
        RefreshToken reloaded = refreshTokenRepository.findById(originalId).orElseThrow();
        assertThat(reloaded.isRevoked()).isFalse();

        boolean childExists = refreshTokenRepository.findByTokenHash(hashToken("uncommitted-child-token")).isPresent();
        assertThat(childExists).isFalse();
    }
}
