package com.hitesh.cartservice.client;

import com.hitesh.cartservice.dto.CheckoutRequest;
import com.hitesh.cartservice.dto.OrderItemDto;
import com.hitesh.cartservice.dto.OrderResponseDto;
import com.hitesh.cartservice.dto.PaymentRequest;
import com.hitesh.cartservice.exception.ExternalServiceException;
import com.hitesh.cartservice.exception.InsufficientStockException;
import com.hitesh.cartservice.exception.ResourceNotFoundException;
import com.hitesh.cartservice.model.OrderItem;
import com.hitesh.cartservice.model.OrderPricing;
import com.hitesh.cartservice.model.OrderStatus;
import com.hitesh.cartservice.model.PaymentMethod;
import com.hitesh.cartservice.security.ServiceAuthProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Slf4j
@Component
public class OrderManagementClient {

    private final RestClient orderManagementRestClient;
    private final ServiceAuthProperties authProperties;

    public OrderManagementClient(RestClient orderManagementRestClient, ServiceAuthProperties authProperties) {
        this.orderManagementRestClient = orderManagementRestClient;
        this.authProperties = authProperties;
    }

    public OrderResponseDto createOrder(
            String userId,
            List<OrderItem> orderItems,
            OrderPricing pricing,
            CheckoutRequest checkoutRequest
    ) {
        PaymentRequest payReq = checkoutRequest.payment();
        var delivery = checkoutRequest.deliveryAddress();

        List<OrderItemPayload> itemsPayload = orderItems.stream()
                .map(item -> new OrderItemPayload(
                        String.valueOf(item.getProductId()),
                        item.getSku(),
                        item.getProductName(),
                        item.getImageUrl(),
                        item.getQuantity(),
                        item.getUnitPrice(),
                        item.getOriginalUnitPrice()
                ))
                .toList();

        var addressPayload = new DeliveryAddressPayload(
                delivery.fullName(),
                delivery.phoneNumber(),
                delivery.email(),
                delivery.addressLine1(),
                delivery.addressLine2(),
                delivery.city(),
                delivery.state(),
                delivery.postalCode(),
                delivery.country(),
                delivery.deliveryInstructions()
        );

        var instrumentPayload = new PaymentInstrumentPayload(
                payReq.cardNumber(),
                payReq.cardLast4(),
                payReq.cardHolderName(),
                payReq.cardBrand(),
                payReq.expiryMonth(),
                payReq.expiryYear(),
                payReq.cvv(),
                payReq.upiId(),
                payReq.bankCode(),
                payReq.bankName(),
                payReq.walletProvider(),
                payReq.walletPhone(),
                payReq.bnplProvider(),
                payReq.preferredGateway(),
                Boolean.TRUE.equals(payReq.simulateFailure())
        );

        var createPayload = new CreateOrderPayload(
                userId,
                delivery.email(),
                itemsPayload,
                addressPayload,
                payReq.method(),
                instrumentPayload,
                pricing.getShippingFee(),
                pricing.getTaxAmount(),
                pricing.getTotalSavings(),
                pricing.getCurrency(),
                checkoutRequest.orderNotes(),
                true
        );

        try {
            OrderManagementOrderResponse response = orderManagementRestClient.post()
                    .uri("/api/v1/orders")
                    .header("X-User-Id", userId)
                    .header("X-Internal-Service-Secret", authProperties.getInternalServiceSecret())
                    .body(createPayload)
                    .retrieve()
                    .body(OrderManagementOrderResponse.class);
            if (response == null) {
                throw new ExternalServiceException("Empty response from Order Management Service", null);
            }
            return toOrderResponseDto(response, payReq);
        } catch (HttpClientErrorException.Conflict ex) {
            throw new InsufficientStockException("Insufficient stock to place order: " + ex.getResponseBodyAsString());
        } catch (RestClientException ex) {
            throw new ExternalServiceException(
                    "Order Management Service is unavailable or rejected the order: " + ex.getMessage(),
                    ex
            );
        }
    }

    public Optional<OrderResponseDto> getOrderByNumber(String orderNumber) {
        try {
            OrderManagementOrderResponse response = orderManagementRestClient.get()
                    .uri("/api/v1/orders/{orderNumber}", orderNumber)
                    .header("X-Internal-Service-Secret", authProperties.getInternalServiceSecret())
                    .retrieve()
                    .body(OrderManagementOrderResponse.class);
            return Optional.ofNullable(response).map(r -> toOrderResponseDto(r, null));
        } catch (HttpClientErrorException.NotFound ex) {
            throw new ResourceNotFoundException("Order not found: " + orderNumber);
        } catch (RestClientException ex) {
            log.warn("Order Management Service unavailable while fetching order {}: {}", orderNumber, ex.getMessage());
            return Optional.empty();
        }
    }

    public List<OrderResponseDto> getOrdersForUser(String userId) {
        try {
            PagedOrderHistoryResponse response = orderManagementRestClient.get()
                    .uri(uriBuilder -> uriBuilder.path("/api/v1/orders")
                            .queryParam("userId", userId)
                            .queryParam("size", 50)
                            .build())
                    .header("X-Internal-Service-Secret", authProperties.getInternalServiceSecret())
                    .retrieve()
                    .body(PagedOrderHistoryResponse.class);
            if (response == null || response.orders() == null) {
                return List.of();
            }
            return response.orders().stream()
                    .map(r -> toOrderResponseDto(r, null))
                    .toList();
        } catch (RestClientException ex) {
            log.warn("Order Management Service unavailable while listing orders for {}: {}", userId, ex.getMessage());
            return List.of();
        }
    }

    private OrderResponseDto toOrderResponseDto(OrderManagementOrderResponse source, PaymentRequest payReq) {
        List<OrderItemDto> itemDtos = source.items() == null ? List.of() : source.items().stream()
                .map(i -> new OrderItemDto(
                        parseLongOrNull(i.productId()),
                        i.sku(),
                        i.productName(),
                        null,
                        null,
                        i.imageUrl(),
                        i.unitPrice(),
                        i.originalUnitPrice(),
                        source.pricing() != null ? source.pricing().currency() : "USD",
                        i.quantity(),
                        i.lineTotal(),
                        BigDecimal.ZERO
                ))
                .toList();

        OrderResponseDto.DeliveryAddressDto addrDto = source.deliveryAddress() == null ? null
                : new OrderResponseDto.DeliveryAddressDto(
                source.deliveryAddress().fullName(),
                source.deliveryAddress().phoneNumber(),
                source.deliveryAddress().email(),
                source.deliveryAddress().addressLine1(),
                source.deliveryAddress().addressLine2(),
                source.deliveryAddress().city(),
                source.deliveryAddress().state(),
                source.deliveryAddress().postalCode(),
                source.deliveryAddress().country(),
                source.deliveryAddress().deliveryInstructions()
        );

        OrderResponseDto.PaymentDetailsDto paymentDto = new OrderResponseDto.PaymentDetailsDto(
                source.paymentMethod(),
                source.paymentStatus(),
                source.paymentTransactionId(),
                source.paymentReceiptNumber(),
                payReq != null ? payReq.cardHolderName() : null,
                payReq != null ? payReq.cardBrand() : null
        );

        OrderResponseDto.OrderPricingDto pricingDto = source.pricing() == null ? null
                : new OrderResponseDto.OrderPricingDto(
                source.pricing().itemCount(),
                source.pricing().totalQuantity(),
                source.pricing().subtotal(),
                source.pricing().discountTotal(),
                source.pricing().shippingFee(),
                source.pricing().taxAmount(),
                source.pricing().totalAmount(),
                source.pricing().currency()
        );

        return new OrderResponseDto(
                source.id(),
                source.orderNumber(),
                source.userId(),
                source.status(),
                itemDtos,
                addrDto,
                paymentDto,
                pricingDto,
                source.orderNotes(),
                source.createdAt()
        );
    }

    private Long parseLongOrNull(String value) {
        if (value == null) return null;
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private record CreateOrderPayload(
            String userId,
            String userEmail,
            List<OrderItemPayload> items,
            DeliveryAddressPayload deliveryAddress,
            PaymentMethod paymentMethod,
            PaymentInstrumentPayload paymentInstrument,
            BigDecimal shippingFee,
            BigDecimal taxAmount,
            BigDecimal discountTotal,
            String currency,
            String orderNotes,
            Boolean requestPaymentProcessing
    ) {
    }

    private record OrderItemPayload(
            String productId,
            String sku,
            String productName,
            String imageUrl,
            Integer quantity,
            BigDecimal unitPrice,
            BigDecimal originalUnitPrice
    ) {
    }

    private record DeliveryAddressPayload(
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

    private record PaymentInstrumentPayload(
            String cardNumber,
            String cardLast4,
            String cardHolderName,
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

    private record OrderManagementOrderResponse(
            String id,
            String orderNumber,
            String confirmationNumber,
            String userId,
            String userEmail,
            OrderStatus status,
            PaymentMethod paymentMethod,
            String paymentStatus,
            String paymentTransactionId,
            String paymentReceiptNumber,
            List<OrderManagementItem> items,
            DeliveryAddressPayload deliveryAddress,
            OrderManagementPricing pricing,
            String orderNotes,
            Instant createdAt
    ) {
    }

    private record OrderManagementItem(
            String id,
            String productId,
            String sku,
            String productName,
            String imageUrl,
            Integer quantity,
            BigDecimal unitPrice,
            BigDecimal originalUnitPrice,
            BigDecimal lineTotal
    ) {
    }

    private record OrderManagementPricing(
            int itemCount,
            int totalQuantity,
            BigDecimal subtotal,
            BigDecimal discountTotal,
            BigDecimal shippingFee,
            BigDecimal taxAmount,
            BigDecimal totalAmount,
            String currency
    ) {
    }

    private record PagedOrderHistoryResponse(
            List<OrderManagementOrderResponse> orders
    ) {
    }
}
