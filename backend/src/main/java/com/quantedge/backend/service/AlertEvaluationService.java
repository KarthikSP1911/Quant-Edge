package com.quantedge.backend.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.quantedge.backend.cache.ActiveAlertSnapshot;
import com.quantedge.backend.cache.ActiveAlertsCache;
import com.quantedge.backend.entity.Alert;
import com.quantedge.backend.entity.NotificationOutbox;
import com.quantedge.backend.enums.AlertConditionType;
import com.quantedge.backend.enums.AlertStatus;
import com.quantedge.backend.repository.AlertRepository;
import com.quantedge.backend.repository.NotificationOutboxRepository;
import com.quantedge.backend.sse.OrderSseRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Evaluates every active alert on a symbol against each synced price. Hooked into the existing
 * {@code stock-prices} Kafka flow by {@link com.quantedge.backend.kafka.consumer.AlertEvaluatorConsumer}
 * as a second, independent consumer group - it never touches {@code OrderMatcherService} or the
 * matching path, and a failure here cannot affect order matching.
 *
 * <p>Fires unconditionally (independent of {@code N8N_ENABLED}): firing records a
 * {@link NotificationOutbox} row and pushes an SSE event, and is core alert behavior, not an
 * n8n-dependent one. Only the outbound webhook delivery in {@link NotificationDispatcher} is
 * gated by the flag - see {@code docs/integration-decisions.md}.
 */
@Slf4j
@Service
public class AlertEvaluationService {

    private final ActiveAlertsCache activeAlertsCache;
    private final AlertRepository alertRepository;
    private final NotificationOutboxRepository notificationOutboxRepository;
    private final OrderSseRegistry sseRegistry;
    private final NotificationPayloadFactory payloadFactory;

    public AlertEvaluationService(
            ActiveAlertsCache activeAlertsCache,
            AlertRepository alertRepository,
            NotificationOutboxRepository notificationOutboxRepository,
            OrderSseRegistry sseRegistry,
            NotificationPayloadFactory payloadFactory) {
        this.activeAlertsCache = activeAlertsCache;
        this.alertRepository = alertRepository;
        this.notificationOutboxRepository = notificationOutboxRepository;
        this.sseRegistry = sseRegistry;
        this.payloadFactory = payloadFactory;
    }

    public void evaluateSymbol(String symbol, BigDecimal price) {
        List<ActiveAlertSnapshot> snapshots = activeAlertsForSymbol(symbol);
        for (ActiveAlertSnapshot snapshot : snapshots) {
            if (conditionMet(snapshot.conditionType(), snapshot.threshold(), price)) {
                tryFire(snapshot, symbol, price);
            }
        }
    }

    private List<ActiveAlertSnapshot> activeAlertsForSymbol(String symbol) {
        return activeAlertsCache.get(symbol).orElseGet(() -> {
            List<ActiveAlertSnapshot> loaded =
                    alertRepository.findByCompany_SymbolAndStatus(symbol, AlertStatus.ACTIVE).stream()
                            .map(this::toSnapshot)
                            .toList();
            activeAlertsCache.put(symbol, loaded);
            return loaded;
        });
    }

    private ActiveAlertSnapshot toSnapshot(Alert alert) {
        return new ActiveAlertSnapshot(
                alert.getId(),
                alert.getUser().getId(),
                alert.getCompany().getSymbol(),
                alert.getConditionType(),
                alert.getThreshold(),
                alert.getCooldownSeconds());
    }

    private boolean conditionMet(AlertConditionType conditionType, BigDecimal threshold, BigDecimal price) {
        return switch (conditionType) {
            case PRICE_ABOVE -> price.compareTo(threshold) > 0;
            case PRICE_BELOW -> price.compareTo(threshold) < 0;
        };
    }

    /**
     * Claims the fire atomically in the DB (see {@link AlertRepository#claimFire}), then - only on
     * a successful claim - writes the outbox row in the same transaction and pushes the SSE event.
     * The cache snapshot's cooldown is not updated in place; a stale cached snapshot just means a
     * few wasted (cheap, single-row) claim attempts on later ticks within the same cooldown window,
     * never a double notification, since the DB claim is the single source of truth.
     */
    @Transactional
    public void tryFire(ActiveAlertSnapshot snapshot, String symbol, BigDecimal price) {
        Instant now = Instant.now();
        Instant cutoff = now.minusSeconds(snapshot.cooldownSeconds());
        int claimed = alertRepository.claimFire(snapshot.alertId(), now, cutoff);
        if (claimed == 0) {
            return;
        }

        Alert alertRef = alertRepository.getReferenceById(snapshot.alertId());
        String payloadJson = payloadFactory.toJson(snapshot, symbol, price, now);

        notificationOutboxRepository.save(NotificationOutbox.builder()
                .alert(alertRef)
                .payloadJson(payloadJson)
                .nextAttemptAt(now)
                .build());

        sseRegistry.sendToUser(
                snapshot.userId(),
                "alert-fired",
                new AlertFiredEvent(snapshot.alertId(), symbol, snapshot.conditionType(), snapshot.threshold(), price));

        log.info(
                "Alert fired: id={} symbol={} condition={} threshold={} price={}",
                snapshot.alertId(),
                symbol,
                snapshot.conditionType(),
                snapshot.threshold(),
                price);
    }

    public record AlertFiredEvent(
            UUID alertId, String symbol, AlertConditionType conditionType, BigDecimal threshold, BigDecimal price) {}
}
