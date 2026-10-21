package com.quantedge.backend.service;

import java.time.Instant;
import java.util.List;

import com.quantedge.backend.entity.NotificationOutbox;
import com.quantedge.backend.enums.NotificationOutboxStatus;
import com.quantedge.backend.repository.NotificationOutboxRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Delivers {@link NotificationOutbox} rows to n8n as a signed webhook. Gated entirely by
 * {@code N8N_ENABLED}: when disabled (default), this scheduled job never runs at all, so a
 * disabled or unreachable n8n never blocks price sync or alert firing - rows just accumulate as
 * {@code PENDING} until n8n is enabled/reachable, per the Global Rule that both integrations must
 * fail safe.
 */
@Slf4j
@Service
public class NotificationDispatcher {

    private static final List<NotificationOutboxStatus> ELIGIBLE_STATUSES =
            List.of(NotificationOutboxStatus.PENDING, NotificationOutboxStatus.FAILED);

    /** Rows per scheduled tick - bounds how much an extended n8n outage's backlog loads at once. */
    private static final int MAX_BATCH_SIZE = 200;

    private final NotificationOutboxRepository notificationOutboxRepository;
    private final RestClient n8nWebhookRestClient;
    private final WebhookSigner webhookSigner;
    private final boolean enabled;
    private final String webhookUrl;
    private final String webhookSecret;
    private final int maxAttempts;
    private final long baseBackoffSeconds;

    public NotificationDispatcher(
            NotificationOutboxRepository notificationOutboxRepository,
            RestClient n8nWebhookRestClient,
            WebhookSigner webhookSigner,
            @Value("${n8n.enabled:false}") boolean enabled,
            @Value("${n8n.webhook-url:}") String webhookUrl,
            @Value("${n8n.webhook-secret:}") String webhookSecret,
            @Value("${n8n.dispatcher.max-attempts:6}") int maxAttempts,
            @Value("${n8n.dispatcher.base-backoff-seconds:30}") long baseBackoffSeconds) {
        this.notificationOutboxRepository = notificationOutboxRepository;
        this.n8nWebhookRestClient = n8nWebhookRestClient;
        this.webhookSigner = webhookSigner;
        this.enabled = enabled;
        this.webhookUrl = webhookUrl;
        this.webhookSecret = webhookSecret;
        this.maxAttempts = maxAttempts;
        this.baseBackoffSeconds = baseBackoffSeconds;
    }

    @Scheduled(fixedRateString = "${n8n.dispatcher.fixed-rate-ms:10000}")
    public void dispatchPending() {
        if (!enabled) {
            return;
        }
        if (!StringUtils.hasText(webhookUrl) || !StringUtils.hasText(webhookSecret)) {
            log.warn(
                    "N8N_ENABLED is true but N8N_WEBHOOK_URL/N8N_WEBHOOK_SECRET are not configured; skipping dispatch");
            return;
        }

        List<NotificationOutbox> due = notificationOutboxRepository.findByStatusInAndNextAttemptAtBefore(
                ELIGIBLE_STATUSES, Instant.now(), PageRequest.of(0, MAX_BATCH_SIZE));
        for (NotificationOutbox outbox : due) {
            attempt(outbox);
        }
    }

    @Transactional
    void attempt(NotificationOutbox outbox) {
        String timestamp = String.valueOf(Instant.now().toEpochMilli());
        String signature = webhookSigner.sign(timestamp, outbox.getPayloadJson(), webhookSecret);

        try {
            n8nWebhookRestClient
                    .post()
                    .uri(webhookUrl)
                    .header("X-QuantEdge-Timestamp", timestamp)
                    .header("X-QuantEdge-Signature", "sha256=" + signature)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(outbox.getPayloadJson())
                    .retrieve()
                    .toBodilessEntity();

            outbox.setStatus(NotificationOutboxStatus.SENT);
            outbox.setLastAttemptAt(Instant.now());
            outbox.setAttemptCount(outbox.getAttemptCount() + 1);
            outbox.setLastError(null);
        } catch (RestClientException ex) {
            handleFailure(outbox, describeFailure(ex));
        } catch (Exception ex) {
            handleFailure(outbox, ex.getMessage());
        }

        notificationOutboxRepository.save(outbox);
    }

    private void handleFailure(NotificationOutbox outbox, String error) {
        int attempts = outbox.getAttemptCount() + 1;
        outbox.setAttemptCount(attempts);
        outbox.setLastAttemptAt(Instant.now());
        outbox.setLastError(error == null ? "Unknown error" : error.substring(0, Math.min(error.length(), 500)));

        if (attempts >= maxAttempts) {
            outbox.setStatus(NotificationOutboxStatus.DEAD);
            log.warn("Notification outbox {} exhausted {} attempts; marking DEAD", outbox.getId(), attempts);
        } else {
            outbox.setStatus(NotificationOutboxStatus.FAILED);
            long backoffSeconds = baseBackoffSeconds * (1L << Math.min(attempts, 10));
            outbox.setNextAttemptAt(Instant.now().plusSeconds(backoffSeconds));
        }
    }

    private String describeFailure(RestClientException ex) {
        if (ex instanceof HttpStatusCodeException httpEx) {
            HttpStatusCode status = httpEx.getStatusCode();
            return "HTTP " + status.value();
        }
        return ex.getMessage();
    }
}
