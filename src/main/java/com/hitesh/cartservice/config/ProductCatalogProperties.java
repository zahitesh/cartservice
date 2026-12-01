package com.hitesh.cartservice.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "app.product-catalog")
public class ProductCatalogProperties {

    private String baseUrl = "http://localhost:8080";
}
