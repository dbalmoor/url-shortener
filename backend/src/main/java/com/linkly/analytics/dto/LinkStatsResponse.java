package com.linkly.analytics.dto;

import java.time.LocalDate;
import java.util.List;

public record LinkStatsResponse(
        LocalDate from,
        LocalDate to,
        long totalClicks,
        List<DailyClick> daily,
        List<DimensionCount> referrers,
        List<DimensionCount> browsers,
        List<DimensionCount> devices) {

    public record DailyClick(LocalDate day, long clicks) {
    }

    public record DimensionCount(String name, long clicks) {
    }
}
