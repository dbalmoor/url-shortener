package com.linkly.link.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;

public record CreateLinkRequest(
        @Schema(example = "https://example.com/article")
                @NotBlank
                @Size(max = 2048)
                String longUrl,
        @Schema(description = "Optional custom alias", example = "my-link") @Size(max = 30) String alias,
        @Schema(description = "Optional expiry instant; must be in the future") Instant expiresAt) {
}
