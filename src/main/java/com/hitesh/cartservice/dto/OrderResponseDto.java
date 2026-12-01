package com.hitesh.cartservice.dto;

import com.hitesh.cartservice.model.OrderStatus;
import com.hitesh.cartservice.model.PaymentMethod;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record OrderResponseDto(
        String id,
        String orderNumber,
        String userId,
        OrderStatus status,
        List<OrderItemDto> items,
        DeliveryAddressDto deliveryAddress,
        PaymentDetailsDto payment,
        OrderPricingDto pricing,
        String orderNotes,
        Instant createdAt
) {
    public record DeliveryAddressDto(
            String fullName,
            String phoneNumber,
            String email,
            String addressLine1,
            String addressLine2,
            String city,
            String state,
            String postalCode,
            String country,
            String deliveryInstructions
    ) {
    }

    public record PaymentDetailsDto(
            PaymentMethod method,
            String paymentStatus,
            String transactionId,
            String maskedReference,
            String cardHolderName,
            String cardBrand
    ) {
    }

    public record OrderPricingDto(
            int itemCount,
            int totalQuantity,
            BigDecimal subtotal,
            BigDecimal totalSavings,
            BigDecimal shippingFee,
            BigDecimal taxAmount,
            BigDecimal totalAmount,
            String currency
    ) {
    }
}
