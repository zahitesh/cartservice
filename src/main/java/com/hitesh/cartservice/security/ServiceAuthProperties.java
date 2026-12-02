package com.hitesh.cartservice.security;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "app.security")
public class ServiceAuthProperties {
    private boolean requireAuth = true;
    private String jwtSecret = "scaler-ecomm-super-secret-jwt-key-2026";
    private String internalServiceSecret = "scaler-ecomm-internal-secret-2026";
}
