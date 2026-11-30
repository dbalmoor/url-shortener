package com.linkly.link.dto;

import com.linkly.link.entity.Link;
import java.time.Instant;

public record LinkResponse(
        String code,
        String longUrl,
        boolean enabled,
        Instant expiresAt,
        long clickCount,
        Instant createdAt) {

    public static LinkResponse from(Link link) {
        return new LinkResponse(
                link.getCode(),
                link.getLongUrl(),
                link.isEnabled(),
                link.getExpiresAt(),
                link.getClickCount(),
                link.getCreatedAt());
    }
}
