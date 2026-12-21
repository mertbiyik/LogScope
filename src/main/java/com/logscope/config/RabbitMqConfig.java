package com.logscope.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class RabbitMqConfig {

    @Bean
    DirectExchange logsExchange(RabbitMqProperties properties) {
        return new DirectExchange(properties.exchange(), true, false);
    }

    @Bean
    DirectExchange logsDeadLetterExchange(RabbitMqProperties properties) {
        return new DirectExchange(properties.dlx(), true, false);
    }

    @Bean
    Queue logsIngestQueue(RabbitMqProperties properties) {
        return QueueBuilder.durable(properties.queue())
                .deadLetterExchange(properties.dlx())
                .deadLetterRoutingKey(properties.dlqRoutingKey())
                .build();
    }

    @Bean
    Queue logsDeadLetterQueue(RabbitMqProperties properties) {
        return QueueBuilder.durable(properties.dlq()).build();
    }

    @Bean
    Binding logsIngestBinding(Queue logsIngestQueue, DirectExchange logsExchange, RabbitMqProperties properties) {
        return BindingBuilder.bind(logsIngestQueue).to(logsExchange).with(properties.routingKey());
    }

    @Bean
    Binding logsDeadLetterBinding(
            Queue logsDeadLetterQueue,
            DirectExchange logsDeadLetterExchange,
            RabbitMqProperties properties) {
        return BindingBuilder.bind(logsDeadLetterQueue)
                .to(logsDeadLetterExchange)
                .with(properties.dlqRoutingKey());
    }

    @Bean
    MessageConverter jacksonMessageConverter(ObjectMapper objectMapper) {
        return new Jackson2JsonMessageConverter(objectMapper);
    }
}
