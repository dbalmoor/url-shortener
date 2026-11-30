package com.linkly.link.dto;

import com.fasterxml.jackson.annotation.JsonSetter;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

public final class UpdateLinkRequest {

    @Schema(description = "New destination URL")
    private String longUrl;

    @Schema(description = "New expiry instant; send null to remove the expiry")
    private Instant expiresAt;

    @Schema(description = "Whether the link should be enabled")
    private Boolean enabled;

    private boolean longUrlProvided;
    private boolean expiresAtProvided;
    private boolean enabledProvided;

    @JsonSetter("longUrl")
    public void setLongUrl(String longUrl) {
        this.longUrlProvided = true;
        this.longUrl = longUrl;
    }

    @JsonSetter("expiresAt")
    public void setExpiresAt(Instant expiresAt) {
        this.expiresAtProvided = true;
        this.expiresAt = expiresAt;
    }

    @JsonSetter("enabled")
    public void setEnabled(Boolean enabled) {
        this.enabledProvided = true;
        this.enabled = enabled;
    }

    public String getLongUrl() {
        return longUrl;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Boolean getEnabled() {
        return enabled;
    }

    public boolean isLongUrlProvided() {
        return longUrlProvided;
    }

    public boolean isExpiresAtProvided() {
        return expiresAtProvided;
    }

    public boolean isEnabledProvided() {
        return enabledProvided;
    }
}
