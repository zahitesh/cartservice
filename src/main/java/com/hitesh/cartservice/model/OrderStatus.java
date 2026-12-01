package com.hitesh.cartservice.model;

public enum OrderStatus {
    PENDING_PAYMENT,
    PAYMENT_FAILED,
    PAYMENT_PENDING,
    CONFIRMED,
    PROCESSING,
    PACKED,
    SHIPPED,
    OUT_FOR_DELIVERY,
    DELIVERED,
    CANCELLED,
    REFUNDED
}
