package com.linkly.ratelimit.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.linkly.ratelimit.config.RateLimitProperties;
import com.linkly.ratelimit.config.RateLimitProperties.BucketPolicy;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.Locale;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;

@Service
public class RateLimitService {

    private static final String UNKNOWN_IP = "unknown";
    private static final String UNKNOWN_EMAIL = "<invalid-email>";
    private static final long NANOS_PER_SECOND = 1_000_000_000L;

    private final RateLimitProperties properties;
    private final Cache<BucketKey, Bucket> buckets;
    private final Counter linkCreateRejections;
    private final Counter registerRejections;
    private final Counter loginRejections;

    public RateLimitService(RateLimitProperties properties, MeterRegistry meterRegistry) {
        this.properties = properties;
        Duration maximumRefillPeriod = Stream.of(
                        properties.linkCreate().refillPeriod(),
                        properties.register().refillPeriod(),
                        properties.login().refillPeriod())
                .max(Duration::compareTo)
                .orElseThrow();
        this.buckets = Caffeine.newBuilder()
                .maximumSize(properties.bucketCacheSize())
                .expireAfterAccess(maximumRefillPeriod.multipliedBy(2))
                .build();
        this.linkCreateRejections = meterRegistry.counter("rate.limit.rejected", "endpoint", "link_create");
        this.registerRejections = meterRegistry.counter("rate.limit.rejected", "endpoint", "register");
        this.loginRejections = meterRegistry.counter("rate.limit.rejected", "endpoint", "login");
    }

    public RateLimitDecision consumeLinkCreate(long userId) {
        return consume(
                new BucketKey("link_create", null, Long.toString(userId)),
                properties.linkCreate(),
                linkCreateRejections);
    }

    public RateLimitDecision consumeRegister(String clientIp) {
        return consume(
                new BucketKey("register", normalizeIp(clientIp), null),
                properties.register(),
                registerRejections);
    }

    public RateLimitDecision consumeLogin(String clientIp, String email) {
        String normalizedEmail = email == null || email.isBlank()
                ? UNKNOWN_EMAIL
                : email.trim().toLowerCase(Locale.ROOT);
        return consume(
                new BucketKey("login", normalizeIp(clientIp), normalizedEmail),
                properties.login(),
                loginRejections);
    }

    private RateLimitDecision consume(BucketKey key, BucketPolicy policy, Counter rejectedRequests) {
        Bucket bucket = buckets.get(key, ignored -> createBucket(policy));
        ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);
        if (probe.isConsumed()) {
            return RateLimitDecision.permit();
        }
        rejectedRequests.increment();
        return new RateLimitDecision(false, retryAfterSeconds(probe.getNanosToWaitForRefill()));
    }

    private static Bucket createBucket(BucketPolicy policy) {
        Bandwidth limit = Bandwidth.builder()
                .capacity(policy.capacity())
                .refillGreedy(policy.refillTokens(), policy.refillPeriod())
                .build();
        return Bucket.builder().addLimit(limit).build();
    }

    private static String normalizeIp(String clientIp) {
        return clientIp == null || clientIp.isBlank() ? UNKNOWN_IP : clientIp;
    }

    private static long retryAfterSeconds(long nanos) {
        long seconds = nanos / NANOS_PER_SECOND;
        if (nanos % NANOS_PER_SECOND != 0) {
            seconds++;
        }
        return Math.max(1, seconds);
    }

    private record BucketKey(String endpoint, String clientIp, String identity) {
    }
}
