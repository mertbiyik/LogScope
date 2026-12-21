package com.logscope.repository;

import com.logscope.domain.LogDocument;
import org.springframework.data.elasticsearch.repository.ElasticsearchRepository;

public interface LogDocumentRepository extends ElasticsearchRepository<LogDocument, String> {
}
