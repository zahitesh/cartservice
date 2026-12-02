package com.hitesh.cartservice.client;

import com.hitesh.cartservice.dto.CatalogPageDto;
import com.hitesh.cartservice.dto.CatalogProductDto;
import com.hitesh.cartservice.exception.ExternalServiceException;
import com.hitesh.cartservice.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.Optional;

@Slf4j
@Component
@RequiredArgsConstructor
public class ProductCatalogClient {

    private final RestClient productCatalogRestClient;

    public Optional<CatalogProductDto> fetchProduct(String idOrSlug) {
        try {
            CatalogProductDto product = productCatalogRestClient.get()
                    .uri("/api/v1/products/{idOrSlug}", idOrSlug)
                    .retrieve()
                    .body(CatalogProductDto.class);
            return Optional.ofNullable(product);
        } catch (HttpClientErrorException.NotFound ex) {
            throw new ResourceNotFoundException("Product not found in catalog: " + idOrSlug);
        } catch (RestClientException ex) {
            log.warn("Product catalog service unavailable while fetching {}: {}", idOrSlug, ex.getMessage());
            return Optional.empty();
        }
    }

    public CatalogPageDto browseProducts(String query, int page, int size) {
        try {
            return productCatalogRestClient.get()
                    .uri(uriBuilder -> {
                        var builder = uriBuilder.path("/api/v1/products")
                                .queryParam("page", page)
                                .queryParam("size", size);
                        if (query != null && !query.isBlank()) {
                            builder.queryParam("q", query.trim());
                        }
                        return builder.build();
                    })
                    .retrieve()
                    .body(CatalogPageDto.class);
        } catch (RestClientException ex) {
            throw new ExternalServiceException(
                    "Product catalog service is currently unavailable. Please ensure productcatalougeservice is running.",
                    ex
            );
        }
    }
}
