package com.linkly.ratelimit.config;

import java.time.Duration;
import java.util.Objects;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "linkly.rate-limit")
public record RateLimitProperties(
        long bucketCacheSize,
        BucketPolicy linkCreate,
        BucketPolicy register,
        BucketPolicy login) {

    public RateLimitProperties {
        if (bucketCacheSize < 1) {
            throw new IllegalArgumentException("Rate limit bucket cache size must be positive");
        }
        validate("linkCreate", linkCreate);
        validate("register", register);
        validate("login", login);
    }

    private static void validate(String name, BucketPolicy policy) {
        Objects.requireNonNull(policy, name + " rate limit configuration is required");
        if (policy.capacity() < 1 || policy.refillTokens() < 1
                || policy.refillPeriod() == null
                || policy.refillPeriod().isZero()
                || policy.refillPeriod().isNegative()) {
            throw new IllegalArgumentException(name + " rate limit configuration must be positive");
        }
    }

    public record BucketPolicy(long capacity, long refillTokens, Duration refillPeriod) {
    }
}
