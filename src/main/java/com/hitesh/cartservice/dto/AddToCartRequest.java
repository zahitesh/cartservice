package com.hitesh.cartservice.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;

import java.math.BigDecimal;

public record AddToCartRequest(
        Long productId,
        String productSlug,
        @Min(value = 1, message = "Quantity must be at least 1")
        Integer quantity,
        String sku,
        String productName,
        String brand,
        String imageUrl,
        @DecimalMin(value = "0.0", inclusive = false, message = "Unit price must be greater than 0")
        BigDecimal unitPrice,
        BigDecimal originalUnitPrice,
        String currency
) {
    public int resolvedQuantity() {
        return quantity == null ? 1 : quantity;
    }
}
