package com.logscope.service;

import com.logscope.config.AlertingProperties;
import com.logscope.domain.WebhookDeliveryStatus;
import com.logscope.dto.AlertWebhookPayload;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

@Service
public class WebhookNotificationService {

    private static final Logger log = LoggerFactory.getLogger(WebhookNotificationService.class);

    private final RestClient restClient;

    public WebhookNotificationService(AlertingProperties alertingProperties) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        Duration timeout = Duration.ofMillis(alertingProperties.webhookTimeoutMs());
        requestFactory.setConnectTimeout(timeout);
        requestFactory.setReadTimeout(timeout);
        this.restClient = RestClient.builder()
                .requestFactory(requestFactory)
                .build();
    }

    public WebhookDeliveryStatus send(String webhookUrl, AlertWebhookPayload payload) {
        if (webhookUrl == null || webhookUrl.isBlank()) {
            return WebhookDeliveryStatus.SKIPPED;
        }
        try {
            var response = restClient.post()
                    .uri(webhookUrl)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .toBodilessEntity();
            if (response.getStatusCode().is2xxSuccessful()) {
                return WebhookDeliveryStatus.SENT;
            }
            log.warn(
                    "Alert webhook returned non-2xx status: ruleId={}, status={}",
                    payload.ruleId(),
                    response.getStatusCode().value());
            return WebhookDeliveryStatus.FAILED;
        } catch (RuntimeException ex) {
            log.warn(
                    "Failed to deliver alert webhook: ruleId={}, projectId={}",
                    payload.ruleId(),
                    payload.projectId(),
                    ex);
            return WebhookDeliveryStatus.FAILED;
        }
    }
}
