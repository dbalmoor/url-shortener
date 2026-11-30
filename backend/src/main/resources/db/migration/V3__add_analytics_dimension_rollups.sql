CREATE INDEX idx_clicks_time ON click_events (clicked_at);

CREATE TABLE link_daily_referrer_stats (
    link_id BIGINT NOT NULL REFERENCES links(id),
    day DATE NOT NULL,
    referrer VARCHAR(255) NOT NULL,
    clicks BIGINT NOT NULL CHECK (clicks >= 0),
    PRIMARY KEY (link_id, day, referrer)
);

CREATE TABLE link_daily_browser_stats (
    link_id BIGINT NOT NULL REFERENCES links(id),
    day DATE NOT NULL,
    browser VARCHAR(40) NOT NULL,
    clicks BIGINT NOT NULL CHECK (clicks >= 0),
    PRIMARY KEY (link_id, day, browser)
);

CREATE TABLE link_daily_device_stats (
    link_id BIGINT NOT NULL REFERENCES links(id),
    day DATE NOT NULL,
    device VARCHAR(20) NOT NULL,
    clicks BIGINT NOT NULL CHECK (clicks >= 0),
    PRIMARY KEY (link_id, day, device)
);
