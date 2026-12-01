package com.hitesh.cartservice.kafka;

import java.math.BigDecimal;
import java.time.Instant;

public record CartEvent(
        String eventId,
        String eventType,
        String userId,
        Long productId,
        String productName,
        Integer quantity,
        BigDecimal unitPrice,
        Integer totalCartQuantity,
        BigDecimal estimatedTotal,
        String currency,
        Instant occurredAt
) {
}
