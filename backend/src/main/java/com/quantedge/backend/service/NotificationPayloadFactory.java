package com.quantedge.backend.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.quantedge.backend.cache.ActiveAlertSnapshot;
import com.quantedge.backend.enums.AlertConditionType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Builds the webhook payload sent to n8n for a fired alert. Deliberately carries no PII (no
 * email, no user id) and no secrets - only the alert/market facts needed to compose a
 * notification message - per the Global Rule that the payload must contain no sensitive personal
 * data. Routing to an actual inbox/chat is a static destination configured inside the n8n
 * workflow itself; see {@code docs/integration-decisions.md} for why per-user contact info isn't
 * modeled here (no such entity exists in the current schema).
 */
@Slf4j
@Component
public class NotificationPayloadFactory {

    private final ObjectMapper objectMapper;

    public NotificationPayloadFactory(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public record AlertNotificationPayload(
            UUID alertId,
            String symbol,
            AlertConditionType conditionType,
            BigDecimal threshold,
            BigDecimal price,
            BigDecimal observedValue,
            Instant firedAt) {}

    public String toJson(
            ActiveAlertSnapshot snapshot, String symbol, BigDecimal price, BigDecimal observedValue, Instant firedAt) {
        AlertNotificationPayload payload = new AlertNotificationPayload(
                snapshot.alertId(),
                symbol,
                snapshot.conditionType(),
                snapshot.threshold(),
                price,
                observedValue,
                firedAt);
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (Exception ex) {
            log.error("Failed to serialize alert notification payload for alertId={}", snapshot.alertId(), ex);
            return "{}";
        }
    }
}
