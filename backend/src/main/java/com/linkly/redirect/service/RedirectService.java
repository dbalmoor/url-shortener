package com.linkly.redirect.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.linkly.link.entity.Link;
import com.linkly.link.repository.LinkRepository;
import com.linkly.redirect.cache.RedirectCacheEntry;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class RedirectService {

    private static final String REDIS_KEY_PREFIX = "link:v2:";
    private static final String MISSING_MARKER = "__MISSING__";
    private static final Duration REDIS_TTL = Duration.ofHours(1);
    private static final Duration NEGATIVE_TTL = Duration.ofSeconds(30);

    private final Cache<String, RedirectCacheEntry> l1Cache;
    private final LinkRepository linkRepository;
    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final Counter l1Hits;
    private final Counter l2Hits;
    private final Counter misses;

    public RedirectService(
            @Qualifier("redirectL1Cache") Cache<String, RedirectCacheEntry> l1Cache,
            LinkRepository linkRepository,
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper,
            MeterRegistry meterRegistry) {
        this.l1Cache = l1Cache;
        this.linkRepository = linkRepository;
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.l1Hits = meterRegistry.counter("cache.hit", "level", "l1");
        this.l2Hits = meterRegistry.counter("cache.hit", "level", "l2");
        this.misses = meterRegistry.counter("cache.miss");
    }

    public RedirectCacheEntry find(String code) {
        RedirectCacheEntry cached = l1Cache.getIfPresent(code);
        if (cached != null) {
            l1Hits.increment();
            return cached;
        }
        return l1Cache.get(code, this::loadFromL2OrDatabase);
    }

    public void evictAfterCommit(String code) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                l1Cache.invalidate(code);
                redisTemplate.delete(redisKey(code));
            }
        });
    }

    private RedirectCacheEntry loadFromL2OrDatabase(String code) {
        String redisValue = redisTemplate.opsForValue().get(redisKey(code));
        if (redisValue != null) {
            l2Hits.increment();
            return deserialize(redisValue);
        }

        misses.increment();
        Optional<Link> link = linkRepository.findByCode(code);
        if (link.isEmpty()) {
            redisTemplate.opsForValue().set(redisKey(code), MISSING_MARKER, NEGATIVE_TTL);
            return RedirectCacheEntry.missing();
        }

        Link entity = link.get();
        RedirectCacheEntry entry = new RedirectCacheEntry(
                true,
                entity.getId(),
                entity.getLongUrl(),
                entity.getExpiresAt(),
                entity.isEnabled(),
                entity.getDeletedAt());
        redisTemplate.opsForValue().set(redisKey(code), serialize(entry), REDIS_TTL);
        return entry;
    }

    private RedirectCacheEntry deserialize(String value) {
        if (MISSING_MARKER.equals(value)) {
            return RedirectCacheEntry.missing();
        }
        try {
            return objectMapper.readValue(value, RedirectCacheEntry.class);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not read cached redirect entry", exception);
        }
    }

    private String serialize(RedirectCacheEntry entry) {
        try {
            return objectMapper.writeValueAsString(entry);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not cache redirect entry", exception);
        }
    }

    private static String redisKey(String code) {
        return REDIS_KEY_PREFIX + code;
    }
}
