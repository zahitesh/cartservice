package com.hitesh.cartservice.dto;

import java.math.BigDecimal;

public record OrderItemDto(
        Long productId,
        String sku,
        String productName,
        String productSlug,
        String brand,
        String imageUrl,
        BigDecimal unitPrice,
        BigDecimal originalUnitPrice,
        String currency,
        Integer quantity,
        BigDecimal lineTotal,
        BigDecimal lineSavings
) {
}
