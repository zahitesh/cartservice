package com.hitesh.cartservice.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrderItem {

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
    private BigDecimal lineTotal;
    private BigDecimal lineSavings;
}
