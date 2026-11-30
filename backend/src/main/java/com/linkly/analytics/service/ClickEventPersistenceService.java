package com.linkly.analytics.service;

import com.linkly.analytics.entity.BrowserDevice;
import com.linkly.analytics.entity.ClassifiedClickEvent;
import com.linkly.analytics.entity.ClickEvent;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ClickEventPersistenceService {

    private final JdbcTemplate jdbcTemplate;
    private final UserAgentClassifier userAgentClassifier;
    private final AnalyticsRollupService rollupService;

    public ClickEventPersistenceService(
            JdbcTemplate jdbcTemplate,
            UserAgentClassifier userAgentClassifier,
            AnalyticsRollupService rollupService) {
        this.jdbcTemplate = jdbcTemplate;
        this.userAgentClassifier = userAgentClassifier;
        this.rollupService = rollupService;
    }

    @Transactional
    public void persistBatch(List<ClickEvent> events) {
        List<ClassifiedClickEvent> rows = events.stream()
                .map(event -> new ClassifiedClickEvent(event, userAgentClassifier.classify(event.userAgent())))
                .toList();

        jdbcTemplate.batchUpdate(
                """
                INSERT INTO click_events (link_id, clicked_at, ip_hash, referrer, browser, device)
                VALUES (?, ?, ?, ?, ?, ?)
                """,
                new BatchPreparedStatementSetter() {
                    @Override
                    public void setValues(PreparedStatement statement, int index) throws SQLException {
                        ClassifiedClickEvent row = rows.get(index);
                        ClickEvent event = row.event();
                        BrowserDevice client = row.client();
                        statement.setLong(1, event.linkId());
                        statement.setObject(2, OffsetDateTime.ofInstant(event.clickedAt(), ZoneOffset.UTC));
                        statement.setString(3, event.ipHash());
                        statement.setString(4, event.referrer());
                        statement.setString(5, client.browser());
                        statement.setString(6, client.device());
                    }

                    @Override
                    public int getBatchSize() {
                        return rows.size();
                    }
                });

        rollupService.addBatch(rows);
    }
}
