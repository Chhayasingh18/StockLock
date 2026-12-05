package com.stocklock.config;

import jakarta.annotation.PostConstruct;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.util.Base64;

@Configuration
@ConfigurationProperties(prefix = "stocklock.security.jwt")
public class JwtProperties {

    private String secret;
    private long expirationMinutes = 30;
    private String issuer = "stocklock-api";

    @PostConstruct
    public void validate() {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("JWT secret must be configured via stocklock.security.jwt.secret");
        }
        try {
            byte[] decoded = Base64.getDecoder().decode(secret);
            if (decoded.length < 32) {
                throw new IllegalStateException("JWT secret must decode to at least 32 bytes (256 bits) for HMAC-SHA256");
            }
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("JWT secret must be a valid Base64 encoded string", e);
        }
    }

    public String getSecret() {
        return secret;
    }

    public void setSecret(String secret) {
        this.secret = secret;
    }

    public long getExpirationMinutes() {
        return expirationMinutes;
    }

    public void setExpirationMinutes(long expirationMinutes) {
        this.expirationMinutes = expirationMinutes;
    }

    public String getIssuer() {
        return issuer;
    }

    public void setIssuer(String issuer) {
        this.issuer = issuer;
    }
}
