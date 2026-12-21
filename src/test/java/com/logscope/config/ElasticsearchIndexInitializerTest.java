package com.logscope.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.logscope.domain.LogDocument;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;
import org.springframework.data.elasticsearch.core.IndexOperations;

@ExtendWith(MockitoExtension.class)
class ElasticsearchIndexInitializerTest {

    @Mock
    private ElasticsearchOperations elasticsearchOperations;

    @Mock
    private IndexOperations indexOperations;

    @Test
    void startCreatesIndexWithExplicitMappingsBeforeRabbitListenersStart() {
        when(elasticsearchOperations.indexOps(LogDocument.class)).thenReturn(indexOperations);
        when(indexOperations.exists()).thenReturn(false);

        ElasticsearchIndexInitializer initializer = new ElasticsearchIndexInitializer(elasticsearchOperations);

        assertThat(initializer.getPhase()).isLessThan(Integer.MAX_VALUE);
        assertThat(initializer.isRunning()).isFalse();

        initializer.start();

        verify(indexOperations).createWithMapping();
        assertThat(initializer.isRunning()).isTrue();

        initializer.stop();
        assertThat(initializer.isRunning()).isFalse();
    }

    @Test
    void startSkipsCreationWhenIndexAlreadyExists() {
        when(elasticsearchOperations.indexOps(LogDocument.class)).thenReturn(indexOperations);
        when(indexOperations.exists()).thenReturn(true);

        ElasticsearchIndexInitializer initializer = new ElasticsearchIndexInitializer(elasticsearchOperations);
        initializer.start();

        verify(indexOperations, never()).createWithMapping();
        assertThat(initializer.isRunning()).isTrue();
    }
}
