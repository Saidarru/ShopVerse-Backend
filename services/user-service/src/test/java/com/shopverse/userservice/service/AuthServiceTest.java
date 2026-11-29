package com.shopverse.userservice.service;

import com.shopverse.userservice.dto.AuthResponse;
import com.shopverse.userservice.dto.LoginRequest;
import com.shopverse.userservice.entity.RefreshToken;
import com.shopverse.userservice.entity.Role;
import com.shopverse.userservice.entity.User;
import com.shopverse.userservice.entity.UserStatus;
import com.shopverse.userservice.exception.InvalidTokenException;
import com.shopverse.userservice.repository.RefreshTokenRepository;
import com.shopverse.userservice.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtService jwtService;

    private AuthServiceImpl authService;

    @BeforeEach
    void setUp() {
        authService = new AuthServiceImpl(userRepository, refreshTokenRepository, passwordEncoder, jwtService, 7);
    }

    private String hashToken(String raw) throws Exception {
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(hash);
    }

    private User createSampleUser(UserStatus status) {
        return new User(
                10L,
                "Test User",
                "test@example.com",
                "+1-555-1234",
                "$2a$12$hashedPassword",
                Role.USER,
                status,
                "SYSTEM",
                LocalDateTime.now(),
                LocalDateTime.now()
        );
    }

    @Test
    @DisplayName("login: Succeeds with correct credentials, issues JWT and persists hashed refresh token")
    void login_Success() {
        User user = createSampleUser(UserStatus.ACTIVE);
        when(userRepository.findByEmail("test@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("Password@123", "$2a$12$hashedPassword")).thenReturn(true);
        when(jwtService.generateAccessToken(user)).thenReturn("signed.jwt.token");
        when(jwtService.getAccessTokenExpirationSeconds()).thenReturn(900L);

        LoginRequest request = new LoginRequest("test@example.com", "Password@123");
        AuthResponse response = authService.login(request);

        assertThat(response.accessToken()).isEqualTo("signed.jwt.token");
        assertThat(response.tokenType()).isEqualTo("Bearer");
        assertThat(response.expiresIn()).isEqualTo(900L);
        assertThat(response.refreshToken()).isNotBlank();
        assertThat(response.user().email()).isEqualTo("test@example.com");

        ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(refreshTokenRepository).save(captor.capture());
        RefreshToken savedToken = captor.getValue();
        assertThat(savedToken.getUser()).isEqualTo(user);
        assertThat(savedToken.isRevoked()).isFalse();
        assertThat(savedToken.getTokenHash()).isNotEqualTo(response.refreshToken()); // Stored as hash, not raw!
    }

    @Test
    @DisplayName("login: Throws BadCredentialsException when password does not match")
    void login_WrongPassword_ThrowsBadCredentials() {
        User user = createSampleUser(UserStatus.ACTIVE);
        when(userRepository.findByEmail("test@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("WrongPass!", "$2a$12$hashedPassword")).thenReturn(false);

        LoginRequest request = new LoginRequest("test@example.com", "WrongPass!");
        assertThatThrownBy(() -> authService.login(request))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessage("Invalid email or password");
    }

    @Test
    @DisplayName("login: Throws BadCredentialsException when email not found")
    void login_EmailNotFound_ThrowsBadCredentials() {
        when(userRepository.findByEmail("missing@example.com")).thenReturn(Optional.empty());

        LoginRequest request = new LoginRequest("missing@example.com", "Password@123");
        assertThatThrownBy(() -> authService.login(request))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessage("Invalid email or password");
    }

    @Test
    @DisplayName("login: Throws DisabledException when user status is DELETED or INACTIVE")
    void login_DisabledAccount_ThrowsDisabledException() {
        User user = createSampleUser(UserStatus.DELETED);
        when(userRepository.findByEmail("test@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("Password@123", "$2a$12$hashedPassword")).thenReturn(true);

        LoginRequest request = new LoginRequest("test@example.com", "Password@123");
        assertThatThrownBy(() -> authService.login(request))
                .isInstanceOf(DisabledException.class)
                .hasMessageContaining("deleted");
    }

    @Test
    @DisplayName("refreshToken: Rotates token, revokes previous session and issues fresh JWT")
    void refreshToken_Success_RotatesToken() throws Exception {
        String rawToken = "current-valid-refresh-token";
        String tokenHash = hashToken(rawToken);
        User user = createSampleUser(UserStatus.ACTIVE);

        RefreshToken existingToken = new RefreshToken(1L, user, tokenHash, LocalDateTime.now().plusDays(5), false);
        when(refreshTokenRepository.findByTokenHashWithLock(tokenHash)).thenReturn(Optional.of(existingToken));
        when(jwtService.generateAccessToken(user)).thenReturn("new.access.token");
        when(jwtService.getAccessTokenExpirationSeconds()).thenReturn(900L);

        AuthResponse response = authService.refreshToken(rawToken);

        assertThat(response.accessToken()).isEqualTo("new.access.token");
        assertThat(response.refreshToken()).isNotEqualTo(rawToken);
        assertThat(existingToken.isRevoked()).isTrue(); // Old token revoked

        verify(refreshTokenRepository).save(existingToken);
        verify(refreshTokenRepository, times(2)).save(any(RefreshToken.class));
    }

    @Test
    @DisplayName("refreshToken: Concurrent duplicate request within debounce window is rejected without minting session or revoking all sessions")
    void refreshToken_ConcurrentDuplicate_RejectsWithoutMintingSessionOrGlobalRevocation() throws Exception {
        String rawToken = "concurrent-duplicate-refresh-token";
        String tokenHash = hashToken(rawToken);
        User user = createSampleUser(UserStatus.ACTIVE);

        // Token was rotated 0 seconds ago (immediate concurrent duplicate)
        LocalDateTime now = LocalDateTime.now();
        RefreshToken rotatedToken = new RefreshToken(1L, user, tokenHash, LocalDateTime.now().plusDays(5), true, now, now);
        when(refreshTokenRepository.findByTokenHashWithLock(tokenHash)).thenReturn(Optional.of(rotatedToken));

        assertThatThrownBy(() -> authService.refreshToken(rawToken))
                .isInstanceOf(InvalidTokenException.class)
                .hasMessageContaining("already been rotated");

        // Crucial invariants:
        // 1. revokeAllByUserId must NOT be called for immediate concurrent duplicate!
        verify(refreshTokenRepository, times(0)).revokeAllByUserId(any());
        // 2. No new token must be saved/issued!
        verify(refreshTokenRepository, times(0)).save(any(RefreshToken.class));
    }

    @Test
    @DisplayName("refreshToken: Reuse detection revokes all user sessions when a revoked token is replayed outside concurrency window")
    void refreshToken_CompromisedTokenReuse_RevokesAllSessions() throws Exception {
        String rawToken = "already-revoked-token";
        String tokenHash = hashToken(rawToken);
        User user = createSampleUser(UserStatus.ACTIVE);

        // Token was rotated 10 seconds ago (outside 1-second concurrency window)
        LocalDateTime tenSecondsAgo = LocalDateTime.now().minusSeconds(10);
        RefreshToken revokedToken = new RefreshToken(1L, user, tokenHash, LocalDateTime.now().plusDays(5), true, tenSecondsAgo, tenSecondsAgo);
        when(refreshTokenRepository.findByTokenHashWithLock(tokenHash)).thenReturn(Optional.of(revokedToken));

        assertThatThrownBy(() -> authService.refreshToken(rawToken))
                .isInstanceOf(InvalidTokenException.class)
                .hasMessageContaining("already revoked");

        // Verifies all user sessions are revoked
        verify(refreshTokenRepository).revokeAllByUserId(user.getId());
    }

    @Test
    @DisplayName("refreshToken: Future timestamp on revoked token is rejected as anomalous and triggers compromise revocation")
    void refreshToken_FutureTimestamp_TriggersCompromiseRevocation() throws Exception {
        String rawToken = "future-timestamp-token";
        String tokenHash = hashToken(rawToken);
        User user = createSampleUser(UserStatus.ACTIVE);

        // Token has an anomalous future updatedAt timestamp (e.g. clock drift or corrupt state)
        LocalDateTime futureTime = LocalDateTime.now().plusMinutes(5);
        RefreshToken futureToken = new RefreshToken(1L, user, tokenHash, LocalDateTime.now().plusDays(5), true, futureTime, futureTime);
        when(refreshTokenRepository.findByTokenHashWithLock(tokenHash)).thenReturn(Optional.of(futureToken));

        assertThatThrownBy(() -> authService.refreshToken(rawToken))
                .isInstanceOf(InvalidTokenException.class)
                .hasMessageContaining("already revoked");

        // Verifies anomalous future timestamp is not silently treated as a duplicate; triggers global revocation
        verify(refreshTokenRepository).revokeAllByUserId(user.getId());
    }

    @Test
    @DisplayName("refreshToken: Throws InvalidTokenException when token is expired")
    void refreshToken_ExpiredToken_ThrowsInvalidToken() throws Exception {
        String rawToken = "expired-token";
        String tokenHash = hashToken(rawToken);
        User user = createSampleUser(UserStatus.ACTIVE);

        RefreshToken expiredToken = new RefreshToken(1L, user, tokenHash, LocalDateTime.now().minusDays(1), false);
        when(refreshTokenRepository.findByTokenHashWithLock(tokenHash)).thenReturn(Optional.of(expiredToken));

        assertThatThrownBy(() -> authService.refreshToken(rawToken))
                .isInstanceOf(InvalidTokenException.class)
                .hasMessage("Refresh token has expired");

        assertThat(expiredToken.isRevoked()).isTrue();
    }

    @Test
    @DisplayName("logout: Revokes and expires refresh token in repository")
    void logout_RevokesAndExpiresToken() throws Exception {
        String rawToken = "logout-token";
        String tokenHash = hashToken(rawToken);
        User user = createSampleUser(UserStatus.ACTIVE);

        RefreshToken token = new RefreshToken(1L, user, tokenHash, LocalDateTime.now().plusDays(3), false);
        when(refreshTokenRepository.findByTokenHashWithLock(tokenHash)).thenReturn(Optional.of(token));

        authService.logout(rawToken);

        assertThat(token.isRevoked()).isTrue();
        assertThat(token.isExpired()).isTrue(); // Explicitly expired to bypass grace window on logged-out tokens
        verify(refreshTokenRepository).save(token);
    }

    @Test
    @DisplayName("logoutAll: Revokes all sessions when user ID is provided directly")
    void logoutAll_WithUserId_RevokesAllSessions() {
        authService.logoutAll(42L);

        verify(refreshTokenRepository).revokeAllByUserId(42L);
    }

    @Test
    @DisplayName("logoutAll: Throws InvalidTokenException when user ID is null")
    void logoutAll_MissingUserId_ThrowsInvalidToken() {
        assertThatThrownBy(() -> authService.logoutAll(null))
                .isInstanceOf(InvalidTokenException.class)
                .hasMessageContaining("User ID is required");
    }

    @Test
    @DisplayName("refreshToken: Elapsed 950ms is treated as duplicate within window (<= 1000ms), rejected without global revocation")
    void refreshToken_Elapsed950ms_TreatedAsDuplicateWithinWindow() throws Exception {
        Instant fixedInstant = Instant.parse("2026-11-06T12:00:00Z");
        Clock fixedClock = Clock.fixed(fixedInstant, ZoneOffset.UTC);
        AuthServiceImpl clockAuthService = new AuthServiceImpl(
                userRepository, refreshTokenRepository, passwordEncoder, jwtService, 7, 1, fixedClock);

        String rawToken = "duplicate-950ms-token";
        String tokenHash = hashToken(rawToken);
        User user = createSampleUser(UserStatus.ACTIVE);

        LocalDateTime now = LocalDateTime.now(fixedClock);
        LocalDateTime revokedAt = now.minusNanos(950_000_000); // 950ms ago
        RefreshToken rotatedToken = new RefreshToken(1L, user, tokenHash, now.plusDays(5), true, revokedAt, revokedAt);
        when(refreshTokenRepository.findByTokenHashWithLock(tokenHash)).thenReturn(Optional.of(rotatedToken));

        assertThatThrownBy(() -> clockAuthService.refreshToken(rawToken))
                .isInstanceOf(InvalidTokenException.class)
                .hasMessageContaining("already been rotated");

        verify(refreshTokenRepository, times(0)).revokeAllByUserId(any());
        verify(refreshTokenRepository, times(0)).save(any(RefreshToken.class));
    }

    @Test
    @DisplayName("refreshToken: Elapsed 1000ms matches inclusive boundary (<= 1000ms), rejected without global revocation")
    void refreshToken_Elapsed1000ms_TreatedAsDuplicateInclusiveBoundary() throws Exception {
        Instant fixedInstant = Instant.parse("2026-11-06T12:00:00Z");
        Clock fixedClock = Clock.fixed(fixedInstant, ZoneOffset.UTC);
        AuthServiceImpl clockAuthService = new AuthServiceImpl(
                userRepository, refreshTokenRepository, passwordEncoder, jwtService, 7, 1, fixedClock);

        String rawToken = "boundary-1000ms-token";
        String tokenHash = hashToken(rawToken);
        User user = createSampleUser(UserStatus.ACTIVE);

        LocalDateTime now = LocalDateTime.now(fixedClock);
        LocalDateTime revokedAt = now.minusSeconds(1); // exactly 1000ms ago
        RefreshToken rotatedToken = new RefreshToken(1L, user, tokenHash, now.plusDays(5), true, revokedAt, revokedAt);
        when(refreshTokenRepository.findByTokenHashWithLock(tokenHash)).thenReturn(Optional.of(rotatedToken));

        assertThatThrownBy(() -> clockAuthService.refreshToken(rawToken))
                .isInstanceOf(InvalidTokenException.class)
                .hasMessageContaining("already been rotated");

        verify(refreshTokenRepository, times(0)).revokeAllByUserId(any());
        verify(refreshTokenRepository, times(0)).save(any(RefreshToken.class));
    }

    @Test
    @DisplayName("refreshToken: Elapsed 1050ms is treated as replay outside window (> 1000ms), triggers global session revocation")
    void refreshToken_Elapsed1050ms_TreatedAsReplayOutsideWindow() throws Exception {
        Instant fixedInstant = Instant.parse("2026-11-06T12:00:00Z");
        Clock fixedClock = Clock.fixed(fixedInstant, ZoneOffset.UTC);
        AuthServiceImpl clockAuthService = new AuthServiceImpl(
                userRepository, refreshTokenRepository, passwordEncoder, jwtService, 7, 1, fixedClock);

        String rawToken = "replay-1050ms-token";
        String tokenHash = hashToken(rawToken);
        User user = createSampleUser(UserStatus.ACTIVE);

        LocalDateTime now = LocalDateTime.now(fixedClock);
        LocalDateTime revokedAt = now.minusNanos(1_050_000_000); // 1050ms ago
        RefreshToken revokedToken = new RefreshToken(1L, user, tokenHash, now.plusDays(5), true, revokedAt, revokedAt);
        when(refreshTokenRepository.findByTokenHashWithLock(tokenHash)).thenReturn(Optional.of(revokedToken));

        assertThatThrownBy(() -> clockAuthService.refreshToken(rawToken))
                .isInstanceOf(InvalidTokenException.class)
                .hasMessageContaining("already revoked");

        verify(refreshTokenRepository).revokeAllByUserId(user.getId());
    }

    @Test
    @DisplayName("constructor: Negative duplicate window throws IllegalArgumentException")
    void constructor_NegativeWindow_ThrowsException() {
        assertThatThrownBy(() -> new AuthServiceImpl(userRepository, refreshTokenRepository, passwordEncoder, jwtService, 7, -1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("between 0 and 10 seconds");
    }

    @Test
    @DisplayName("constructor: Excessive duplicate window (> 10 seconds) throws IllegalArgumentException")
    void constructor_ExcessiveWindow_ThrowsException() {
        assertThatThrownBy(() -> new AuthServiceImpl(userRepository, refreshTokenRepository, passwordEncoder, jwtService, 7, 15))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("between 0 and 10 seconds");
    }
}

