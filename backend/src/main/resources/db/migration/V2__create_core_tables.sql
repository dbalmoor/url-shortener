CREATE TABLE users (
    id BIGSERIAL PRIMARY KEY,
    email VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(100) NOT NULL,
    role VARCHAR(10) NOT NULL DEFAULT 'USER',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE SEQUENCE link_id_seq START WITH 1 INCREMENT BY 1;

CREATE TABLE links (
    id BIGINT PRIMARY KEY DEFAULT nextval('link_id_seq'),
    code VARCHAR(30) NOT NULL UNIQUE,
    long_url VARCHAR(2048) NOT NULL,
    user_id BIGINT NOT NULL REFERENCES users(id),
    enabled BOOLEAN NOT NULL DEFAULT true,
    deleted_at TIMESTAMPTZ,
    expires_at TIMESTAMPTZ,
    click_count BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
ALTER SEQUENCE link_id_seq OWNED BY links.id;
CREATE INDEX idx_links_user_created ON links (user_id, created_at DESC);

CREATE TABLE click_events (
    id BIGSERIAL PRIMARY KEY,
    link_id BIGINT NOT NULL REFERENCES links(id),
    clicked_at TIMESTAMPTZ NOT NULL,
    ip_hash CHAR(64) NOT NULL,
    referrer VARCHAR(255),
    browser VARCHAR(40),
    device VARCHAR(20)
);
CREATE INDEX idx_clicks_link_time ON click_events (link_id, clicked_at);

CREATE TABLE link_daily_stats (
    link_id BIGINT NOT NULL REFERENCES links(id),
    day DATE NOT NULL,
    clicks BIGINT NOT NULL,
    PRIMARY KEY (link_id, day)
);

CREATE TABLE refresh_tokens (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id),
    token_hash CHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMPTZ NOT NULL,
    revoked BOOLEAN NOT NULL DEFAULT false
);
