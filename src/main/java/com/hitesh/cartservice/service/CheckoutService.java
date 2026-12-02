package com.hitesh.cartservice.service;

import com.hitesh.cartservice.cache.CartCacheService;
import com.hitesh.cartservice.client.OrderManagementClient;
import com.hitesh.cartservice.client.ProductCatalogClient;
import com.hitesh.cartservice.dto.CatalogProductDto;
import com.hitesh.cartservice.dto.CheckoutRequest;
import com.hitesh.cartservice.dto.DeliveryAddressRequest;
import com.hitesh.cartservice.dto.OrderResponseDto;
import com.hitesh.cartservice.dto.PaymentRequest;
import com.hitesh.cartservice.exception.EmptyCartException;
import com.hitesh.cartservice.exception.InsufficientStockException;
import com.hitesh.cartservice.exception.InvalidPaymentException;
import com.hitesh.cartservice.exception.ResourceNotFoundException;
import com.hitesh.cartservice.mapper.CartMapper;
import com.hitesh.cartservice.model.Cart;
import com.hitesh.cartservice.model.CartItem;
import com.hitesh.cartservice.model.DeliveryAddress;
import com.hitesh.cartservice.model.Order;
import com.hitesh.cartservice.model.OrderItem;
import com.hitesh.cartservice.model.OrderPricing;
import com.hitesh.cartservice.model.OrderStatus;
import com.hitesh.cartservice.model.PaymentDetails;
import com.hitesh.cartservice.model.PaymentMethod;
import com.hitesh.cartservice.repository.CartRepository;
import com.hitesh.cartservice.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CheckoutService {

    private static final DateTimeFormatter ORDER_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final CartRepository cartRepository;
    private final OrderRepository orderRepository;
    private final ProductCatalogClient productCatalogClient;
    private final OrderManagementClient orderManagementClient;
    private final PricingService pricingService;
    private final CartMapper cartMapper;
    private final CartService cartService;
    private final CartCacheService cartCacheService;

    public OrderResponseDto checkout(String userId, CheckoutRequest request) {
        String normalizedUserId = cartService.normalizeUserId(userId);
        Cart cart = cartRepository.findByUserId(normalizedUserId)
                .orElseThrow(() -> new EmptyCartException("Cannot checkout: cart is empty for user " + normalizedUserId));

        if (cart.getItems() == null || cart.getItems().isEmpty()) {
            throw new EmptyCartException("Cannot checkout: cart is empty for user " + normalizedUserId);
        }

        validateAndRefreshCartItems(cart);
        validateAndProcessPayment(request.payment());

        List<OrderItem> orderItems = cart.getItems().stream()
                .map(pricingService::toOrderItem)
                .toList();

        String currency = cart.getCurrency() != null ? cart.getCurrency() : "USD";
        OrderPricing pricing = pricingService.calculateOrderPricing(orderItems, currency);

        OrderResponseDto createdOrder = orderManagementClient.createOrder(
                normalizedUserId,
                orderItems,
                pricing,
                request
        );

        Instant now = Instant.now();
        cart.getItems().clear();
        cart.setUpdatedAt(now);
        cartRepository.save(cart);
        cartCacheService.evict(normalizedUserId);

        return createdOrder;
    }

    public OrderResponseDto getOrderByNumber(String orderNumber) {
        return orderManagementClient.getOrderByNumber(orderNumber)
                .orElseGet(() -> {
                    Order order = orderRepository.findByOrderNumber(orderNumber)
                            .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + orderNumber));
                    return cartMapper.toOrderResponse(order);
                });
    }

    public List<OrderResponseDto> getOrdersForUser(String userId) {
        String normalizedUserId = cartService.normalizeUserId(userId);
        List<OrderResponseDto> remoteOrders = orderManagementClient.getOrdersForUser(normalizedUserId);
        if (!remoteOrders.isEmpty()) {
            return remoteOrders;
        }
        return orderRepository.findByUserIdOrderByCreatedAtDesc(normalizedUserId).stream()
                .map(cartMapper::toOrderResponse)
                .toList();
    }

    private void validateAndRefreshCartItems(Cart cart) {
        for (CartItem item : cart.getItems()) {
            Optional<CatalogProductDto> catalogOpt = productCatalogClient.fetchProduct(String.valueOf(item.getProductId()));
            if (catalogOpt.isPresent()) {
                CatalogProductDto product = catalogOpt.get();
                if (!product.inStock() || product.stockQuantity() == null || product.stockQuantity() <= 0) {
                    throw new InsufficientStockException("Product '" + product.name() + "' is out of stock");
                }
                if (item.getQuantity() > product.stockQuantity()) {
                    throw new InsufficientStockException(
                            "Insufficient stock for '" + product.name() + "': requested "
                                    + item.getQuantity() + ", available " + product.stockQuantity()
                    );
                }
                item.setUnitPrice(product.price());
                item.setOriginalUnitPrice(product.originalPrice());
                item.setAvailableStock(product.stockQuantity());
                item.setProductName(product.name());
                item.setImageUrl(product.primaryImageUrl());
            } else if (item.getAvailableStock() != null && item.getQuantity() > item.getAvailableStock()) {
                throw new InsufficientStockException(
                        "Insufficient stock for '" + item.getProductName() + "': requested "
                                + item.getQuantity() + ", available " + item.getAvailableStock()
                );
            }
        }
    }

    private DeliveryAddress mapDeliveryAddress(DeliveryAddressRequest req) {
        return DeliveryAddress.builder()
                .fullName(req.fullName().trim())
                .phoneNumber(req.phoneNumber().trim())
                .email(trimToNull(req.email()))
                .addressLine1(req.addressLine1().trim())
                .addressLine2(trimToNull(req.addressLine2()))
                .city(req.city().trim())
                .state(req.state().trim())
                .postalCode(req.postalCode().trim())
                .country(req.country().trim())
                .deliveryInstructions(trimToNull(req.deliveryInstructions()))
                .build();
    }

    private PaymentDetails validateAndProcessPayment(PaymentRequest req) {
        PaymentMethod method = req.method();
        String transactionId = "TXN-" + UUID.randomUUID().toString().substring(0, 12).toUpperCase();

        return switch (method) {
            case CREDIT_CARD, DEBIT_CARD -> buildCardPayment(req, method, transactionId);
            case UPI -> {
                String upiId = trimToNull(req.upiId());
                if (upiId == null || !upiId.matches("^[^@\\s]+@[^@\\s]+$")) {
                    throw new InvalidPaymentException("A valid UPI ID (e.g. name@bank) is required for UPI payments");
                }
                yield PaymentDetails.builder()
                        .method(method)
                        .paymentStatus("PAID")
                        .transactionId(transactionId)
                        .maskedReference(maskUpi(upiId))
                        .build();
            }
            case NET_BANKING -> {
                String bankName = trimToNull(req.bankName());
                if (bankName == null) {
                    throw new InvalidPaymentException("Bank name is required for Net Banking payments");
                }
                yield PaymentDetails.builder()
                        .method(method)
                        .paymentStatus("PAID")
                        .transactionId(transactionId)
                        .maskedReference(bankName)
                        .build();
            }
            case WALLET -> {
                String walletProvider = trimToNull(req.walletProvider());
                if (walletProvider == null) {
                    throw new InvalidPaymentException("Wallet provider is required for Wallet payments");
                }
                yield PaymentDetails.builder()
                        .method(method)
                        .paymentStatus("PAID")
                        .transactionId(transactionId)
                        .maskedReference(walletProvider)
                        .build();
            }
            case BUY_NOW_PAY_LATER -> {
                String bnplProvider = trimToNull(req.bnplProvider());
                if (bnplProvider == null) {
                    throw new InvalidPaymentException("BNPL provider is required for Buy Now Pay Later payments");
                }
                yield PaymentDetails.builder()
                        .method(method)
                        .paymentStatus("PAID")
                        .transactionId(transactionId)
                        .maskedReference(bnplProvider)
                        .build();
            }
            case CASH_ON_DELIVERY -> PaymentDetails.builder()
                    .method(method)
                    .paymentStatus("PENDING_ON_DELIVERY")
                    .transactionId(transactionId)
                    .maskedReference("Pay on delivery")
                    .build();
        };
    }

    private PaymentDetails buildCardPayment(PaymentRequest req, PaymentMethod method, String transactionId) {
        String holder = trimToNull(req.cardHolderName());
        if (holder == null) {
            throw new InvalidPaymentException("Cardholder name is required for card payments");
        }

        String last4 = extractAndValidateLast4(req.cardNumber(), req.cardLast4());
        validateExpiryIfPresent(req.expiryMonth(), req.expiryYear());

        String brand = trimToNull(req.cardBrand());
        if (brand == null) {
            brand = inferCardBrand(req.cardNumber());
        }

        return PaymentDetails.builder()
                .method(method)
                .paymentStatus("PAID")
                .transactionId(transactionId)
                .maskedReference("**** " + last4)
                .cardHolderName(holder)
                .cardBrand(brand)
                .build();
    }

    private String extractAndValidateLast4(String cardNumber, String cardLast4) {
        String digitsOnly = cardNumber != null ? cardNumber.replaceAll("[\\s-]+", "") : "";
        if (!digitsOnly.isEmpty()) {
            if (!digitsOnly.matches("^\\d{12,19}$")) {
                throw new InvalidPaymentException("Card number must contain 12 to 19 digits");
            }
            return digitsOnly.substring(digitsOnly.length() - 4);
        }
        String last4Digits = cardLast4 != null ? cardLast4.trim() : "";
        if (!last4Digits.matches("^\\d{4}$")) {
            throw new InvalidPaymentException("Card number or 4-digit cardLast4 is required for card payments");
        }
        return last4Digits;
    }

    private void validateExpiryIfPresent(Integer month, Integer year) {
        if (month == null && year == null) {
            return;
        }
        if (month == null || year == null || month < 1 || month > 12) {
            throw new InvalidPaymentException("Invalid card expiry month or year");
        }
        int normalizedYear = year < 100 ? 2000 + year : year;
        LocalDate now = LocalDate.now(ZoneOffset.UTC);
        if (normalizedYear < now.getYear() || (normalizedYear == now.getYear() && month < now.getMonthValue())) {
            throw new InvalidPaymentException("Card has expired");
        }
    }

    private String inferCardBrand(String cardNumber) {
        if (cardNumber == null) {
            return "CARD";
        }
        String digits = cardNumber.replaceAll("\\D", "");
        if (digits.startsWith("4")) return "VISA";
        if (digits.startsWith("5")) return "MASTERCARD";
        if (digits.startsWith("34") || digits.startsWith("37")) return "AMEX";
        return "CARD";
    }

    private String maskUpi(String upiId) {
        int atIndex = upiId.indexOf('@');
        String local = upiId.substring(0, atIndex);
        String domain = upiId.substring(atIndex);
        if (local.length() <= 2) {
            return "**" + domain;
        }
        return local.substring(0, 2) + "***" + domain;
    }

    private String generateOrderNumber() {
        String datePart = LocalDate.now(ZoneOffset.UTC).format(ORDER_DATE_FORMAT);
        String randomPart = UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();
        return "ORD-" + datePart + "-" + randomPart;
    }

    private String trimToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
