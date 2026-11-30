package com.linkly.analytics.service;

import com.linkly.analytics.entity.BrowserDevice;
import com.linkly.analytics.entity.ClassifiedClickEvent;
import com.linkly.analytics.entity.ClickEvent;
import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AnalyticsRollupService {

    private static final String DAILY_TOTALS_SQL = """
            INSERT INTO link_daily_stats (link_id, day, clicks)
            SELECT link_id, timezone('UTC', clicked_at)::date, count(*)
            FROM click_events
            %s
            GROUP BY link_id, timezone('UTC', clicked_at)::date
            ON CONFLICT (link_id, day) DO UPDATE SET clicks = EXCLUDED.clicks
            """;

    private static final String DAILY_REFERRERS_SQL = """
            INSERT INTO link_daily_referrer_stats (link_id, day, referrer, clicks)
            SELECT link_id, timezone('UTC', clicked_at)::date,
                   coalesce(nullif(referrer, ''), '(direct)'), count(*)
            FROM click_events
            %s
            GROUP BY link_id, timezone('UTC', clicked_at)::date,
                     coalesce(nullif(referrer, ''), '(direct)')
            ON CONFLICT (link_id, day, referrer) DO UPDATE SET clicks = EXCLUDED.clicks
            """;

    private static final String DAILY_BROWSERS_SQL = """
            INSERT INTO link_daily_browser_stats (link_id, day, browser, clicks)
            SELECT link_id, timezone('UTC', clicked_at)::date, coalesce(nullif(browser, ''), 'Unknown'), count(*)
            FROM click_events
            %s
            GROUP BY link_id, timezone('UTC', clicked_at)::date,
                     coalesce(nullif(browser, ''), 'Unknown')
            ON CONFLICT (link_id, day, browser) DO UPDATE SET clicks = EXCLUDED.clicks
            """;

    private static final String DAILY_DEVICES_SQL = """
            INSERT INTO link_daily_device_stats (link_id, day, device, clicks)
            SELECT link_id, timezone('UTC', clicked_at)::date, coalesce(nullif(device, ''), 'unknown'), count(*)
            FROM click_events
            %s
            GROUP BY link_id, timezone('UTC', clicked_at)::date,
                     coalesce(nullif(device, ''), 'unknown')
            ON CONFLICT (link_id, day, device) DO UPDATE SET clicks = EXCLUDED.clicks
            """;

    private static final String CLICKED_RANGE_FILTER = "WHERE clicked_at >= ? AND clicked_at < ?";
    private static final String DAILY_TOTALS_IN_RANGE_SQL = DAILY_TOTALS_SQL.formatted(CLICKED_RANGE_FILTER);
    private static final String DAILY_REFERRERS_IN_RANGE_SQL = DAILY_REFERRERS_SQL.formatted(CLICKED_RANGE_FILTER);
    private static final String DAILY_BROWSERS_IN_RANGE_SQL = DAILY_BROWSERS_SQL.formatted(CLICKED_RANGE_FILTER);
    private static final String DAILY_DEVICES_IN_RANGE_SQL = DAILY_DEVICES_SQL.formatted(CLICKED_RANGE_FILTER);
    private static final String INCREMENT_TOTALS_SQL = """
            INSERT INTO link_daily_stats (link_id, day, clicks) VALUES (?, ?, ?)
            ON CONFLICT (link_id, day)
            DO UPDATE SET clicks = link_daily_stats.clicks + EXCLUDED.clicks
            """;
    private static final String INCREMENT_REFERRERS_SQL = """
            INSERT INTO link_daily_referrer_stats (link_id, day, referrer, clicks) VALUES (?, ?, ?, ?)
            ON CONFLICT (link_id, day, referrer)
            DO UPDATE SET clicks = link_daily_referrer_stats.clicks + EXCLUDED.clicks
            """;
    private static final String INCREMENT_BROWSERS_SQL = """
            INSERT INTO link_daily_browser_stats (link_id, day, browser, clicks) VALUES (?, ?, ?, ?)
            ON CONFLICT (link_id, day, browser)
            DO UPDATE SET clicks = link_daily_browser_stats.clicks + EXCLUDED.clicks
            """;
    private static final String INCREMENT_DEVICES_SQL = """
            INSERT INTO link_daily_device_stats (link_id, day, device, clicks) VALUES (?, ?, ?, ?)
            ON CONFLICT (link_id, day, device)
            DO UPDATE SET clicks = link_daily_device_stats.clicks + EXCLUDED.clicks
            """;
    private static final String INCREMENT_LINK_COUNTS_SQL =
            "UPDATE links SET click_count = click_count + ? WHERE id = ?";

    private final JdbcTemplate jdbcTemplate;

    public AnalyticsRollupService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public void addBatch(List<ClassifiedClickEvent> events) {
        Map<DailyKey, Long> totals = new HashMap<>();
        Map<DimensionKey, Long> referrers = new HashMap<>();
        Map<DimensionKey, Long> browsers = new HashMap<>();
        Map<DimensionKey, Long> devices = new HashMap<>();
        Map<Long, Long> links = new HashMap<>();

        for (ClassifiedClickEvent classifiedEvent : events) {
            ClickEvent event = classifiedEvent.event();
            BrowserDevice client = classifiedEvent.client();
            LocalDate day = event.clickedAt().atZone(ZoneOffset.UTC).toLocalDate();
            totals.merge(new DailyKey(event.linkId(), day), 1L, Long::sum);
            referrers.merge(
                    new DimensionKey(event.linkId(), day, normalized(event.referrer(), "(direct)")),
                    1L,
                    Long::sum);
            browsers.merge(
                    new DimensionKey(event.linkId(), day, normalized(client.browser(), "Unknown")),
                    1L,
                    Long::sum);
            devices.merge(
                    new DimensionKey(event.linkId(), day, normalized(client.device(), "unknown")),
                    1L,
                    Long::sum);
            links.merge(event.linkId(), 1L, Long::sum);
        }

        batchUpdate(INCREMENT_TOTALS_SQL, totals.entrySet().stream()
                .map(entry -> new Object[] {
                    entry.getKey().linkId(), Date.valueOf(entry.getKey().day()), entry.getValue()
                })
                .toList());
        batchUpdate(INCREMENT_REFERRERS_SQL, referrers.entrySet().stream()
                .map(entry -> new Object[] {
                    entry.getKey().linkId(),
                    Date.valueOf(entry.getKey().day()),
                    entry.getKey().dimension(),
                    entry.getValue()
                })
                .toList());
        batchUpdate(INCREMENT_BROWSERS_SQL, browsers.entrySet().stream()
                .map(entry -> new Object[] {
                    entry.getKey().linkId(),
                    Date.valueOf(entry.getKey().day()),
                    entry.getKey().dimension(),
                    entry.getValue()
                })
                .toList());
        batchUpdate(INCREMENT_DEVICES_SQL, devices.entrySet().stream()
                .map(entry -> new Object[] {
                    entry.getKey().linkId(),
                    Date.valueOf(entry.getKey().day()),
                    entry.getKey().dimension(),
                    entry.getValue()
                })
                .toList());
        batchUpdate(INCREMENT_LINK_COUNTS_SQL, links.entrySet().stream()
                .map(entry -> new Object[] {entry.getValue(), entry.getKey()})
                .toList());
    }

    @Transactional
    public void rollupRecentEvents() {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        LocalDate start = today.minusDays(30);
        LocalDate endExclusive = today.plusDays(1);
        rollupRange(start, endExclusive);
        refreshLinkClickCounts();
    }

    @Transactional
    public int rollupAndDeleteExpiredEvents() {
        Instant cutoff = Instant.now().minusSeconds(30L * 24 * 60 * 60);
        OffsetDateTime threshold = OffsetDateTime.ofInstant(cutoff, ZoneOffset.UTC);
        Date earliestExpiredDay = jdbcTemplate.queryForObject(
                """
                SELECT min((clicked_at AT TIME ZONE 'UTC')::date)
                FROM click_events
                WHERE clicked_at < ?
                """,
                Date.class,
                threshold);
        if (earliestExpiredDay != null) {
            rollupRange(earliestExpiredDay.toLocalDate(), LocalDate.now(ZoneOffset.UTC).plusDays(1));
            refreshLinkClickCounts();
        }
        int deleted = jdbcTemplate.update(
                "DELETE FROM click_events WHERE clicked_at < ?",
                threshold);
        LocalDate firstRetainedDay = LocalDate.now(ZoneOffset.UTC).minusDays(89);
        jdbcTemplate.update("DELETE FROM link_daily_referrer_stats WHERE day < ?", firstRetainedDay);
        jdbcTemplate.update("DELETE FROM link_daily_browser_stats WHERE day < ?", firstRetainedDay);
        jdbcTemplate.update("DELETE FROM link_daily_device_stats WHERE day < ?", firstRetainedDay);
        return deleted;
    }

    private void rollupRange(LocalDate start, LocalDate endExclusive) {
        var startTimestamp = start.atStartOfDay(ZoneOffset.UTC).toOffsetDateTime();
        var endTimestamp = endExclusive.atStartOfDay(ZoneOffset.UTC).toOffsetDateTime();
        jdbcTemplate.update(DAILY_TOTALS_IN_RANGE_SQL, startTimestamp, endTimestamp);
        jdbcTemplate.update(DAILY_REFERRERS_IN_RANGE_SQL, startTimestamp, endTimestamp);
        jdbcTemplate.update(DAILY_BROWSERS_IN_RANGE_SQL, startTimestamp, endTimestamp);
        jdbcTemplate.update(DAILY_DEVICES_IN_RANGE_SQL, startTimestamp, endTimestamp);
    }

    private void refreshLinkClickCounts() {
        jdbcTemplate.update("""
                UPDATE links AS link
                SET click_count = (
                    SELECT coalesce(sum(stats.clicks), 0)
                    FROM link_daily_stats AS stats
                    WHERE stats.link_id = link.id
                )
                """);
    }

    private void batchUpdate(String sql, List<Object[]> rows) {
        if (!rows.isEmpty()) {
            jdbcTemplate.batchUpdate(sql, rows);
        }
    }

    private static String normalized(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    private record DailyKey(long linkId, LocalDate day) {
    }

    private record DimensionKey(long linkId, LocalDate day, String dimension) {
    }
}
