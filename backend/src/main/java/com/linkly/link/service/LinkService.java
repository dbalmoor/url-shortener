package com.linkly.link.service;

import com.linkly.auth.entity.User;
import com.linkly.auth.repository.UserRepository;
import com.linkly.link.dto.CreateLinkRequest;
import com.linkly.link.dto.LinkPageResponse;
import com.linkly.link.dto.LinkResponse;
import com.linkly.link.dto.UpdateLinkRequest;
import com.linkly.link.entity.Link;
import com.linkly.link.exception.LinkException;
import com.linkly.link.idgen.GeneratedLinkId;
import com.linkly.link.idgen.LinkIdGenerator;
import com.linkly.link.repository.LinkRepository;
import com.linkly.redirect.service.RedirectService;
import com.linkly.link.validation.AliasValidator;
import com.linkly.link.validation.UrlValidator;
import java.time.Instant;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LinkService {

    private final LinkRepository linkRepository;
    private final UserRepository userRepository;
    private final LinkIdGenerator linkIdGenerator;
    private final UrlValidator urlValidator;
    private final AliasValidator aliasValidator;
    private final RedirectService redirectService;

    public LinkService(
            LinkRepository linkRepository,
            UserRepository userRepository,
            LinkIdGenerator linkIdGenerator,
            UrlValidator urlValidator,
            AliasValidator aliasValidator,
            RedirectService redirectService) {
        this.linkRepository = linkRepository;
        this.userRepository = userRepository;
        this.linkIdGenerator = linkIdGenerator;
        this.urlValidator = urlValidator;
        this.aliasValidator = aliasValidator;
        this.redirectService = redirectService;
    }

    @Transactional
    public LinkResponse create(long userId, CreateLinkRequest request) {
        urlValidator.validate(request.longUrl());
        validateFutureExpiry(request.expiresAt());
        String alias = aliasValidator.validate(request.alias());
        User user = userRepository.findById(userId)
                .orElseThrow(() -> notFound());

        GeneratedLinkId generatedId = alias == null
                ? linkIdGenerator.next()
                : new GeneratedLinkId(linkIdGenerator.nextId(), alias);
        String code = generatedId.code();
        Link link = new Link(
                new GeneratedLinkId(generatedId.id(), code),
                request.longUrl(),
                user,
                request.expiresAt());
        try {
            LinkResponse response = LinkResponse.from(linkRepository.saveAndFlush(link));
            redirectService.evictAfterCommit(code);
            return response;
        } catch (DataIntegrityViolationException exception) {
            throw new LinkException(HttpStatus.CONFLICT, "A link with this code already exists");
        }
    }

    @Transactional(readOnly = true)
    public LinkPageResponse list(long userId, int page, int size, String sort, String query) {
        if (page < 0 || size < 1 || size > 100) {
            throw new LinkException(HttpStatus.BAD_REQUEST, "Page must be non-negative and size must be 1-100");
        }
        Sort linkSort = parseSort(sort);
        PageRequest pageRequest = PageRequest.of(page, size, linkSort);
        String normalizedQuery = query == null ? "" : query.trim();
        Page<Link> links = normalizedQuery.isEmpty()
                ? linkRepository.findAllByUser_IdAndDeletedAtIsNull(userId, pageRequest)
                : linkRepository.searchByUserId(userId, normalizedQuery, pageRequest);

        return new LinkPageResponse(
                links.getContent().stream().map(LinkResponse::from).toList(),
                links.getNumber(),
                links.getSize(),
                links.getTotalElements(),
                links.getTotalPages());
    }

    @Transactional(readOnly = true)
    public LinkResponse get(long userId, String code) {
        return LinkResponse.from(findOwnedLink(userId, code));
    }

    @Transactional
    public LinkResponse update(long userId, String code, UpdateLinkRequest request) {
        if (!request.isLongUrlProvided() && !request.isExpiresAtProvided() && !request.isEnabledProvided()) {
            throw new LinkException(HttpStatus.BAD_REQUEST, "At least one link field must be provided");
        }

        Link link = findOwnedLink(userId, code);
        String longUrl = link.getLongUrl();
        Instant expiresAt = link.getExpiresAt();
        boolean enabled = link.isEnabled();

        if (request.isLongUrlProvided()) {
            if (request.getLongUrl() == null) {
                throw new LinkException(HttpStatus.BAD_REQUEST, "longUrl cannot be null");
            }
            urlValidator.validate(request.getLongUrl());
            longUrl = request.getLongUrl();
        }
        if (request.isExpiresAtProvided()) {
            expiresAt = request.getExpiresAt();
            validateFutureExpiry(expiresAt);
        }
        if (request.isEnabledProvided()) {
            if (request.getEnabled() == null) {
                throw new LinkException(HttpStatus.BAD_REQUEST, "enabled cannot be null");
            }
            enabled = request.getEnabled();
        }

        link.update(longUrl, expiresAt, enabled);
        LinkResponse response = LinkResponse.from(linkRepository.save(link));
        redirectService.evictAfterCommit(code);
        return response;
    }

    @Transactional
    public void delete(long userId, String code) {
        Link link = findOwnedLink(userId, code);
        link.softDelete(Instant.now());
        linkRepository.save(link);
        redirectService.evictAfterCommit(code);
    }

    private Link findOwnedLink(long userId, String code) {
        return linkRepository.findByCodeAndUser_IdAndDeletedAtIsNull(code, userId)
                .orElseThrow(LinkService::notFound);
    }

    private static void validateFutureExpiry(Instant expiresAt) {
        if (expiresAt != null && !expiresAt.isAfter(Instant.now())) {
            throw new LinkException(HttpStatus.BAD_REQUEST, "Expiry must be in the future");
        }
    }

    private static Sort parseSort(String value) {
        if (value == null || value.isBlank()) {
            return Sort.by(Sort.Direction.DESC, "createdAt");
        }
        String[] parts = value.split(",", -1);
        if (parts.length > 2) {
            throw invalidSort();
        }
        String property = switch (parts[0]) {
            case "createdAt", "created" -> "createdAt";
            case "clickCount", "clicks" -> "clickCount";
            default -> throw invalidSort();
        };
        Sort.Direction direction = Sort.Direction.DESC;
        if (parts.length == 2) {
            try {
                direction = Sort.Direction.fromString(parts[1]);
            } catch (IllegalArgumentException exception) {
                throw invalidSort();
            }
        }
        return Sort.by(direction, property);
    }

    private static LinkException invalidSort() {
        return new LinkException(
                HttpStatus.BAD_REQUEST,
                "Sort must be createdAt or clickCount, optionally followed by asc or desc");
    }

    private static LinkException notFound() {
        return new LinkException(HttpStatus.NOT_FOUND, "Link not found");
    }
}
