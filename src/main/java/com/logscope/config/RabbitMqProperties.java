package com.logscope.config;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@ConfigurationProperties("logscope.rabbitmq")
@Validated
public record RabbitMqProperties(
        @NotBlank(message = "RabbitMQ exchange must not be blank") String exchange,
        @NotBlank(message = "RabbitMQ queue must not be blank") String queue,
        @NotBlank(message = "RabbitMQ routing key must not be blank") String routingKey,
        @NotBlank(message = "RabbitMQ dead-letter exchange must not be blank") String dlx,
        @NotBlank(message = "RabbitMQ dead-letter queue must not be blank") String dlq,
        @NotBlank(message = "RabbitMQ dead-letter routing key must not be blank") String dlqRoutingKey) {
}
