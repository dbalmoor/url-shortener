package com.linkly.ratelimit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.linkly.auth.dto.AuthTokens;
import com.linkly.auth.dto.LoginRequest;
import com.linkly.auth.dto.RegisterRequest;
import com.linkly.link.dto.CreateLinkRequest;
import io.micrometer.core.instrument.MeterRegistry;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class RateLimitIntegrationTest {

    private static final String JWT_SECRET = randomSecret();
    private static final String IP_HASH_SALT = randomSecret();
    private static final String PASSWORD = "correct-horse-battery";

    @Container
    private static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:16-alpine");

    @Container
    private static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7-alpine")).withExposedPorts(6379);

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        registry.add("linkly.id.scramble-key", () -> "12345678901234567");
        registry.add("linkly.auth.jwt-secret", () -> JWT_SECRET);
        registry.add("linkly.analytics.ip-hash-salt", () -> IP_HASH_SALT);
        registry.add("linkly.link.own-host", () -> "localhost");
        registry.add("linkly.rate-limit.bucket-cache-size", () -> 1000);
        registerLimitProperties(registry, "register");
        registerLimitProperties(registry, "login");
        registerLimitProperties(registry, "link-create");
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private MeterRegistry meterRegistry;

    @Test
    void registrationIsLimitedPerIpAndBucketRefills() throws Exception {
        double rejectedBefore = rejectedCount("register");
        String limitedIp = "198.51.100.10";

        register(uniqueEmail(), limitedIp).andExpect(status().isCreated());
        register(uniqueEmail(), limitedIp)
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.status").value(429));
        Thread.sleep(1100);
        register(uniqueEmail(), limitedIp).andExpect(status().isCreated());
        register(uniqueEmail(), "198.51.100.11").andExpect(status().isCreated());

        assertEquals(rejectedBefore + 1, rejectedCount("register"));
    }

    @Test
    void loginLimitUsesIpAndNormalizedEmail() throws Exception {
        String firstEmail = uniqueEmail();
        String secondEmail = uniqueEmail();
        register(firstEmail, "198.51.100.20").andExpect(status().isCreated());
        register(secondEmail, "198.51.100.21").andExpect(status().isCreated());
        String loginIp = "198.51.100.22";
        double rejectedBefore = rejectedCount("login");

        login(firstEmail.toUpperCase(java.util.Locale.ROOT), loginIp).andExpect(status().isOk());
        login(firstEmail, loginIp)
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.status").value(429));
        login(secondEmail, loginIp).andExpect(status().isOk());

        assertEquals(rejectedBefore + 1, rejectedCount("login"));
    }

    @Test
    void linkCreationIsLimitedPerUserAndDoesNotLimitRedirects() throws Exception {
        String firstToken = registerAndLogin(uniqueEmail(), "198.51.100.30");
        String secondToken = registerAndLogin(uniqueEmail(), "198.51.100.31");
        double rejectedBefore = rejectedCount("link_create");

        String firstCode = createLink(firstToken, "first-limited-link")
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String code = objectMapper.readTree(firstCode).get("code").asText();

        createLink(firstToken, "blocked-limited-link")
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.status").value(429));
        createLink(secondToken, "other-user-link").andExpect(status().isCreated());

        mockMvc.perform(get("/{code}", code)).andExpect(status().isFound());
        mockMvc.perform(get("/{code}", code)).andExpect(status().isFound());
        Thread.sleep(1100);
        createLink(firstToken, "refilled-limited-link").andExpect(status().isCreated());

        assertEquals(rejectedBefore + 1, rejectedCount("link_create"));
    }

    private org.springframework.test.web.servlet.ResultActions register(String email, String ip)
            throws Exception {
        return mockMvc.perform(post("/auth/register")
                .with(request -> {
                    request.setRemoteAddr(ip);
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(new RegisterRequest(email, PASSWORD))));
    }

    private org.springframework.test.web.servlet.ResultActions login(String email, String ip) throws Exception {
        return mockMvc.perform(post("/auth/login")
                .with(request -> {
                    request.setRemoteAddr(ip);
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(new LoginRequest(email, PASSWORD))));
    }

    private String registerAndLogin(String email, String ip) throws Exception {
        register(email, ip).andExpect(status().isCreated());
        MvcResult result = login(email, ip).andExpect(status().isOk()).andReturn();
        return objectMapper.readValue(result.getResponse().getContentAsString(), AuthTokens.class).accessToken();
    }

    private org.springframework.test.web.servlet.ResultActions createLink(String token, String alias)
            throws Exception {
        return mockMvc.perform(post("/api/links")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(new CreateLinkRequest("https://8.8.8.8/" + alias, alias, null))));
    }

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    private double rejectedCount(String endpoint) {
        return meterRegistry.counter("rate.limit.rejected", "endpoint", endpoint).count();
    }

    private static void registerLimitProperties(DynamicPropertyRegistry registry, String endpoint) {
        registry.add("linkly.rate-limit." + endpoint + ".capacity", () -> 1);
        registry.add("linkly.rate-limit." + endpoint + ".refill-tokens", () -> 1);
        registry.add("linkly.rate-limit." + endpoint + ".refill-period", () -> "PT1S");
    }

    private static String uniqueEmail() {
        return UUID.randomUUID() + "@example.test";
    }

    private static String randomSecret() {
        byte[] secret = new byte[32];
        new SecureRandom().nextBytes(secret);
        return Base64.getEncoder().encodeToString(secret);
    }
}
