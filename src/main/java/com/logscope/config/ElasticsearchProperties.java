package com.logscope.config;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@ConfigurationProperties("logscope.elasticsearch")
@Validated
public record ElasticsearchProperties(
        @NotBlank(message = "Elasticsearch index name must not be blank") String indexName,
        boolean initializeIndex) {
}
