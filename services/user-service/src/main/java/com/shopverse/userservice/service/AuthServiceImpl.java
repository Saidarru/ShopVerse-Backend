package com.shopverse.userservice.service;

import com.shopverse.userservice.dto.AuthResponse;
import com.shopverse.userservice.dto.LoginRequest;
import com.shopverse.userservice.dto.UserResponse;
import com.shopverse.userservice.entity.RefreshToken;
import com.shopverse.userservice.entity.User;
import com.shopverse.userservice.entity.UserStatus;
import com.shopverse.userservice.exception.InvalidTokenException;
import com.shopverse.userservice.repository.RefreshTokenRepository;
import com.shopverse.userservice.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HexFormat;

@Service
public class AuthServiceImpl implements AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthServiceImpl.class);
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final int refreshTokenExpirationDays;
    private final int concurrentDuplicateWindowSeconds;
    private final Clock clock;

    @Autowired
    public AuthServiceImpl(
            UserRepository userRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            @Value("${shopverse.jwt.refresh-token-expiration-days:7}") int refreshTokenExpirationDays,
            @Value("${shopverse.auth.concurrent-duplicate-window-seconds:1}") int concurrentDuplicateWindowSeconds) {
        this(userRepository, refreshTokenRepository, passwordEncoder, jwtService, refreshTokenExpirationDays, concurrentDuplicateWindowSeconds, Clock.systemDefaultZone());
    }

    public AuthServiceImpl(
            UserRepository userRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            int refreshTokenExpirationDays) {
        this(userRepository, refreshTokenRepository, passwordEncoder, jwtService, refreshTokenExpirationDays, 1, Clock.systemDefaultZone());
    }

    public AuthServiceImpl(
            UserRepository userRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            int refreshTokenExpirationDays,
            int concurrentDuplicateWindowSeconds,
            Clock clock) {
        if (concurrentDuplicateWindowSeconds < 0 || concurrentDuplicateWindowSeconds > 10) {
            throw new IllegalArgumentException("Concurrent duplicate window must be between 0 and 10 seconds. Provided: " + concurrentDuplicateWindowSeconds);
        }
        if (refreshTokenExpirationDays <= 0) {
            throw new IllegalArgumentException("Refresh token expiration days must be positive. Provided: " + refreshTokenExpirationDays);
        }
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.refreshTokenExpirationDays = refreshTokenExpirationDays;
        this.concurrentDuplicateWindowSeconds = concurrentDuplicateWindowSeconds;
        this.clock = clock != null ? clock : Clock.systemDefaultZone();
    }

    @Override
    @Transactional
    public AuthResponse login(LoginRequest request) {
        String normalizedEmail = request.email().toLowerCase().trim();
        log.info("Attempting authentication for email: {}", normalizedEmail);

        User user = userRepository.findByEmail(normalizedEmail)
                .orElseThrow(() -> {
                    log.warn("Authentication failed: user not found for email: {}", normalizedEmail);
                    return new BadCredentialsException("Invalid email or password");
                });

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            log.warn("Authentication failed: password mismatch for user id: {}", user.getId());
            throw new BadCredentialsException("Invalid email or password");
        }

        validateAccountActiveForAuth(user);

        String accessToken = jwtService.generateAccessToken(user);
        String rawRefreshToken = generateSecureToken();
        String tokenHash = hashToken(rawRefreshToken);
        LocalDateTime now = LocalDateTime.now(clock);

        RefreshToken refreshToken = new RefreshToken(
                null,
                user,
                tokenHash,
                now.plusDays(refreshTokenExpirationDays),
                false
        );
        refreshTokenRepository.save(refreshToken);
        log.info("Authentication successful for user id: {}, issued new session", user.getId());

        return new AuthResponse(
                accessToken,
                "Bearer",
                jwtService.getAccessTokenExpirationSeconds(),
                rawRefreshToken,
                UserResponse.fromEntity(user)
        );
    }

    @Override
    @Transactional(noRollbackFor = InvalidTokenException.class)
    public AuthResponse refreshToken(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw new InvalidTokenException("Refresh token is required");
        }

        String tokenHash = hashToken(rawRefreshToken.trim());
        RefreshToken token = refreshTokenRepository.findByTokenHashWithLock(tokenHash)
                .orElseThrow(() -> new InvalidTokenException("Invalid refresh token"));

        LocalDateTime now = LocalDateTime.now(clock);

        if (token.getExpiresAt() != null && now.isAfter(token.getExpiresAt())) {
            if (!token.isRevoked()) {
                token.setRevoked(true);
                token.setUpdatedAt(now);
                refreshTokenRepository.save(token);
            }
            throw new InvalidTokenException("Refresh token has expired");
        }

        User user = token.getUser();
        if (user.getStatus() != UserStatus.ACTIVE) {
            token.setRevoked(true);
            token.setUpdatedAt(now);
            refreshTokenRepository.save(token);
            validateAccountActiveForAuth(user);
        }

        // Handling of already-revoked tokens:
        // A token may be revoked because:
        //   1) It was just rotated in an immediate concurrent duplicate race (within millisecond heuristic window).
        //   2) It was rotated previously and is now being replayed maliciously (compromise / token theft).
        //
        // Invariants:
        // - Exactly one request may successfully rotate an active token.
        // - An already rotated token must NEVER issue a newly minted session.
        // - A concurrent duplicate within the window must NOT revoke unrelated active sessions.
        // - Replay beyond the window triggers global session revocation across all devices.
        //
        // ARCHITECTURAL TRADE-OFF DOCUMENTATION:
        // The configured window (default 1000ms) is an operational heuristic, not cryptographic proof of benign intent.
        // The server cannot mathematically distinguish between a delayed legitimate client duplicate and an adversary
        // replaying a stolen token.
        // - If a legitimate client experiences network jitter or high latency (> 1000ms) on a duplicate request,
        //   this heuristic treats the late duplicate as potential theft and terminates all sessions, forcing re-login.
        //   This is an intentional security-first trade-off: preventing replay attacks takes precedence over late duplicate tolerance.
        // - Future timestamps (e.g. clock drift or corrupted state) are rejected immediately and never treated as duplicates.
        if (token.isRevoked()) {
            LocalDateTime revokedAt = token.getUpdatedAt() != null ? token.getUpdatedAt() : token.getCreatedAt();
            if (revokedAt == null) {
                revokedAt = now;
            }

            boolean isFutureTimestamp = revokedAt.isAfter(now);
            long millisSinceRevocation = isFutureTimestamp ? -1 : Duration.between(revokedAt, now).toMillis();
            long windowMillis = concurrentDuplicateWindowSeconds * 1000L;

            if (!isFutureTimestamp
                    && millisSinceRevocation >= 0
                    && millisSinceRevocation <= windowMillis
                    && token.getExpiresAt().isAfter(now)) {
                log.info("Duplicate refresh token request detected within concurrent window ({}ms <= {}ms) for user id: {}. Rejecting duplicate request without session reissuance or global revocation.",
                        millisSinceRevocation, windowMillis, user.getId());
                throw new InvalidTokenException("Refresh token has already been rotated. Please use the newly issued token.");
            } else {
                // Genuine reuse / replay outside concurrency window or future timestamp anomaly -> Potential Token Theft
                log.warn("SECURITY ALERT: Compromised token reuse detected for user id: {} (revoked {}ms ago, future={})! Revoking all active sessions.",
                        user.getId(), millisSinceRevocation, isFutureTimestamp);
                refreshTokenRepository.revokeAllByUserId(user.getId());
                throw new InvalidTokenException("Refresh token was already revoked. Potential token theft detected. All sessions terminated.");
            }
        }

        // Standard token rotation: revoke current refresh token and issue a fresh one
        token.setRevoked(true);
        token.setUpdatedAt(now);
        refreshTokenRepository.save(token);

        String newRawRefreshToken = generateSecureToken();
        String newTokenHash = hashToken(newRawRefreshToken);

        RefreshToken newToken = new RefreshToken(
                null,
                user,
                newTokenHash,
                now.plusDays(refreshTokenExpirationDays),
                false
        );
        refreshTokenRepository.save(newToken);

        String newAccessToken = jwtService.generateAccessToken(user);
        log.info("Successfully refreshed session and rotated tokens for user id: {}", user.getId());

        return new AuthResponse(
                newAccessToken,
                "Bearer",
                jwtService.getAccessTokenExpirationSeconds(),
                newRawRefreshToken,
                UserResponse.fromEntity(user)
        );
    }

    @Override
    @Transactional
    public void logout(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            return;
        }

        LocalDateTime now = LocalDateTime.now(clock);
        String tokenHash = hashToken(rawRefreshToken.trim());
        refreshTokenRepository.findByTokenHashWithLock(tokenHash).ifPresent(token -> {
            token.setRevoked(true);
            token.setExpiresAt(now.minusSeconds(1));
            token.setUpdatedAt(now);
            refreshTokenRepository.save(token);
            log.info("Revoked refresh token session for user id: {}", token.getUser().getId());
        });
    }

    @Override
    @Transactional
    public void logoutAll(Long userId) {
        if (userId == null) {
            throw new InvalidTokenException("User ID is required to revoke sessions.");
        }
        refreshTokenRepository.revokeAllByUserId(userId);
        log.info("Successfully revoked all active sessions for user id: {}", userId);
    }

    private void validateAccountActiveForAuth(User user) {
        if (user.getStatus() == UserStatus.ACTIVE) {
            return;
        }
        log.warn("Authentication rejected: account status is {} for user id: {}", user.getStatus(), user.getId());
        String message = switch (user.getStatus()) {
            case DELETED -> "Account is deleted. Access denied.";
            case DEACTIVATED -> "Account has been deactivated by an administrator. Access denied.";
            case SUSPENDED -> "Account is suspended. Please contact support.";
            case INACTIVE -> "Account is inactive. Access denied.";
            default -> "Account is not active. Access denied.";
        };
        throw new DisabledException(message);
    }

    private String generateSecureToken() {
        byte[] randomBytes = new byte[32];
        SECURE_RANDOM.nextBytes(randomBytes);
        return HexFormat.of().formatHex(randomBytes);
    }

    private String hashToken(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm not available", e);
        }
    }
}

