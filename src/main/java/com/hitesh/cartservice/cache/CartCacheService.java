package com.hitesh.cartservice.cache;

import com.hitesh.cartservice.dto.CartResponseDto;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Fast in-memory TTL cache for user shopping carts (avoids repeated MongoDB reads).
 */
@Component
public class CartCacheService {

    private final boolean enabled;
    private final long ttlSeconds;
    private final Map<String, CacheEntry> cache = new ConcurrentHashMap<>();

    public CartCacheService(
            @Value("${app.cache.enabled:true}") boolean enabled,
            @Value("${app.cache.ttl-seconds:300}") long ttlSeconds
    ) {
        this.enabled = enabled;
        this.ttlSeconds = Math.max(ttlSeconds, 1);
    }

    public Optional<CartResponseDto> get(String userId) {
        if (!enabled || userId == null) {
            return Optional.empty();
        }
        CacheEntry entry = cache.get(userId);
        if (entry == null) {
            return Optional.empty();
        }
        if (entry.expiresAt().isBefore(Instant.now())) {
            cache.remove(userId, entry);
            return Optional.empty();
        }
        return Optional.of(entry.value());
    }

    public void put(String userId, CartResponseDto response) {
        if (!enabled || userId == null || response == null) {
            return;
        }
        cache.put(userId, new CacheEntry(response, Instant.now().plusSeconds(ttlSeconds)));
    }

    public void evict(String userId) {
        if (userId != null) {
            cache.remove(userId);
        }
    }

    private record CacheEntry(CartResponseDto value, Instant expiresAt) {
    }
}
