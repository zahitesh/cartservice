package com.hitesh.cartservice.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CheckoutRequest(
        String userId,

        @Valid
        @NotNull(message = "Delivery address is required")
        DeliveryAddressRequest deliveryAddress,

        @Valid
        @NotNull(message = "Payment method details are required")
        PaymentRequest payment,

        @Size(max = 500, message = "Order notes must not exceed 500 characters")
        String orderNotes
) {
}
