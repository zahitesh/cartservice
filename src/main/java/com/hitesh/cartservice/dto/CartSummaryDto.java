package com.hitesh.cartservice.dto;

import java.math.BigDecimal;

public record CartSummaryDto(
        int itemCount,
        int totalQuantity,
        BigDecimal subtotal,
        BigDecimal totalSavings,
        BigDecimal estimatedShipping,
        BigDecimal freeShippingThreshold,
        BigDecimal amountForFreeShipping,
        BigDecimal estimatedTax,
        BigDecimal estimatedTotal,
        String currency
) {
}
