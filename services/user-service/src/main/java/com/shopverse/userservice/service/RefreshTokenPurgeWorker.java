package com.shopverse.userservice.service;

import com.shopverse.userservice.repository.RefreshTokenRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Background worker executing automated scheduled cleanup of expired and revoked refresh tokens.
 * Retains tokens within a configurable retention window (default 14 days) for audit and reuse detection,
 * then purges older records in bounded batches to prevent unbounded table growth and transaction log bloat.
 */
@Component
@ConditionalOnProperty(name = "app.auth.cleanup.enabled", havingValue = "true", matchIfMissing = true)
public class RefreshTokenPurgeWorker {

    private static final Logger log = LoggerFactory.getLogger(RefreshTokenPurgeWorker.class);

    private final RefreshTokenRepository refreshTokenRepository;
    private final int retentionDays;
    private final int batchSize;

    public RefreshTokenPurgeWorker(
            RefreshTokenRepository refreshTokenRepository,
            @Value("${app.auth.cleanup.retention-days:14}") int retentionDays,
            @Value("${app.auth.cleanup.batch-size:500}") int batchSize) {
        this.refreshTokenRepository = refreshTokenRepository;
        this.retentionDays = retentionDays;
        this.batchSize = batchSize;
    }

    @Scheduled(cron = "${app.auth.cleanup.cron:0 0 3 * * ?}", zone = "${app.auth.cleanup.zone:UTC}")
    @Transactional
    public int purgeExpiredAndRevokedTokens() {
        try {
            LocalDateTime now = LocalDateTime.now();
            LocalDateTime cutoff = now.minusDays(retentionDays);
            log.info("Starting bounded refresh token cleanup worker. Retention cutoff: {}, Batch size: {}", cutoff, batchSize);

            int totalDeleted = 0;
            int maxBatches = 100; // Safeguard against runaway execution
            int batchCount = 0;

            while (batchCount < maxBatches) {
                List<Long> eligibleIds = refreshTokenRepository.findExpiredOrRevokedIdsBefore(
                        cutoff, PageRequest.of(0, batchSize));

                if (eligibleIds == null || eligibleIds.isEmpty()) {
                    break;
                }

                int deletedInBatch = refreshTokenRepository.deleteByIds(eligibleIds);
                totalDeleted += deletedInBatch;
                batchCount++;
                log.debug("Purged batch {} of {} expired/revoked refresh token records.", batchCount, deletedInBatch);

                if (eligibleIds.size() < batchSize) {
                    break;
                }
            }

            log.info("Completed refresh token cleanup worker. Successfully purged {} historical records across {} batches.", totalDeleted, batchCount);
            return totalDeleted;
        } catch (Exception e) {
            log.error("Error occurred during scheduled refresh token cleanup worker execution: {}", e.getMessage(), e);
            return 0;
        }
    }
}

