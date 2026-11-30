package com.linkly.redirect.controller;

import com.linkly.analytics.service.ClickRecorderService;
import com.linkly.redirect.cache.RedirectCacheEntry;
import com.linkly.redirect.service.RedirectService;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class RedirectController {

    private final RedirectService redirectService;
    private final ClickRecorderService clickRecorderService;
    private final Timer redirectLatency;

    public RedirectController(
            RedirectService redirectService,
            ClickRecorderService clickRecorderService,
            MeterRegistry meterRegistry) {
        this.redirectService = redirectService;
        this.clickRecorderService = clickRecorderService;
        this.redirectLatency = meterRegistry.timer("redirect.latency");
    }

    @GetMapping("/{code}")
    public ResponseEntity<?> redirect(@PathVariable String code, HttpServletRequest request) {
        Timer.Sample sample = Timer.start();
        try {
            RedirectCacheEntry entry = redirectService.find(code);
            if (!entry.found()) {
                return problem(HttpStatus.NOT_FOUND, "Short link not found");
            }
            if (entry.deletedAt() != null
                    || !entry.enabled()
                    || (entry.expiresAt() != null && !entry.expiresAt().isAfter(Instant.now()))) {
                return problem(HttpStatus.GONE, "Short link is no longer available");
            }
            clickRecorderService.record(entry.linkId(), request);
            return ResponseEntity.status(HttpStatus.FOUND)
                    .location(URI.create(entry.longUrl()))
                    .build();
        } finally {
            sample.stop(redirectLatency);
        }
    }

    private static ResponseEntity<ProblemDetail> problem(HttpStatus status, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(status.getReasonPhrase());
        return ResponseEntity.status(status).body(problem);
    }
}
