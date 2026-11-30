package com.linkly.analytics.controller;

import com.linkly.analytics.dto.LinkStatsResponse;
import com.linkly.analytics.service.LinkStatsService;
import com.linkly.auth.security.AuthenticatedUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/links/{code}/stats")
@Tag(name = "Analytics")
public class LinkStatsController {

    private final LinkStatsService statsService;

    public LinkStatsController(LinkStatsService statsService) {
        this.statsService = statsService;
    }

    @GetMapping
    @Operation(summary = "Get click analytics for one of your links")
    public LinkStatsResponse getStats(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable String code,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return statsService.getStats(user.userId(), code, from, to);
    }
}
