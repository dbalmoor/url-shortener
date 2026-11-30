package com.linkly.link.controller;

import com.linkly.auth.security.AuthenticatedUser;
import com.linkly.link.dto.CreateLinkRequest;
import com.linkly.link.dto.LinkPageResponse;
import com.linkly.link.dto.LinkResponse;
import com.linkly.link.dto.UpdateLinkRequest;
import com.linkly.link.service.LinkService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/links")
@Tag(name = "Links")
@Validated
public class LinkController {

    private final LinkService linkService;

    public LinkController(LinkService linkService) {
        this.linkService = linkService;
    }

    @PostMapping
    @Operation(summary = "Create a short link")
    public ResponseEntity<LinkResponse> create(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody CreateLinkRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(linkService.create(user.userId(), request));
    }

    @GetMapping
    @Operation(summary = "List and search your links")
    public LinkPageResponse list(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Parameter(description = "Zero-based page number") @RequestParam(defaultValue = "0") @Min(0) int page,
            @Parameter(description = "Page size, from 1 to 100") @RequestParam(defaultValue = "20") @Min(1) @Max(100)
                    int size,
            @Parameter(description = "createdAt or clickCount, optionally followed by asc/desc")
                    @RequestParam(required = false)
                    String sort,
            @Parameter(description = "Substring to search in code or destination URL")
                    @RequestParam(required = false)
                    String q) {
        return linkService.list(user.userId(), page, size, sort, q);
    }

    @GetMapping("/{code}")
    @Operation(summary = "Get one of your links")
    public LinkResponse get(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable String code) {
        return linkService.get(user.userId(), code);
    }

    @PatchMapping("/{code}")
    @Operation(summary = "Update your link destination, expiry, or enabled state")
    public LinkResponse update(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable String code,
            @Valid @RequestBody UpdateLinkRequest request) {
        return linkService.update(user.userId(), code, request);
    }

    @DeleteMapping("/{code}")
    @Operation(summary = "Soft-delete one of your links")
    public ResponseEntity<Void> delete(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable String code) {
        linkService.delete(user.userId(), code);
        return ResponseEntity.noContent().build();
    }
}
