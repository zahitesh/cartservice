package com.hitesh.cartservice.dto;

import java.time.Instant;
import java.util.List;

public record CartResponseDto(
        String cartId,
        String userId,
        String currency,
        List<CartItemDto> items,
        CartSummaryDto summary,
        Instant updatedAt
) {
}
