package com.linkly.analytics.service;

import com.linkly.analytics.entity.ClickEvent;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import org.springframework.stereotype.Service;

@Service
public class ClickRecorderService {

    private static final String UNKNOWN_ADDRESS = "unknown";
    private static final int MAX_REFERRER_LENGTH = 255;
    private static final int MAX_USER_AGENT_LENGTH = 512;

    private final ClickEventQueue queue;
    private final IpHasher ipHasher;

    public ClickRecorderService(ClickEventQueue queue, IpHasher ipHasher) {
        this.queue = queue;
        this.ipHasher = ipHasher;
    }

    public void record(long linkId, HttpServletRequest request) {
        String address = request.getRemoteAddr();
        String ipHash = ipHasher.hash(address == null || address.isBlank() ? UNKNOWN_ADDRESS : address);
        String referrer = limit(request.getHeader("Referer"), MAX_REFERRER_LENGTH);
        String userAgent = limit(request.getHeader("User-Agent"), MAX_USER_AGENT_LENGTH);
        queue.offer(new ClickEvent(linkId, Instant.now(), ipHash, referrer, userAgent));
    }

    private static String limit(String value, int maxLength) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
