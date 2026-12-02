package com.hitesh.cartservice.mapper;

import com.hitesh.cartservice.dto.CartItemDto;
import com.hitesh.cartservice.dto.CartResponseDto;
import com.hitesh.cartservice.dto.CartSummaryDto;
import com.hitesh.cartservice.dto.OrderItemDto;
import com.hitesh.cartservice.dto.OrderResponseDto;
import com.hitesh.cartservice.model.Cart;
import com.hitesh.cartservice.model.CartItem;
import com.hitesh.cartservice.model.DeliveryAddress;
import com.hitesh.cartservice.model.Order;
import com.hitesh.cartservice.model.OrderItem;
import com.hitesh.cartservice.model.OrderPricing;
import com.hitesh.cartservice.model.PaymentDetails;
import com.hitesh.cartservice.service.PricingService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;

@Component
@RequiredArgsConstructor
public class CartMapper {

    private final PricingService pricingService;

    public CartResponseDto toCartResponse(Cart cart) {
        String currency = cart.getCurrency() != null ? cart.getCurrency() : "USD";
        List<CartItemDto> itemDtos = cart.getItems().stream()
                .map(this::toCartItemDto)
                .toList();
        CartSummaryDto summary = pricingService.calculateCartSummary(itemDtos, currency);

        return new CartResponseDto(
                cart.getId(),
                cart.getUserId(),
                currency,
                itemDtos,
                summary,
                cart.getUpdatedAt()
        );
    }

    public CartItemDto toCartItemDto(CartItem item) {
        BigDecimal unitPrice = item.getUnitPrice();
        BigDecimal originalUnitPrice = item.getOriginalUnitPrice();
        int quantity = item.getQuantity() == null ? 0 : item.getQuantity();
        boolean inStock = item.getAvailableStock() == null || item.getAvailableStock() > 0;

        return new CartItemDto(
                item.getProductId(),
                item.getSku(),
                item.getProductName(),
                item.getProductSlug(),
                item.getBrand(),
                item.getImageUrl(),
                unitPrice,
                originalUnitPrice,
                pricingService.discountPercentage(originalUnitPrice, unitPrice),
                item.getCurrency() != null ? item.getCurrency() : "USD",
                quantity,
                item.getAvailableStock(),
                inStock,
                pricingService.lineTotal(unitPrice, quantity),
                pricingService.lineSavings(originalUnitPrice, unitPrice, quantity)
        );
    }

    public OrderResponseDto toOrderResponse(Order order) {
        List<OrderItemDto> items = order.getItems().stream()
                .map(this::toOrderItemDto)
                .toList();

        DeliveryAddress addr = order.getDeliveryAddress();
        OrderResponseDto.DeliveryAddressDto addressDto = addr == null ? null : new OrderResponseDto.DeliveryAddressDto(
                addr.getFullName(),
                addr.getPhoneNumber(),
                addr.getEmail(),
                addr.getAddressLine1(),
                addr.getAddressLine2(),
                addr.getCity(),
                addr.getState(),
                addr.getPostalCode(),
                addr.getCountry(),
                addr.getDeliveryInstructions()
        );

        PaymentDetails payment = order.getPaymentDetails();
        OrderResponseDto.PaymentDetailsDto paymentDto = payment == null ? null : new OrderResponseDto.PaymentDetailsDto(
                payment.getMethod(),
                payment.getPaymentStatus(),
                payment.getTransactionId(),
                payment.getMaskedReference(),
                payment.getCardHolderName(),
                payment.getCardBrand()
        );

        OrderPricing pricing = order.getPricing();
        OrderResponseDto.OrderPricingDto pricingDto = pricing == null ? null : new OrderResponseDto.OrderPricingDto(
                pricing.getItemCount(),
                pricing.getTotalQuantity(),
                pricing.getSubtotal(),
                pricing.getTotalSavings(),
                pricing.getShippingFee(),
                pricing.getTaxAmount(),
                pricing.getTotalAmount(),
                pricing.getCurrency()
        );

        return new OrderResponseDto(
                order.getId(),
                order.getOrderNumber(),
                order.getUserId(),
                order.getStatus(),
                items,
                addressDto,
                paymentDto,
                pricingDto,
                order.getOrderNotes(),
                order.getCreatedAt()
        );
    }

    private OrderItemDto toOrderItemDto(OrderItem item) {
        return new OrderItemDto(
                item.getProductId(),
                item.getSku(),
                item.getProductName(),
                item.getProductSlug(),
                item.getBrand(),
                item.getImageUrl(),
                item.getUnitPrice(),
                item.getOriginalUnitPrice(),
                item.getCurrency(),
                item.getQuantity(),
                item.getLineTotal(),
                item.getLineSavings()
        );
    }
}
