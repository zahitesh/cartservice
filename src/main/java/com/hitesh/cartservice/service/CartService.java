package com.hitesh.cartservice.service;

import com.hitesh.cartservice.cache.CartCacheService;
import com.hitesh.cartservice.client.ProductCatalogClient;
import com.hitesh.cartservice.dto.AddToCartRequest;
import com.hitesh.cartservice.dto.CartResponseDto;
import com.hitesh.cartservice.dto.CatalogProductDto;
import com.hitesh.cartservice.exception.InsufficientStockException;
import com.hitesh.cartservice.exception.ResourceNotFoundException;
import com.hitesh.cartservice.kafka.CartEvent;
import com.hitesh.cartservice.kafka.CartEventProducer;
import com.hitesh.cartservice.mapper.CartMapper;
import com.hitesh.cartservice.model.Cart;
import com.hitesh.cartservice.model.CartItem;
import com.hitesh.cartservice.repository.CartRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CartService {

    private final CartRepository cartRepository;
    private final ProductCatalogClient productCatalogClient;
    private final CartMapper cartMapper;
    private final CartCacheService cartCacheService;
    private final CartEventProducer cartEventProducer;

    public CartResponseDto getCart(String userId) {
        String normalizedUserId = normalizeUserId(userId);
        Optional<CartResponseDto> cached = cartCacheService.get(normalizedUserId);
        if (cached.isPresent()) {
            return cached.get();
        }
        Optional<Cart> existing = cartRepository.findByUserId(normalizedUserId);
        if (existing.isEmpty()) {
            Cart emptyCart = Cart.builder()
                    .userId(normalizedUserId)
                    .currency("USD")
                    .items(new ArrayList<>())
                    .build();
            CartResponseDto response = cartMapper.toCartResponse(emptyCart);
            cartCacheService.put(normalizedUserId, response);
            return response;
        }

        Cart cart = existing.get();
        if (refreshCartItemsFromCatalog(cart)) {
            cart.setUpdatedAt(Instant.now());
            cart = cartRepository.save(cart);
        }
        CartResponseDto response = cartMapper.toCartResponse(cart);
        cartCacheService.put(normalizedUserId, response);
        return response;
    }

    public CartResponseDto addToCart(String userId, AddToCartRequest request) {
        String normalizedUserId = normalizeUserId(userId);
        int quantityToAdd = request.resolvedQuantity();
        if (quantityToAdd <= 0) {
            throw new IllegalArgumentException("Quantity must be at least 1");
        }

        String lookupKey = resolveLookupKey(request);
        Optional<CatalogProductDto> catalogProduct = productCatalogClient.fetchProduct(lookupKey);

        ResolvedProduct resolved = catalogProduct
                .map(this::fromCatalog)
                .orElseGet(() -> fromFallbackRequest(request));

        Instant now = Instant.now();
        Cart cart = cartRepository.findByUserId(normalizedUserId)
                .orElseGet(() -> Cart.builder()
                        .userId(normalizedUserId)
                        .currency(resolved.currency())
                        .items(new ArrayList<>())
                        .createdAt(now)
                        .updatedAt(now)
                        .build());

        if (cart.getItems() == null) {
            cart.setItems(new ArrayList<>());
        }

        Optional<CartItem> existingItemOpt = cart.getItems().stream()
                .filter(item -> item.getProductId().equals(resolved.productId()))
                .findFirst();

        int targetQuantity = existingItemOpt
                .map(item -> item.getQuantity() + quantityToAdd)
                .orElse(quantityToAdd);

        validateStock(resolved.productName(), resolved.inStock(), resolved.availableStock(), targetQuantity);

        if (existingItemOpt.isPresent()) {
            CartItem item = existingItemOpt.get();
            applyProductDetails(item, resolved, targetQuantity, now);
        } else {
            CartItem newItem = CartItem.builder()
                    .addedAt(now)
                    .build();
            applyProductDetails(newItem, resolved, targetQuantity, now);
            cart.getItems().add(newItem);
        }

        cart.setCurrency(resolved.currency());
        cart.setUpdatedAt(now);
        Cart saved = cartRepository.save(cart);
        CartResponseDto response = cartMapper.toCartResponse(saved);
        cartCacheService.put(normalizedUserId, response);
        publishCartEvent("CART_ITEM_ADDED", normalizedUserId, resolved.productId(), resolved.productName(),
                targetQuantity, resolved.unitPrice(), response);
        return response;
    }

    public CartResponseDto updateItemQuantity(String userId, Long productId, int quantity) {
        if (quantity < 0) {
            throw new IllegalArgumentException("Quantity cannot be negative");
        }
        if (quantity == 0) {
            return removeItem(userId, productId);
        }

        String normalizedUserId = normalizeUserId(userId);
        Cart cart = getExistingCartOrThrow(normalizedUserId);
        CartItem item = findItemOrThrow(cart, productId);

        Optional<CatalogProductDto> catalogProduct = productCatalogClient.fetchProduct(String.valueOf(productId));
        Instant now = Instant.now();

        if (catalogProduct.isPresent()) {
            ResolvedProduct resolved = fromCatalog(catalogProduct.get());
            validateStock(resolved.productName(), resolved.inStock(), resolved.availableStock(), quantity);
            applyProductDetails(item, resolved, quantity, now);
        } else {
            boolean inStock = item.getAvailableStock() == null || item.getAvailableStock() > 0;
            validateStock(item.getProductName(), inStock, item.getAvailableStock(), quantity);
            item.setQuantity(quantity);
            item.setUpdatedAt(now);
        }

        cart.setUpdatedAt(now);
        Cart saved = cartRepository.save(cart);
        CartResponseDto response = cartMapper.toCartResponse(saved);
        cartCacheService.put(normalizedUserId, response);
        publishCartEvent("CART_ITEM_UPDATED", normalizedUserId, productId, item.getProductName(),
                quantity, item.getUnitPrice(), response);
        return response;
    }

    public CartResponseDto removeItem(String userId, Long productId) {
        String normalizedUserId = normalizeUserId(userId);
        Cart cart = getExistingCartOrThrow(normalizedUserId);

        boolean removed = cart.getItems().removeIf(item -> item.getProductId().equals(productId));
        if (!removed) {
            throw new ResourceNotFoundException("Product " + productId + " is not in cart for user: " + normalizedUserId);
        }

        cart.setUpdatedAt(Instant.now());
        Cart saved = cartRepository.save(cart);
        CartResponseDto response = cartMapper.toCartResponse(saved);
        cartCacheService.put(normalizedUserId, response);
        publishCartEvent("CART_ITEM_REMOVED", normalizedUserId, productId, null, 0, null, response);
        return response;
    }

    public CartResponseDto clearCart(String userId) {
        String normalizedUserId = normalizeUserId(userId);
        Optional<Cart> existing = cartRepository.findByUserId(normalizedUserId);
        if (existing.isEmpty()) {
            return getCart(normalizedUserId);
        }

        Cart cart = existing.get();
        cart.getItems().clear();
        cart.setUpdatedAt(Instant.now());
        Cart saved = cartRepository.save(cart);
        CartResponseDto response = cartMapper.toCartResponse(saved);
        cartCacheService.put(normalizedUserId, response);
        publishCartEvent("CART_CLEARED", normalizedUserId, null, null, 0, null, response);
        return response;
    }

    private void publishCartEvent(
            String eventType,
            String userId,
            Long productId,
            String productName,
            Integer quantity,
            BigDecimal unitPrice,
            CartResponseDto response
    ) {
        cartEventProducer.publish(new CartEvent(
                UUID.randomUUID().toString(),
                eventType,
                userId,
                productId,
                productName,
                quantity,
                unitPrice,
                response.summary().totalQuantity(),
                response.summary().estimatedTotal(),
                response.currency(),
                Instant.now()
        ));
    }

    public boolean refreshCartItemsFromCatalog(Cart cart) {
        if (cart.getItems() == null || cart.getItems().isEmpty()) {
            return false;
        }
        boolean changed = false;
        Instant now = Instant.now();
        for (CartItem item : cart.getItems()) {
            try {
                Optional<CatalogProductDto> refreshed = productCatalogClient.fetchProduct(String.valueOf(item.getProductId()));
                if (refreshed.isPresent()) {
                    ResolvedProduct resolved = fromCatalog(refreshed.get());
                    if (!resolved.unitPrice().equals(item.getUnitPrice())
                            || !java.util.Objects.equals(resolved.availableStock(), item.getAvailableStock())
                            || !resolved.productName().equals(item.getProductName())) {
                        applyProductDetails(item, resolved, item.getQuantity(), now);
                        changed = true;
                    }
                }
            } catch (ResourceNotFoundException ex) {
                // Keep snapshot when product was removed from catalog so user can review/remove it explicitly.
            }
        }
        return changed;
    }

    public String normalizeUserId(String userId) {
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("User ID must not be blank");
        }
        return userId.trim();
    }

    private Cart getExistingCartOrThrow(String userId) {
        return cartRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Cart not found for user: " + userId));
    }

    private CartItem findItemOrThrow(Cart cart, Long productId) {
        return cart.getItems().stream()
                .filter(item -> item.getProductId().equals(productId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Product " + productId + " is not in cart for user: " + cart.getUserId()));
    }

    private String resolveLookupKey(AddToCartRequest request) {
        if (request.productId() != null) {
            return String.valueOf(request.productId());
        }
        if (request.productSlug() != null && !request.productSlug().isBlank()) {
            return request.productSlug().trim();
        }
        throw new IllegalArgumentException("Either productId or productSlug must be provided");
    }

    private ResolvedProduct fromCatalog(CatalogProductDto dto) {
        return new ResolvedProduct(
                dto.id(),
                dto.sku(),
                dto.name(),
                dto.slug(),
                dto.brand(),
                dto.primaryImageUrl(),
                dto.price(),
                dto.originalPrice(),
                dto.currency() != null ? dto.currency() : "USD",
                dto.stockQuantity(),
                dto.inStock()
        );
    }

    private ResolvedProduct fromFallbackRequest(AddToCartRequest request) {
        if (request.productId() == null || request.productName() == null || request.productName().isBlank() || request.unitPrice() == null) {
            throw new IllegalArgumentException(
                    "Product catalog service is unavailable. Provide productId, productName, and unitPrice, or start productcatalougeservice."
            );
        }
        return new ResolvedProduct(
                request.productId(),
                request.sku(),
                request.productName().trim(),
                request.productSlug(),
                request.brand(),
                request.imageUrl(),
                request.unitPrice(),
                request.originalUnitPrice(),
                request.currency() != null && !request.currency().isBlank() ? request.currency() : "USD",
                null,
                true
        );
    }

    private void validateStock(String productName, boolean inStock, Integer availableStock, int requestedQuantity) {
        if (!inStock || (availableStock != null && availableStock <= 0)) {
            throw new InsufficientStockException("Product '" + productName + "' is currently out of stock");
        }
        if (availableStock != null && requestedQuantity > availableStock) {
            throw new InsufficientStockException(
                    "Requested quantity (" + requestedQuantity + ") exceeds available stock (" + availableStock + ") for '" + productName + "'"
            );
        }
    }

    private void applyProductDetails(CartItem item, ResolvedProduct resolved, int quantity, Instant now) {
        item.setProductId(resolved.productId());
        item.setSku(resolved.sku());
        item.setProductName(resolved.productName());
        item.setProductSlug(resolved.productSlug());
        item.setBrand(resolved.brand());
        item.setImageUrl(resolved.imageUrl());
        item.setUnitPrice(resolved.unitPrice());
        item.setOriginalUnitPrice(resolved.originalUnitPrice());
        item.setCurrency(resolved.currency());
        item.setAvailableStock(resolved.availableStock());
        item.setQuantity(quantity);
        item.setUpdatedAt(now);
    }

    private record ResolvedProduct(
            Long productId,
            String sku,
            String productName,
            String productSlug,
            String brand,
            String imageUrl,
            BigDecimal unitPrice,
            BigDecimal originalUnitPrice,
            String currency,
            Integer availableStock,
            boolean inStock
    ) {
    }
}
