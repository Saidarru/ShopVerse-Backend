package com.shopverse.aiservice.config;

import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.TimeUnit;

@Configuration
@EnableCaching
public class CacheConfig {

    public static final String AI_RESPONSE_CACHE = "ai_response_cache";
    // Phase 3: Dedicated cache for bounded multi-turn conversation history
    public static final String AI_CONVERSATION_HISTORY_CACHE = "ai_conversation_history_cache";

    @Bean
    public CacheManager cacheManager() {
        // Phase 1 single-cache configuration commented out for Phase 3 multi-cache support:
        // CaffeineCacheManager cacheManager = new CaffeineCacheManager(AI_RESPONSE_CACHE);
        CaffeineCacheManager cacheManager = new CaffeineCacheManager(AI_RESPONSE_CACHE, AI_CONVERSATION_HISTORY_CACHE);
        cacheManager.setCaffeine(Caffeine.newBuilder()
                .maximumSize(1000)
                .expireAfterWrite(10, TimeUnit.MINUTES)
                .recordStats());
        return cacheManager;
    }
}
