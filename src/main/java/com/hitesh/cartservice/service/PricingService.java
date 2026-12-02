package com.hitesh.cartservice.service;

import com.hitesh.cartservice.config.CartProperties;
import com.hitesh.cartservice.dto.CartItemDto;
import com.hitesh.cartservice.dto.CartSummaryDto;
import com.hitesh.cartservice.model.CartItem;
import com.hitesh.cartservice.model.OrderItem;
import com.hitesh.cartservice.model.OrderPricing;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

@Component
@RequiredArgsConstructor
public class PricingService {

    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final CartProperties cartProperties;

    public BigDecimal lineTotal(BigDecimal unitPrice, int quantity) {
        if (unitPrice == null || quantity <= 0) {
            return ZERO;
        }
        return unitPrice.multiply(BigDecimal.valueOf(quantity)).setScale(2, RoundingMode.HALF_UP);
    }

    public BigDecimal lineSavings(BigDecimal originalUnitPrice, BigDecimal unitPrice, int quantity) {
        if (originalUnitPrice == null || unitPrice == null || originalUnitPrice.compareTo(unitPrice) <= 0 || quantity <= 0) {
            return ZERO;
        }
        return originalUnitPrice.subtract(unitPrice)
                .multiply(BigDecimal.valueOf(quantity))
                .setScale(2, RoundingMode.HALF_UP);
    }

    public Integer discountPercentage(BigDecimal originalUnitPrice, BigDecimal unitPrice) {
        if (originalUnitPrice == null || unitPrice == null || originalUnitPrice.compareTo(unitPrice) <= 0
                || originalUnitPrice.compareTo(BigDecimal.ZERO) <= 0) {
            return null;
        }
        return originalUnitPrice.subtract(unitPrice)
                .multiply(HUNDRED)
                .divide(originalUnitPrice, 0, RoundingMode.HALF_UP)
                .intValue();
    }

    public CartSummaryDto calculateCartSummary(List<CartItemDto> items, String currency) {
        int itemCount = items.size();
        int totalQuantity = items.stream().mapToInt(CartItemDto::quantity).sum();
        BigDecimal subtotal = items.stream()
                .map(CartItemDto::lineTotal)
                .reduce(ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
        BigDecimal totalSavings = items.stream()
                .map(CartItemDto::lineSavings)
                .reduce(ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);

        BigDecimal threshold = scale(cartProperties.getFreeShippingThreshold());
        BigDecimal shipping = calculateShipping(subtotal, itemCount);
        BigDecimal amountForFreeShipping = itemCount == 0
                ? threshold
                : threshold.subtract(subtotal).max(ZERO).setScale(2, RoundingMode.HALF_UP);
        BigDecimal tax = calculateTax(subtotal);
        BigDecimal total = subtotal.add(shipping).add(tax).setScale(2, RoundingMode.HALF_UP);

        return new CartSummaryDto(
                itemCount,
                totalQuantity,
                subtotal,
                totalSavings,
                shipping,
                threshold,
                amountForFreeShipping,
                tax,
                total,
                currency
        );
    }

    public OrderPricing calculateOrderPricing(List<OrderItem> orderItems, String currency) {
        int itemCount = orderItems.size();
        int totalQuantity = orderItems.stream().mapToInt(OrderItem::getQuantity).sum();
        BigDecimal subtotal = orderItems.stream()
                .map(OrderItem::getLineTotal)
                .reduce(ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
        BigDecimal totalSavings = orderItems.stream()
                .map(OrderItem::getLineSavings)
                .reduce(ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
        BigDecimal shippingFee = calculateShipping(subtotal, itemCount);
        BigDecimal taxAmount = calculateTax(subtotal);
        BigDecimal totalAmount = subtotal.add(shippingFee).add(taxAmount).setScale(2, RoundingMode.HALF_UP);

        return OrderPricing.builder()
                .itemCount(itemCount)
                .totalQuantity(totalQuantity)
                .subtotal(subtotal)
                .totalSavings(totalSavings)
                .shippingFee(shippingFee)
                .taxAmount(taxAmount)
                .totalAmount(totalAmount)
                .currency(currency)
                .build();
    }

    public OrderItem toOrderItem(CartItem cartItem) {
        BigDecimal unitPrice = scale(cartItem.getUnitPrice());
        BigDecimal originalUnitPrice = cartItem.getOriginalUnitPrice() != null
                ? scale(cartItem.getOriginalUnitPrice())
                : null;
        int qty = cartItem.getQuantity();
        return OrderItem.builder()
                .productId(cartItem.getProductId())
                .sku(cartItem.getSku())
                .productName(cartItem.getProductName())
                .productSlug(cartItem.getProductSlug())
                .brand(cartItem.getBrand())
                .imageUrl(cartItem.getImageUrl())
                .unitPrice(unitPrice)
                .originalUnitPrice(originalUnitPrice)
                .currency(cartItem.getCurrency())
                .quantity(qty)
                .lineTotal(lineTotal(unitPrice, qty))
                .lineSavings(lineSavings(originalUnitPrice, unitPrice, qty))
                .build();
    }

    private BigDecimal calculateShipping(BigDecimal subtotal, int itemCount) {
        if (itemCount == 0 || subtotal.compareTo(cartProperties.getFreeShippingThreshold()) >= 0) {
            return ZERO;
        }
        return scale(cartProperties.getFlatShippingFee());
    }

    private BigDecimal calculateTax(BigDecimal subtotal) {
        if (subtotal.compareTo(BigDecimal.ZERO) <= 0) {
            return ZERO;
        }
        return subtotal.multiply(cartProperties.getTaxRate()).setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal scale(BigDecimal value) {
        return value == null ? ZERO : value.setScale(2, RoundingMode.HALF_UP);
    }
}
