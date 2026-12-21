package com.logscope.domain;

import java.time.Instant;
import java.util.Map;
import org.springframework.data.annotation.Id;
import org.springframework.data.elasticsearch.annotations.DateFormat;
import org.springframework.data.elasticsearch.annotations.Document;
import org.springframework.data.elasticsearch.annotations.Field;
import org.springframework.data.elasticsearch.annotations.FieldType;

@Document(indexName = LogDocument.INDEX_NAME, createIndex = false)
public class LogDocument {

    public static final String INDEX_NAME = "logscope-logs";

    @Id
    private String id;

    @Field(type = FieldType.Keyword)
    private String projectId;

    @Field(type = FieldType.Keyword)
    private String level;

    @Field(type = FieldType.Keyword)
    private String service;

    @Field(type = FieldType.Text)
    private String message;

    @Field(type = FieldType.Date, format = {DateFormat.date_time, DateFormat.date_optional_time})
    private Instant timestamp;

    @Field(type = FieldType.Date, format = {DateFormat.date_time, DateFormat.date_optional_time})
    private Instant receivedAt;

    @Field(type = FieldType.Keyword)
    private String traceId;

    @Field(type = FieldType.Object, enabled = false)
    private Map<String, Object> metadata;

    public LogDocument() {
    }

    public LogDocument(
            String id,
            String projectId,
            String level,
            String service,
            String message,
            Instant timestamp,
            Instant receivedAt,
            String traceId,
            Map<String, Object> metadata) {
        this.id = id;
        this.projectId = projectId;
        this.level = level;
        this.service = service;
        this.message = message;
        this.timestamp = timestamp;
        this.receivedAt = receivedAt;
        this.traceId = traceId;
        this.metadata = metadata;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getProjectId() {
        return projectId;
    }

    public void setProjectId(String projectId) {
        this.projectId = projectId;
    }

    public String getLevel() {
        return level;
    }

    public void setLevel(String level) {
        this.level = level;
    }

    public String getService() {
        return service;
    }

    public void setService(String service) {
        this.service = service;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public Instant getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(Instant timestamp) {
        this.timestamp = timestamp;
    }

    public Instant getReceivedAt() {
        return receivedAt;
    }

    public void setReceivedAt(Instant receivedAt) {
        this.receivedAt = receivedAt;
    }

    public String getTraceId() {
        return traceId;
    }

    public void setTraceId(String traceId) {
        this.traceId = traceId;
    }

    public Map<String, Object> getMetadata() {
        return metadata;
    }

    public void setMetadata(Map<String, Object> metadata) {
        this.metadata = metadata;
    }
}
