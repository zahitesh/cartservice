package com.hitesh.cartservice.controller;

import com.hitesh.cartservice.dto.CheckoutRequest;
import com.hitesh.cartservice.dto.OrderResponseDto;
import com.hitesh.cartservice.service.CheckoutService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class CheckoutController {

    private final CheckoutService checkoutService;

    @PostMapping("/checkout")
    public ResponseEntity<OrderResponseDto> checkout(
            @RequestHeader(value = "X-User-Id", required = false) String headerUserId,
            @Valid @RequestBody CheckoutRequest request
    ) {
        String effectiveUserId = resolveUserId(request.userId(), headerUserId);
        OrderResponseDto order = checkoutService.checkout(effectiveUserId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(order);
    }

    @GetMapping("/orders/{orderNumber}")
    public OrderResponseDto getOrder(@PathVariable String orderNumber) {
        return checkoutService.getOrderByNumber(orderNumber);
    }

    @GetMapping("/orders")
    public List<OrderResponseDto> getOrders(
            @RequestParam(required = false) String userId,
            @RequestHeader(value = "X-User-Id", required = false) String headerUserId
    ) {
        return checkoutService.getOrdersForUser(resolveUserId(userId, headerUserId));
    }

    private String resolveUserId(String primary, String fallback) {
        if (primary != null && !primary.isBlank()) {
            return primary.trim();
        }
        if (fallback != null && !fallback.isBlank()) {
            return fallback.trim();
        }
        return "guest";
    }
}
