package com.linkly.link.dto;

import java.util.List;

public record LinkPageResponse(
        List<LinkResponse> content,
        int page,
        int size,
        long totalElements,
        int totalPages) {
}
