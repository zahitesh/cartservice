package com.hitesh.cartservice.dto;

import java.math.BigDecimal;

public record CartItemDto(
        Long productId,
        String sku,
        String productName,
        String productSlug,
        String brand,
        String imageUrl,
        BigDecimal unitPrice,
        BigDecimal originalUnitPrice,
        Integer discountPercentage,
        String currency,
        Integer quantity,
        Integer availableStock,
        boolean inStock,
        BigDecimal lineTotal,
        BigDecimal lineSavings
) {
}
