package com.linkly.redirect.cache;

import java.time.Instant;

public record RedirectCacheEntry(
        boolean found,
        Long linkId,
        String longUrl,
        Instant expiresAt,
        boolean enabled,
        Instant deletedAt) {

    public static RedirectCacheEntry missing() {
        return new RedirectCacheEntry(false, null, null, null, false, null);
    }
}
