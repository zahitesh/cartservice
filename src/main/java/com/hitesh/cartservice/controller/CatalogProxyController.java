package com.hitesh.cartservice.controller;

import com.hitesh.cartservice.client.ProductCatalogClient;
import com.hitesh.cartservice.dto.CatalogPageDto;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/catalog")
@RequiredArgsConstructor
public class CatalogProxyController {

    private final ProductCatalogClient productCatalogClient;

    @GetMapping("/products")
    public CatalogPageDto browseCatalogProducts(
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "8") int size
    ) {
        return productCatalogClient.browseProducts(q, page, size);
    }
}
