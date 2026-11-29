package com.shopverse.userservice.repository;

import com.shopverse.userservice.entity.RefreshToken;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM RefreshToken r WHERE r.tokenHash = :tokenHash")
    Optional<RefreshToken> findByTokenHashWithLock(@Param("tokenHash") String tokenHash);

    List<RefreshToken> findAllByUserId(Long userId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE RefreshToken r SET r.revoked = true, r.expiresAt = CURRENT_TIMESTAMP, r.updatedAt = CURRENT_TIMESTAMP WHERE r.user.id = :userId")
    void revokeAllByUserId(@Param("userId") Long userId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE RefreshToken r SET r.revoked = true, r.expiresAt = CURRENT_TIMESTAMP, r.updatedAt = CURRENT_TIMESTAMP WHERE r.user.id = :userId AND r.revoked = false")
    int revokeActiveTokensByUserId(@Param("userId") Long userId);

    @Modifying
    @Query("DELETE FROM RefreshToken r WHERE r.user.id = :userId")
    void deleteAllByUserId(@Param("userId") Long userId);

    @Query("SELECT r.id FROM RefreshToken r WHERE (r.revoked = false AND r.expiresAt < :cutoff) OR (r.revoked = true AND r.updatedAt < :cutoff)")
    List<Long> findExpiredOrRevokedIdsBefore(@Param("cutoff") LocalDateTime cutoff, Pageable pageable);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM RefreshToken r WHERE r.id IN :ids")
    int deleteByIds(@Param("ids") List<Long> ids);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM RefreshToken r WHERE (r.revoked = false AND r.expiresAt < :cutoff) OR (r.revoked = true AND r.updatedAt < :cutoff)")
    int deleteExpiredOrRevokedBefore(@Param("cutoff") LocalDateTime cutoff);
}

