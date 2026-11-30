package com.linkly.auth;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.linkly.auth.dto.AuthTokens;
import com.linkly.auth.dto.LoginRequest;
import com.linkly.auth.dto.LogoutRequest;
import com.linkly.auth.dto.RefreshRequest;
import com.linkly.auth.dto.RegisterRequest;
import com.linkly.auth.util.RefreshTokenHasher;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class AuthIntegrationTest {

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
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void registersAndLogsInWithBcryptAndReturnsTokens() throws Exception {
        String email = uniqueEmail();
        register(email);

        assertTrue(jdbcTemplate.queryForObject(
                "SELECT password_hash FROM users WHERE email = ?",
                String.class,
                email).startsWith("$2a$12$"));

        MvcResult result = login(email, "correct-horse-battery");

        assertEquals(200, result.getResponse().getStatus());
        AuthTokens tokens = readTokens(result);
        assertNotEquals(tokens.accessToken(), tokens.refreshToken());
        assertTrue(tokens.refreshToken().length() >= 40);
        mockMvc.perform(get("/api/links").header("Authorization", "Bearer " + tokens.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty());
        assertEquals(64, jdbcTemplate.queryForObject(
                "SELECT length(token_hash) FROM refresh_tokens WHERE user_id = "
                        + "(SELECT id FROM users WHERE email = ?)",
                Integer.class,
                email));
    }

    @Test
    void wrongPasswordReturnsProblemDetailUnauthorized() throws Exception {
        String email = uniqueEmail();
        register(email);

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new LoginRequest(email, "incorrect-password"))))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Invalid email or password"));
    }

    @Test
    void expiredAccessTokenCannotAccessApi() throws Exception {
        String expiredToken = Jwts.builder()
                .subject("1")
                .claim("role", "USER")
                .expiration(Date.from(Instant.now().minusSeconds(30)))
                .signWith(Keys.hmacShaKeyFor(JWT_SECRET.getBytes(StandardCharsets.UTF_8)), Jwts.SIG.HS256)
                .compact();

        mockMvc.perform(get("/api/links").header("Authorization", "Bearer " + expiredToken))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void reusedRefreshTokenRevokesAllTokensForThatUserOnly() throws Exception {
        String userEmail = uniqueEmail();
        String otherEmail = uniqueEmail();
        register(userEmail);
        register(otherEmail);

        AuthTokens firstSession = readTokens(login(userEmail, "correct-horse-battery"));
        AuthTokens secondSession = readTokens(login(userEmail, "correct-horse-battery"));
        AuthTokens otherUserSession = readTokens(login(otherEmail, "correct-horse-battery"));

        AuthTokens rotated = readTokens(refresh(firstSession.refreshToken()));
        assertNotEquals(firstSession.refreshToken(), rotated.refreshToken());
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT count(*) FROM refresh_tokens WHERE token_hash = ?",
                Integer.class,
                RefreshTokenHasher.sha256(rotated.refreshToken())));
        assertEquals(0, jdbcTemplate.queryForObject(
                "SELECT count(*) FROM refresh_tokens WHERE token_hash = ?",
                Integer.class,
                firstSession.refreshToken()));

        mockMvc.perform(post("/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new RefreshRequest(firstSession.refreshToken()))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail", containsString("reuse detected")));

        mockMvc.perform(post("/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new RefreshRequest(secondSession.refreshToken()))))
                .andExpect(status().isUnauthorized());

        assertEquals(0, jdbcTemplate.queryForObject(
                "SELECT count(*) FROM refresh_tokens token "
                        + "JOIN users account ON account.id = token.user_id "
                        + "WHERE account.email = ? AND token.revoked = false",
                Integer.class,
                userEmail));

        assertEquals(200, refresh(otherUserSession.refreshToken()).getResponse().getStatus());
    }

    @Test
    void logoutRevokesRefreshTokenAndSwaggerListsAuthApi() throws Exception {
        String email = uniqueEmail();
        register(email);
        AuthTokens tokens = readTokens(login(email, "correct-horse-battery"));

        mockMvc.perform(post("/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new LogoutRequest(tokens.refreshToken()))))
                .andExpect(status().isNoContent());

        mockMvc.perform(post("/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new RefreshRequest(tokens.refreshToken()))))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/auth/register']").exists())
                .andExpect(jsonPath("$.paths['/auth/refresh']").exists());
    }

    @Test
    void expiredRefreshTokenIsRejected() throws Exception {
        String email = uniqueEmail();
        register(email);
        AuthTokens tokens = readTokens(login(email, "correct-horse-battery"));
        String hash = RefreshTokenHasher.sha256(tokens.refreshToken());
        jdbcTemplate.update(
                "UPDATE refresh_tokens SET expires_at = now() - interval '1 minute' WHERE token_hash = ?",
                hash);

        mockMvc.perform(post("/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new RefreshRequest(tokens.refreshToken()))))
                .andExpect(status().isUnauthorized());

        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT count(*) FROM refresh_tokens WHERE token_hash = ? AND revoked = true",
                Integer.class,
                hash));
    }

    private void register(String email) throws Exception {
        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new RegisterRequest(email, "correct-horse-battery"))))
                .andExpect(status().isCreated());
    }

    private MvcResult login(String email, String password) throws Exception {
        return mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new LoginRequest(email, password))))
                .andReturn();
    }

    private MvcResult refresh(String refreshToken) throws Exception {
        return mockMvc.perform(post("/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new RefreshRequest(refreshToken))))
                .andReturn();
    }

    private AuthTokens readTokens(MvcResult result) throws Exception {
        return objectMapper.readValue(result.getResponse().getContentAsString(), AuthTokens.class);
    }

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    private static String uniqueEmail() {
        return UUID.randomUUID() + "@example.test";
    }

    private static String randomJwtSecret() {
        byte[] secret = new byte[32];
        new SecureRandom().nextBytes(secret);
        return Base64.getEncoder().encodeToString(secret);
    }
}
