package com.hitesh.cartservice.dto;

import com.hitesh.cartservice.model.PaymentMethod;
import jakarta.validation.constraints.NotNull;

public record PaymentRequest(
        @NotNull(message = "Payment method is required")
        PaymentMethod method,
        String cardHolderName,
        String cardNumber,
        String cardLast4,
        String cardBrand,
        Integer expiryMonth,
        Integer expiryYear,
        String cvv,
        String upiId,
        String bankCode,
        String bankName,
        String walletProvider,
        String walletPhone,
        String bnplProvider,
        String preferredGateway,
        Boolean simulateFailure
) {
}
