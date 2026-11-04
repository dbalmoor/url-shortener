package com.linkly.auth.service;

import com.linkly.auth.exception.AuthException;
import com.linkly.auth.dto.AuthTokens;
import com.linkly.auth.dto.RegistrationResponse;
import com.linkly.auth.entity.RefreshToken;
import com.linkly.auth.entity.User;
import com.linkly.auth.jwt.JwtService;
import com.linkly.auth.repository.RefreshTokenRepository;
import com.linkly.auth.repository.UserRepository;
import com.linkly.auth.util.RefreshTokenHasher;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final SecureRandom secureRandom;
    private final Duration refreshTokenTtl;
    private final TransactionTemplate refreshTransaction;

    public AuthService(
            UserRepository userRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            SecureRandom secureRandom,
            PlatformTransactionManager transactionManager,
            @Value("${linkly.auth.refresh-token-ttl:P30D}") Duration refreshTokenTtl) {
        if (refreshTokenTtl.isZero() || refreshTokenTtl.isNegative()) {
            throw new IllegalStateException("Refresh token lifetime must be positive");
        }
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.secureRandom = secureRandom;
        this.refreshTokenTtl = refreshTokenTtl;
        this.refreshTransaction = new TransactionTemplate(transactionManager);
        this.refreshTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Transactional
    public RegistrationResponse register(String email, String rawPassword) {
        String normalizedEmail = normalizeEmail(email);
        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new AuthException(HttpStatus.CONFLICT, "An account with this email already exists");
        }

        User user = new User(normalizedEmail, passwordEncoder.encode(rawPassword));
        try {
            userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException exception) {
            throw new AuthException(HttpStatus.CONFLICT, "An account with this email already exists");
        }
        return new RegistrationResponse(user.getId(), user.getEmail());
    }

    @Transactional
    public AuthTokens login(String email, String rawPassword) {
        User user = userRepository.findByEmail(normalizeEmail(email))
                .filter(candidate -> passwordEncoder.matches(rawPassword, candidate.getPasswordHash()))
                .orElseThrow(() -> new AuthException(HttpStatus.UNAUTHORIZED, "Invalid email or password"));
        return issueTokens(user);
    }

    public AuthTokens refresh(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw invalidRefreshToken();
        }

        RefreshOutcome outcome = refreshTransaction.execute(status ->
                rotateRefreshToken(RefreshTokenHasher.sha256(rawRefreshToken)));
        if (outcome == null) {
            throw new IllegalStateException("Refresh token transaction did not return a result");
        }
        if (outcome.reusedToken()) {
            throw new AuthException(HttpStatus.UNAUTHORIZED, "Refresh token reuse detected; log in again");
        }
        if (outcome.tokens() == null) {
            throw invalidRefreshToken();
        }
        return outcome.tokens();
    }

    @Transactional
    public void logout(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            return;
        }
        refreshTokenRepository.findByTokenHashForUpdate(RefreshTokenHasher.sha256(rawRefreshToken))
                .filter(token -> !token.isRevoked())
                .ifPresent(token -> {
                    token.revoke();
                    refreshTokenRepository.save(token);
                });
    }

    private RefreshOutcome rotateRefreshToken(String tokenHash) {
        RefreshToken current = refreshTokenRepository.findByTokenHashForUpdate(tokenHash).orElse(null);
        if (current == null) {
            return RefreshOutcome.invalid();
        }
        if (current.isRevoked()) {
            refreshTokenRepository.revokeAllByUserId(current.getUser().getId());
            return RefreshOutcome.reused();
        }
        if (!current.getExpiresAt().isAfter(Instant.now())) {
            current.revoke();
            refreshTokenRepository.save(current);
            return RefreshOutcome.invalid();
        }

        current.revoke();
        refreshTokenRepository.save(current);
        return RefreshOutcome.success(issueTokens(current.getUser()));
    }

    private AuthTokens issueTokens(User user) {
        byte[] randomToken = new byte[32];
        secureRandom.nextBytes(randomToken);
        String rawRefreshToken = Base64.getUrlEncoder().withoutPadding().encodeToString(randomToken);
        refreshTokenRepository.save(new RefreshToken(
                user,
                RefreshTokenHasher.sha256(rawRefreshToken),
                Instant.now().plus(refreshTokenTtl)));
        return new AuthTokens(
                jwtService.createAccessToken(user),
                rawRefreshToken,
                "Bearer",
                jwtService.accessTokenTtlSeconds());
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private static AuthException invalidRefreshToken() {
        return new AuthException(HttpStatus.UNAUTHORIZED, "Invalid or expired refresh token");
    }

    private record RefreshOutcome(AuthTokens tokens, boolean reusedToken) {

        static RefreshOutcome success(AuthTokens tokens) {
            return new RefreshOutcome(tokens, false);
        }

        static RefreshOutcome invalid() {
            return new RefreshOutcome(null, false);
        }

        static RefreshOutcome reused() {
            return new RefreshOutcome(null, true);
        }
    }
}
