package com.linkly;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.linkly.link.idgen.GeneratedLinkId;
import com.linkly.link.idgen.LinkIdGenerator;
import java.security.SecureRandom;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class DatabaseMigrationTest {

    private static final String JWT_SECRET = randomJwtSecret();
    private static final String IP_HASH_SALT = randomJwtSecret();

    @Container
    private static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void configureDatabase(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("linkly.id.scramble-key", () -> "12345678901234567");
        registry.add("linkly.auth.jwt-secret", () -> JWT_SECRET);
        registry.add("linkly.analytics.ip-hash-salt", () -> IP_HASH_SALT);
    }

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private LinkIdGenerator linkIdGenerator;

    @Test
    void flywayCreatesCoreTablesAndGeneratorUsesTheLinkSequence() {
        assertEquals(3, jdbcTemplate.queryForObject(
                "SELECT version::integer FROM flyway_schema_history WHERE success ORDER BY installed_rank DESC LIMIT 1",
                Integer.class));
        assertNotNull(jdbcTemplate.queryForObject("SELECT to_regclass('public.users')", String.class));
        assertNotNull(jdbcTemplate.queryForObject("SELECT to_regclass('public.links')", String.class));
        assertNotNull(jdbcTemplate.queryForObject("SELECT to_regclass('public.click_events')", String.class));
        assertNotNull(jdbcTemplate.queryForObject("SELECT to_regclass('public.link_daily_stats')", String.class));
        assertNotNull(jdbcTemplate.queryForObject("SELECT to_regclass('public.idx_clicks_time')", String.class));
        assertNotNull(jdbcTemplate.queryForObject("SELECT to_regclass('public.refresh_tokens')", String.class));
        assertNotNull(jdbcTemplate.queryForObject(
                "SELECT to_regclass('public.link_daily_referrer_stats')", String.class));
        assertNotNull(jdbcTemplate.queryForObject(
                "SELECT to_regclass('public.link_daily_browser_stats')", String.class));
        assertNotNull(jdbcTemplate.queryForObject(
                "SELECT to_regclass('public.link_daily_device_stats')", String.class));

        GeneratedLinkId generatedId = linkIdGenerator.next();

        assertEquals(1L, generatedId.id());
        assertEquals(7, generatedId.code().length());
    }

    private static String randomJwtSecret() {
        byte[] secret = new byte[32];
        new SecureRandom().nextBytes(secret);
        return Base64.getEncoder().encodeToString(secret);
    }
}
