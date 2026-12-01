package com.linkly.link;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.linkly.auth.dto.AuthTokens;
import com.linkly.auth.dto.LoginRequest;
import com.linkly.auth.dto.RegisterRequest;
import com.linkly.analytics.service.AnalyticsRollupService;
import com.linkly.link.dto.CreateLinkRequest;
import com.linkly.redirect.cache.RedirectCacheEntry;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import io.micrometer.core.instrument.MeterRegistry;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@AutoConfigureMockMvc
@AutoConfigureObservability
@Testcontainers(disabledWithoutDocker = true)
class LinkIntegrationTest {

    private static final String JWT_SECRET = randomJwtSecret();
    private static final String IP_HASH_SALT = randomJwtSecret();
    private static final String PASSWORD = "correct-horse-battery";

    @Container
    private static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:16-alpine");

    @Container
    private static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7-alpine")).withExposedPorts(6379);

    @DynamicPropertySource
    static void configureDatabase(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        registry.add("linkly.id.scramble-key", () -> "12345678901234567");
        registry.add("linkly.auth.jwt-secret", () -> JWT_SECRET);
        registry.add("linkly.analytics.ip-hash-salt", () -> IP_HASH_SALT);
        registry.add("linkly.link.own-host", () -> "localhost");
        registry.add("linkly.rate-limit.link-create.capacity", () -> 1000);
        registry.add("linkly.rate-limit.link-create.refill-tokens", () -> 1000);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private MeterRegistry meterRegistry;

    @Autowired
    private AnalyticsRollupService analyticsRollupService;

    @Autowired
    @Qualifier("redirectL1Cache")
    private Cache<String, RedirectCacheEntry> redirectL1Cache;

    @Test
    void createsGeneratedAndCustomLinksAndRejectsDuplicateAliases() throws Exception {
        String token = tokenFor(uniqueEmail());

        MvcResult generatedResult = mockMvc.perform(post("/api/links")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new CreateLinkRequest("https://8.8.8.8/path", null, null))))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode generatedResponse = objectMapper.readTree(generatedResult.getResponse().getContentAsString());
        assertEquals(7, generatedResponse.get("code").asText().length());
        assertEquals("https://8.8.8.8/path", generatedResponse.get("longUrl").asText());

        MvcResult customResult = createLink(token, "https://1.1.1.1/", "my-custom", null)
                .andExpect(status().isCreated())
                .andReturn();
        assertEquals(
                "my-custom",
                objectMapper.readTree(customResult.getResponse().getContentAsString()).get("code").asText());

        createLink(token, "https://9.9.9.9/", "my-custom", null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void validatesUrlAliasAndExpiryOnCreate() throws Exception {
        String token = tokenFor(uniqueEmail());

        createLink(token, "http://127.0.0.1/", null, null).andExpect(status().isBadRequest());
        createLink(token, "ftp://8.8.8.8/", null, null).andExpect(status().isBadRequest());
        createLink(token, "https://8.8.8.8/", "api", null).andExpect(status().isBadRequest());
        createLink(token, "https://8.8.8.8/", "xy", null).andExpect(status().isBadRequest());
        createLink(token, "https://8.8.8.8/", null, Instant.now().minusSeconds(1))
                .andExpect(status().isBadRequest());
    }

    @Test
    void listsWithPaginationSearchAndSupportedSorts() throws Exception {
        String token = tokenFor(uniqueEmail());
        createLink(token, "https://8.8.8.8/alpha", "alpha-link", null).andExpect(status().isCreated());
        createLink(token, "https://1.1.1.1/beta", "beta-link", null).andExpect(status().isCreated());
        createLink(token, "https://9.9.9.9/alpha", "another-alpha", null).andExpect(status().isCreated());

        mockMvc.perform(get("/api/links")
                        .header("Authorization", bearer(token))
                        .param("page", "0")
                        .param("size", "2")
                        .param("sort", "createdAt,desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2));

        mockMvc.perform(get("/api/links")
                        .header("Authorization", bearer(token))
                        .param("q", "ALPHA")
                        .param("sort", "clickCount,asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2));

        mockMvc.perform(get("/api/links")
                        .header("Authorization", bearer(token))
                        .param("sort", "user.passwordHash"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void ownersCanReadAndUpdateOnlyTheirOwnLinks() throws Exception {
        String ownerToken = tokenFor(uniqueEmail());
        String otherToken = tokenFor(uniqueEmail());
        MvcResult created = createLink(ownerToken, "https://8.8.8.8/original", "owned-link", null)
                .andExpect(status().isCreated())
                .andReturn();
        String code = objectMapper.readTree(created.getResponse().getContentAsString()).get("code").asText();

        mockMvc.perform(get("/api/links/{code}", code).header("Authorization", bearer(ownerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(code));

        mockMvc.perform(get("/api/links/{code}", code).header("Authorization", bearer(otherToken)))
                .andExpect(status().isNotFound());

        mockMvc.perform(patch("/api/links/{code}", code)
                        .header("Authorization", bearer(otherToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"longUrl\":\"https://1.1.1.1/stolen\"}"))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/links/{code}", code).header("Authorization", bearer(otherToken)))
                .andExpect(status().isNotFound());
    }

    @Test
    void patchCanClearExpiryAndSoftDeleteReservesCode() throws Exception {
        String token = tokenFor(uniqueEmail());
        Instant expiry = Instant.now().plusSeconds(3600);
        MvcResult created = createLink(token, "https://8.8.8.8/before", "editable-link", expiry)
                .andExpect(status().isCreated())
                .andReturn();
        String code = objectMapper.readTree(created.getResponse().getContentAsString()).get("code").asText();

        mockMvc.perform(patch("/api/links/{code}", code)
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expiresAt\":null,\"longUrl\":\"https://1.1.1.1/after\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.expiresAt").value(nullValue()))
                .andExpect(jsonPath("$.longUrl").value("https://1.1.1.1/after"));

        mockMvc.perform(patch("/api/links/{code}", code)
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expiresAt\":\"2000-01-01T00:00:00Z\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(delete("/api/links/{code}", code).header("Authorization", bearer(token)))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/links/{code}", code).header("Authorization", bearer(token)))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/links")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new CreateLinkRequest("https://9.9.9.9/", code, null))))
                .andExpect(status().isConflict());
    }

    @Test
    void concurrentRequestsWithSameAliasHaveExactlyOneWinner() throws Exception {
        String token = tokenFor(uniqueEmail());
        int requestCount = 50;
        ExecutorService executor = Executors.newFixedThreadPool(requestCount);
        CountDownLatch ready = new CountDownLatch(requestCount);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> results = new ArrayList<>();

        try {
            for (int i = 0; i < requestCount; i++) {
                int requestNumber = i;
                results.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    MvcResult result = createLink(token, "https://8.8.8.8/concurrent-" + requestNumber, "race-alias", null)
                            .andReturn();
                    return result.getResponse().getStatus();
                }));
            }

            ready.await();
            start.countDown();
            int created = 0;
            int conflicts = 0;
            for (Future<Integer> result : results) {
                int statusCode = result.get();
                if (statusCode == 201) {
                    created++;
                } else if (statusCode == 409) {
                    conflicts++;
                }
            }
            assertEquals(1, created);
            assertEquals(requestCount - 1, conflicts);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void apiRequiresAccessToken() throws Exception {
        mockMvc.perform(get("/api/links"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void redirectsThroughL1AndL2AndRecordsCacheMetrics() throws Exception {
        String token = tokenFor(uniqueEmail());
        String code = createdCode(token, "https://example.com/redirect-cache", "redirect-cache");
        double l1Before = meterRegistry.counter("cache.hit", "level", "l1").count();
        double l2Before = meterRegistry.counter("cache.hit", "level", "l2").count();
        double missesBefore = meterRegistry.counter("cache.miss").count();

        mockMvc.perform(get("/{code}", code))
                .andExpect(status().isFound())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Location", "https://example.com/redirect-cache"));
        assertEquals(missesBefore + 1, meterRegistry.counter("cache.miss").count());

        mockMvc.perform(get("/{code}", code)).andExpect(status().isFound());
        assertEquals(l1Before + 1, meterRegistry.counter("cache.hit", "level", "l1").count());

        redirectL1Cache.invalidate(code);
        mockMvc.perform(get("/{code}", code))
                .andExpect(status().isFound())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Location", "https://example.com/redirect-cache"));
        assertEquals(l2Before + 1, meterRegistry.counter("cache.hit", "level", "l2").count());
        assertEquals(missesBefore + 1, meterRegistry.counter("cache.miss").count());
        mockMvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("cache_hit_total{level=\"l1\"}")))
                .andExpect(content().string(containsString("cache_hit_total{level=\"l2\"}")))
                .andExpect(content().string(containsString("cache_miss_total")))
                .andExpect(content().string(containsString("redirect_latency_seconds_count")));
    }

    @Test
    void cachesUnknownCodesAndReturnsProblemDetailNotFound() throws Exception {
        double missesBefore = meterRegistry.counter("cache.miss").count();
        double l1Before = meterRegistry.counter("cache.hit", "level", "l1").count();

        mockMvc.perform(get("/{code}", "unknown-link"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
        mockMvc.perform(get("/{code}", "unknown-link"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));

        assertEquals(missesBefore + 1, meterRegistry.counter("cache.miss").count());
        assertEquals(l1Before + 1, meterRegistry.counter("cache.hit", "level", "l1").count());
    }

    @Test
    void creatingPreviouslyMissingAliasEvictsNegativeCache() throws Exception {
        mockMvc.perform(get("/{code}", "negative-alias"))
                .andExpect(status().isNotFound());

        String token = tokenFor(uniqueEmail());
        String code = createdCode(token, "https://example.com/created-after-miss", "negative-alias");

        mockMvc.perform(get("/{code}", code))
                .andExpect(status().isFound())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Location", "https://example.com/created-after-miss"));
    }

    @Test
    void expiredAndDisabledLinksReturnGone() throws Exception {
        String token = tokenFor(uniqueEmail());
        String expiredCode = createdCode(
                token, "https://example.com/expired", "expired-link", Instant.now().plusSeconds(3600));
        jdbcTemplate.update("UPDATE links SET expires_at = now() - interval '1 minute' WHERE code = ?", expiredCode);

        mockMvc.perform(get("/{code}", expiredCode))
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.status").value(410));

        String disabledCode = createdCode(token, "https://example.com/disabled", "disabled-link");
        mockMvc.perform(patch("/api/links/{code}", disabledCode)
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":false}"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/{code}", disabledCode))
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.status").value(410));
    }

    @Test
    void deletedLinksReturnGoneAfterCacheInvalidation() throws Exception {
        String token = tokenFor(uniqueEmail());
        String code = createdCode(token, "https://example.com/deleted", "deleted-link");

        mockMvc.perform(get("/{code}", code)).andExpect(status().isFound());
        mockMvc.perform(delete("/api/links/{code}", code).header("Authorization", bearer(token)))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/{code}", code))
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.status").value(410));
    }

    @Test
    void updateEvictsL1AndL2Entries() throws Exception {
        String token = tokenFor(uniqueEmail());
        String code = createdCode(token, "https://example.com/before-update", "update-cache");
        mockMvc.perform(get("/{code}", code))
                .andExpect(status().isFound())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Location", "https://example.com/before-update"));

        mockMvc.perform(patch("/api/links/{code}", code)
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"longUrl\":\"https://example.com/after-update\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/{code}", code))
                .andExpect(status().isFound())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Location", "https://example.com/after-update"));
    }

    @Test
    void recordsRedirectClicksAndReturnsOwnerScopedNinetyDayAnalytics() throws Exception {
        String ownerToken = tokenFor(uniqueEmail());
        String otherToken = tokenFor(uniqueEmail());
        String code = createdCode(ownerToken, "https://8.8.8.8/analytics", "analytics-link");
        LocalDate today = LocalDate.now(ZoneOffset.UTC);

        for (int click = 0; click < 2; click++) {
            mockMvc.perform(get("/{code}", code)
                            .with(request -> {
                                request.setRemoteAddr("203.0.113.17");
                                return request;
                            })
                            .header("Referer", "https://example.org/source")
                            .header(
                                    "User-Agent",
                                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
                                            + "AppleWebKit/537.36 (KHTML, like Gecko) "
                                            + "Chrome/120.0.0.0 Safari/537.36"))
                    .andExpect(status().isFound());
        }

        long linkId = jdbcTemplate.queryForObject("SELECT id FROM links WHERE code = ?", Long.class, code);
        awaitClickCount(linkId, 2);
        String storedIpHash = jdbcTemplate.queryForObject(
                "SELECT ip_hash FROM click_events WHERE link_id = ? ORDER BY id LIMIT 1", String.class, linkId);
        assertEquals(64, storedIpHash.length());
        assertNotEquals("203.0.113.17", storedIpHash);
        assertEquals(
                0,
                jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM click_events WHERE link_id = ? AND ip_hash = ?",
                        Integer.class,
                        linkId,
                        "203.0.113.17"));

        mockMvc.perform(get("/api/links/{code}/stats", code)
                        .header("Authorization", bearer(ownerToken))
                        .param("from", today.toString())
                        .param("to", today.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value(today.toString()))
                .andExpect(jsonPath("$.to").value(today.toString()))
                .andExpect(jsonPath("$.totalClicks").value(2))
                .andExpect(jsonPath("$.daily[0].clicks").value(2))
                .andExpect(jsonPath("$.referrers[0].name").value("https://example.org/source"))
                .andExpect(jsonPath("$.referrers[0].clicks").value(2))
                .andExpect(jsonPath("$.browsers").isNotEmpty())
                .andExpect(jsonPath("$.devices").isNotEmpty());

        mockMvc.perform(get("/api/links/{code}/stats", code)
                        .header("Authorization", bearer(otherToken)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));

        mockMvc.perform(get("/api/links/{code}/stats", code)
                        .header("Authorization", bearer(ownerToken))
                        .param("from", today.minusDays(90).toString())
                        .param("to", today.toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void rollsUpExpiredEventsBeforeDeletingThemAndIsIdempotent() throws Exception {
        String token = tokenFor(uniqueEmail());
        String code = createdCode(token, "https://8.8.8.8/old-analytics", "old-analytics");
        long linkId = jdbcTemplate.queryForObject("SELECT id FROM links WHERE code = ?", Long.class, code);
        LocalDate oldDay = LocalDate.now(ZoneOffset.UTC).minusDays(45);
        Instant clickedAt = oldDay.atTime(12, 0).toInstant(ZoneOffset.UTC);
        jdbcTemplate.update(
                """
                INSERT INTO click_events (link_id, clicked_at, ip_hash, referrer, browser, device)
                VALUES (?, ?, ?, ?, ?, ?)
                """,
                linkId,
                OffsetDateTime.ofInstant(clickedAt, ZoneOffset.UTC),
                "a".repeat(64),
                "https://old.example/",
                "Firefox",
                "desktop");

        assertEquals(1, analyticsRollupService.rollupAndDeleteExpiredEvents());
        assertEquals(0, analyticsRollupService.rollupAndDeleteExpiredEvents());
        assertEquals(
                1L,
                jdbcTemplate.queryForObject(
                        "SELECT clicks FROM link_daily_stats WHERE link_id = ? AND day = ?",
                        Long.class,
                        linkId,
                        java.sql.Date.valueOf(oldDay)));
        assertEquals(
                1L,
                jdbcTemplate.queryForObject(
                        """
                        SELECT clicks FROM link_daily_referrer_stats
                        WHERE link_id = ? AND day = ? AND referrer = ?
                        """,
                        Long.class,
                        linkId,
                        java.sql.Date.valueOf(oldDay),
                        "https://old.example/"));
        assertEquals(
                0,
                jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM click_events WHERE link_id = ?", Integer.class, linkId));
    }

    private String createdCode(String token, String longUrl, String alias) throws Exception {
        return createdCode(token, longUrl, alias, null);
    }

    private String createdCode(String token, String longUrl, String alias, Instant expiresAt) throws Exception {
        MvcResult result = createLink(token, longUrl, alias, expiresAt)
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("code").asText();
    }

    private String tokenFor(String email) throws Exception {
        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new RegisterRequest(email, PASSWORD))))
                .andExpect(status().isCreated());
        MvcResult login = mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new LoginRequest(email, PASSWORD))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readValue(login.getResponse().getContentAsString(), AuthTokens.class).accessToken();
    }

    private org.springframework.test.web.servlet.ResultActions createLink(
            String token,
            String longUrl,
            String alias,
            Instant expiresAt) throws Exception {
        return mockMvc.perform(post("/api/links")
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(new CreateLinkRequest(longUrl, alias, expiresAt))));
    }

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    private static String uniqueEmail() {
        return UUID.randomUUID() + "@example.test";
    }

    private static String randomJwtSecret() {
        byte[] secret = new byte[32];
        new SecureRandom().nextBytes(secret);
        return Base64.getEncoder().encodeToString(secret);
    }

    private void awaitClickCount(long linkId, int expectedCount) throws InterruptedException {
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline) {
            Integer count = jdbcTemplate.queryForObject(
                    "SELECT count(*) FROM click_events WHERE link_id = ?", Integer.class, linkId);
            if (count != null && count == expectedCount) {
                return;
            }
            Thread.sleep(25);
        }
        assertEquals(
                expectedCount,
                jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM click_events WHERE link_id = ?", Integer.class, linkId));
    }
}
