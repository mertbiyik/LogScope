package com.logscope.config;

import com.logscope.domain.LogDocument;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.SmartLifecycle;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;
import org.springframework.data.elasticsearch.core.IndexOperations;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
        name = "logscope.elasticsearch.initialize-index",
        havingValue = "true",
        matchIfMissing = true)
public class ElasticsearchIndexInitializer implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(ElasticsearchIndexInitializer.class);

    private final ElasticsearchOperations elasticsearchOperations;
    private volatile boolean running;

    public ElasticsearchIndexInitializer(ElasticsearchOperations elasticsearchOperations) {
        this.elasticsearchOperations = elasticsearchOperations;
    }

    @Override
    public void start() {
        IndexOperations indexOperations = elasticsearchOperations.indexOps(LogDocument.class);
        if (!indexOperations.exists()) {
            indexOperations.createWithMapping();
            log.info("Created Elasticsearch index '{}' with explicit mappings", LogDocument.INDEX_NAME);
        }
        this.running = true;
    }

    @Override
    public void stop() {
        this.running = false;
    }

    @Override
    public boolean isRunning() {
        return this.running;
    }

    @Override
    public int getPhase() {
        // Must run before RabbitListenerEndpointRegistry (Integer.MAX_VALUE) starts consuming queued messages
        return 0;
    }
}
