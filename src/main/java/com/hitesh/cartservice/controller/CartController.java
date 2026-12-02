package com.hitesh.cartservice.controller;

import com.hitesh.cartservice.dto.AddToCartRequest;
import com.hitesh.cartservice.dto.CartResponseDto;
import com.hitesh.cartservice.dto.CheckoutRequest;
import com.hitesh.cartservice.dto.OrderResponseDto;
import com.hitesh.cartservice.dto.UpdateCartItemRequest;
import com.hitesh.cartservice.service.CartService;
import com.hitesh.cartservice.service.CheckoutService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/carts")
@RequiredArgsConstructor
public class CartController {

    private final CartService cartService;
    private final CheckoutService checkoutService;

    @GetMapping("/{userId}")
    public CartResponseDto getCart(@PathVariable String userId) {
        return cartService.getCart(userId);
    }

    @PostMapping("/{userId}/items")
    public ResponseEntity<CartResponseDto> addToCart(
            @PathVariable String userId,
            @Valid @RequestBody AddToCartRequest request
    ) {
        CartResponseDto updated = cartService.addToCart(userId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(updated);
    }

    @PutMapping("/{userId}/items/{productId}")
    public CartResponseDto updateItemQuantity(
            @PathVariable String userId,
            @PathVariable Long productId,
            @Valid @RequestBody UpdateCartItemRequest request
    ) {
        return cartService.updateItemQuantity(userId, productId, request.quantity());
    }

    @DeleteMapping("/{userId}/items/{productId}")
    public CartResponseDto removeItem(
            @PathVariable String userId,
            @PathVariable Long productId
    ) {
        return cartService.removeItem(userId, productId);
    }

    @DeleteMapping("/{userId}")
    public CartResponseDto clearCart(@PathVariable String userId) {
        return cartService.clearCart(userId);
    }

    @PostMapping("/{userId}/checkout")
    public ResponseEntity<OrderResponseDto> checkout(
            @PathVariable String userId,
            @Valid @RequestBody CheckoutRequest request
    ) {
        OrderResponseDto order = checkoutService.checkout(userId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(order);
    }

    @GetMapping("/{userId}/orders")
    public List<OrderResponseDto> listUserOrders(@PathVariable String userId) {
        return checkoutService.getOrdersForUser(userId);
    }
}
