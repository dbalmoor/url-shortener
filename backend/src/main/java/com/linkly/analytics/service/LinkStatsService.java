package com.linkly.analytics.service;

import com.linkly.analytics.dto.LinkStatsResponse;
import com.linkly.analytics.dto.LinkStatsResponse.DailyClick;
import com.linkly.analytics.repository.LinkStatsRepository;
import com.linkly.link.entity.Link;
import com.linkly.link.exception.LinkException;
import com.linkly.link.repository.LinkRepository;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LinkStatsService {

    private static final int MAX_RANGE_DAYS = 90;

    private final LinkRepository linkRepository;
    private final LinkStatsRepository statsRepository;

    public LinkStatsService(LinkRepository linkRepository, LinkStatsRepository statsRepository) {
        this.linkRepository = linkRepository;
        this.statsRepository = statsRepository;
    }

    @Transactional(readOnly = true)
    public LinkStatsResponse getStats(long userId, String code, LocalDate requestedFrom, LocalDate requestedTo) {
        Link link = linkRepository.findByCodeAndUser_IdAndDeletedAtIsNull(code, userId)
                .orElseThrow(() -> new LinkException(HttpStatus.NOT_FOUND, "Link not found"));

        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        LocalDate to = requestedTo == null ? today : requestedTo;
        LocalDate from = requestedFrom == null ? today.minusDays(MAX_RANGE_DAYS - 1) : requestedFrom;
        validateRange(from, to, today);

        var daily = statsRepository.findDailyClicks(link.getId(), from, to);
        long totalClicks = daily.stream().mapToLong(DailyClick::clicks).sum();
        return new LinkStatsResponse(
                from,
                to,
                totalClicks,
                daily,
                statsRepository.findReferrers(link.getId(), from, to),
                statsRepository.findBrowsers(link.getId(), from, to),
                statsRepository.findDevices(link.getId(), from, to));
    }

    private static void validateRange(LocalDate from, LocalDate to, LocalDate today) {
        if (from.isAfter(to)) {
            throw badRequest("The from date must not be after the to date");
        }
        if (to.isAfter(today)) {
            throw badRequest("The to date must not be in the future");
        }
        if (ChronoUnit.DAYS.between(from, to) >= MAX_RANGE_DAYS
                || from.isBefore(today.minusDays(MAX_RANGE_DAYS - 1))) {
            throw badRequest("Statistics can be requested for at most the last 90 days");
        }
    }

    private static LinkException badRequest(String message) {
        return new LinkException(HttpStatus.BAD_REQUEST, message);
    }
}
