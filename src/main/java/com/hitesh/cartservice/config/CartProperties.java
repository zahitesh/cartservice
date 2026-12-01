package com.hitesh.cartservice.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;

@Getter
@Setter
@ConfigurationProperties(prefix = "app.cart")
public class CartProperties {

    private BigDecimal taxRate = new BigDecimal("0.08");
    private BigDecimal freeShippingThreshold = new BigDecimal("100.00");
    private BigDecimal flatShippingFee = new BigDecimal("9.99");
}
