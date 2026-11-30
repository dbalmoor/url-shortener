package com.linkly.analytics.service;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class AnalyticsMaintenanceScheduler {

    private final AnalyticsRollupService rollupService;

    public AnalyticsMaintenanceScheduler(AnalyticsRollupService rollupService) {
        this.rollupService = rollupService;
    }

    @Scheduled(fixedDelayString = "${linkly.analytics.rollup-interval-ms:600000}")
    public void rollupRecentEvents() {
        rollupService.rollupRecentEvents();
    }

    @Scheduled(cron = "0 0 3 * * *", zone = "UTC")
    public void rollupAndDeleteExpiredEvents() {
        rollupService.rollupAndDeleteExpiredEvents();
    }
}
