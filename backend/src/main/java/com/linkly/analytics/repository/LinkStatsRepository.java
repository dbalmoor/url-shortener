package com.linkly.analytics.repository;

import com.linkly.analytics.dto.LinkStatsResponse.DailyClick;
import com.linkly.analytics.dto.LinkStatsResponse.DimensionCount;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class LinkStatsRepository {

    private final JdbcTemplate jdbcTemplate;

    public LinkStatsRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<DailyClick> findDailyClicks(long linkId, LocalDate from, LocalDate to) {
        Map<LocalDate, Long> counts = new TreeMap<>();
        jdbcTemplate.query(
                """
                SELECT day, clicks FROM link_daily_stats
                WHERE link_id = ? AND day BETWEEN ? AND ?
                """,
                (resultSet, rowNumber) ->
                        Map.entry(resultSet.getDate("day").toLocalDate(), resultSet.getLong("clicks")),
                linkId,
                Date.valueOf(from),
                Date.valueOf(to))
                .forEach(entry -> counts.put(entry.getKey(), entry.getValue()));

        List<DailyClick> daily = new ArrayList<>();
        for (LocalDate day = from; !day.isAfter(to); day = day.plusDays(1)) {
            daily.add(new DailyClick(day, counts.getOrDefault(day, 0L)));
        }
        return List.copyOf(daily);
    }

    public List<DimensionCount> findReferrers(long linkId, LocalDate from, LocalDate to) {
        return findDimensionCounts(
                "link_daily_referrer_stats", "referrer", linkId, from, to);
    }

    public List<DimensionCount> findBrowsers(long linkId, LocalDate from, LocalDate to) {
        return findDimensionCounts(
                "link_daily_browser_stats", "browser", linkId, from, to);
    }

    public List<DimensionCount> findDevices(long linkId, LocalDate from, LocalDate to) {
        return findDimensionCounts(
                "link_daily_device_stats", "device", linkId, from, to);
    }

    private List<DimensionCount> findDimensionCounts(
            String table, String dimension, long linkId, LocalDate from, LocalDate to) {
        String sql = "SELECT " + dimension + " AS name, sum(clicks) AS clicks FROM " + table
                + " WHERE link_id = ? AND day BETWEEN ? AND ? GROUP BY " + dimension
                + " ORDER BY clicks DESC, name ASC LIMIT 20";
        return jdbcTemplate.query(
                sql,
                (resultSet, rowNumber) ->
                        new DimensionCount(resultSet.getString("name"), resultSet.getLong("clicks")),
                linkId,
                Date.valueOf(from),
                Date.valueOf(to));
    }
}
