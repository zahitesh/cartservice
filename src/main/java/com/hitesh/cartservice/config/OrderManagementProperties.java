package com.hitesh.cartservice.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "app.order-management")
public class OrderManagementProperties {

    private String baseUrl = "http://localhost:8085";
}
