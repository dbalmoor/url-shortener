package com.linkly.link.entity;

import com.linkly.auth.entity.User;
import com.linkly.link.idgen.GeneratedLinkId;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "links")
public class Link {

    @Id
    private Long id;

    @Column(nullable = false, unique = true, length = 30)
    private String code;

    @Column(name = "long_url", nullable = false, length = 2048)
    private String longUrl;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "click_count", nullable = false)
    private long clickCount;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected Link() {
    }

    public Link(GeneratedLinkId generatedId, String longUrl, User user, Instant expiresAt) {
        this.id = generatedId.id();
        this.code = generatedId.code();
        this.longUrl = longUrl;
        this.user = user;
        this.expiresAt = expiresAt;
    }

    public Long getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public String getLongUrl() {
        return longUrl;
    }

    public User getUser() {
        return user;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public long getClickCount() {
        return clickCount;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void update(String longUrl, Instant expiresAt, boolean enabled) {
        this.longUrl = longUrl;
        this.expiresAt = expiresAt;
        this.enabled = enabled;
    }

    public void softDelete(Instant deletedAt) {
        this.deletedAt = deletedAt;
        this.enabled = false;
    }
}
