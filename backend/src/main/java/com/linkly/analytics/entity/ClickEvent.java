package com.linkly.analytics.entity;

import java.time.Instant;

public record ClickEvent(
        long linkId,
        Instant clickedAt,
        String ipHash,
        String referrer,
        String userAgent) {
}
