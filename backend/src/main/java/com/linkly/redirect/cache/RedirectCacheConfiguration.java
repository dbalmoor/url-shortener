package com.linkly.redirect.cache;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Expiry;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RedirectCacheConfiguration {

    private static final Duration L1_TTL = Duration.ofSeconds(60);
    private static final Duration NEGATIVE_TTL = Duration.ofSeconds(30);

    @Bean("redirectL1Cache")
    Cache<String, RedirectCacheEntry> redirectL1Cache() {
        return Caffeine.newBuilder()
                .maximumSize(10_000)
                .expireAfter(new Expiry<String, RedirectCacheEntry>() {
                    @Override
                    public long expireAfterCreate(
                            String key, RedirectCacheEntry value, long currentTime) {
                        return ttl(value);
                    }

                    @Override
                    public long expireAfterUpdate(
                            String key,
                            RedirectCacheEntry value,
                            long currentTime,
                            long currentDuration) {
                        return ttl(value);
                    }

                    @Override
                    public long expireAfterRead(
                            String key,
                            RedirectCacheEntry value,
                            long currentTime,
                            long currentDuration) {
                        return currentDuration;
                    }

                    private long ttl(RedirectCacheEntry value) {
                        return (value.found() ? L1_TTL : NEGATIVE_TTL).toNanos();
                    }
                })
                .build();
    }
}
