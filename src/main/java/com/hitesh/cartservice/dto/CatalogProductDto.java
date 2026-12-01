package com.hitesh.cartservice.dto;

import java.math.BigDecimal;

public record CatalogProductDto(
        Long id,
        String sku,
        String name,
        String slug,
        String brand,
        String shortDescription,
        BigDecimal price,
        BigDecimal originalPrice,
        Integer discountPercentage,
        String currency,
        Integer stockQuantity,
        boolean inStock,
        String stockStatus,
        String primaryImageUrl
) {
}
