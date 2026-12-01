package com.hitesh.cartservice.dto;

import java.util.List;

public record CatalogPageDto(
        List<CatalogProductDto> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean first,
        boolean last
) {
}
