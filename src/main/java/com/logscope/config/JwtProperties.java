package com.logscope.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@ConfigurationProperties("logscope.security.jwt")
@Validated
public record JwtProperties(
        @NotBlank(message = "JWT secret must not be blank") String secret,
        @Positive(message = "JWT expiration must be positive") long expirationMs) {
}
