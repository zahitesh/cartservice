package com.hitesh.cartservice.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PaymentDetails {

    private PaymentMethod method;
    private String paymentStatus;
    private String transactionId;
    private String maskedReference;
    private String cardHolderName;
    private String cardBrand;
}
