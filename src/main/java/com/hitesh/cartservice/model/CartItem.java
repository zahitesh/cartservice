package com.hitesh.cartservice.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CartItem {

    private Long productId;
    private String sku;
    private String productName;
    private String productSlug;
    private String brand;
    private String imageUrl;
    private BigDecimal unitPrice;
    private BigDecimal originalUnitPrice;
    private String currency;
    private Integer quantity;
    private Integer availableStock;
    private Instant addedAt;
    private Instant updatedAt;
}
