package com.quantedge.backend.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.UUID;

import com.quantedge.backend.cache.ActiveAlertSnapshot;
import com.quantedge.backend.cache.ActiveAlertsCache;
import com.quantedge.backend.entity.Alert;
import com.quantedge.backend.entity.NotificationOutbox;
import com.quantedge.backend.enums.AlertConditionType;
import com.quantedge.backend.enums.AlertStatus;
import com.quantedge.backend.repository.AlertRepository;
import com.quantedge.backend.repository.NotificationOutboxRepository;
import com.quantedge.backend.service.AlertSignals.RsiReading;
import com.quantedge.backend.sse.OrderSseRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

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
    private final AlertSignals alertSignals;
    private final TransactionTemplate transactionTemplate;

    public AlertEvaluationService(
            ActiveAlertsCache activeAlertsCache,
            AlertRepository alertRepository,
            NotificationOutboxRepository notificationOutboxRepository,
            OrderSseRegistry sseRegistry,
            NotificationPayloadFactory payloadFactory,
            AlertSignals alertSignals,
            TransactionTemplate transactionTemplate) {
        this.activeAlertsCache = activeAlertsCache;
        this.alertRepository = alertRepository;
        this.notificationOutboxRepository = notificationOutboxRepository;
        this.sseRegistry = sseRegistry;
        this.payloadFactory = payloadFactory;
        this.alertSignals = alertSignals;
        this.transactionTemplate = transactionTemplate;
    }

    public void evaluateSymbol(String symbol, BigDecimal price) {
        List<ActiveAlertSnapshot> snapshots = activeAlertsForSymbol(symbol);
        if (snapshots.isEmpty()) {
            return;
        }
        TickSignals signals = new TickSignals(symbol, price);
        for (ActiveAlertSnapshot snapshot : snapshots) {
            observe(snapshot, price, signals).ifPresent(observed -> tryFire(snapshot, symbol, price, observed));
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

    /**
     * The value that met the alert's condition on this tick (the price, the percent move or the
     * RSI), or empty when it isn't met. RSI alerts need the RSI before and after this tick to be on
     * opposite sides of the level, so the first observation of a symbol never fires.
     */
    private Optional<BigDecimal> observe(ActiveAlertSnapshot snapshot, BigDecimal price, TickSignals signals) {
        BigDecimal threshold = snapshot.threshold();
        return switch (snapshot.conditionType()) {
            case PRICE_ABOVE -> price.compareTo(threshold) > 0 ? Optional.of(price) : Optional.empty();
            case PRICE_BELOW -> price.compareTo(threshold) < 0 ? Optional.of(price) : Optional.empty();
            case PCT_CHANGE_UP -> signals.percentChange().filter(pct -> pct.compareTo(threshold) >= 0);
            case PCT_CHANGE_DOWN -> signals.percentChange().filter(pct -> pct.compareTo(threshold.negate()) <= 0);
            case RSI_CROSS_ABOVE -> rsiCross(signals.rsi(), threshold.doubleValue(), true);
            case RSI_CROSS_BELOW -> rsiCross(signals.rsi(), threshold.doubleValue(), false);
        };
    }

    private static Optional<BigDecimal> rsiCross(RsiReading reading, double level, boolean upward) {
        OptionalDouble prev = reading.previous();
        OptionalDouble curr = reading.current();
        if (prev.isEmpty() || curr.isEmpty()) {
            return Optional.empty();
        }
        boolean crossed = upward
                ? prev.getAsDouble() < level && curr.getAsDouble() >= level
                : prev.getAsDouble() > level && curr.getAsDouble() <= level;
        return crossed
                ? Optional.of(BigDecimal.valueOf(curr.getAsDouble()).setScale(2, RoundingMode.HALF_UP))
                : Optional.empty();
    }

    /**
     * Per-tick memo so the percent move and RSI are computed at most once per symbol per tick,
     * and only when an alert of that kind is active. RSI is only read (and its stored value only
     * advanced) when an RSI alert asks for it.
     */
    private final class TickSignals {
        private final String symbol;
        private final BigDecimal price;
        private Optional<BigDecimal> percentChange;
        private RsiReading rsi;

        TickSignals(String symbol, BigDecimal price) {
            this.symbol = symbol;
            this.price = price;
        }

        Optional<BigDecimal> percentChange() {
            if (percentChange == null) {
                percentChange = alertSignals.percentChange(symbol, price);
            }
            return percentChange;
        }

        RsiReading rsi() {
            if (rsi == null) {
                rsi = alertSignals.rsi(symbol, price);
            }
            return rsi;
        }
    }

    /**
     * Claims the fire atomically in the DB (see {@link AlertRepository#claimFire}), then - only on
     * a successful claim - writes the outbox row in the same transaction, and pushes the SSE event
     * once that has committed. The transaction is programmatic because this is called from
     * {@link #evaluateSymbol} on {@code this}, which a {@code @Transactional} proxy never sees
     * (the claim then failed with "No active transaction"). The cache snapshot's cooldown is not updated in place; a stale cached snapshot just means a
     * few wasted (cheap, single-row) claim attempts on later ticks within the same cooldown window,
     * never a double notification, since the DB claim is the single source of truth.
     */
    public void tryFire(ActiveAlertSnapshot snapshot, String symbol, BigDecimal price, BigDecimal observedValue) {
        Instant now = Instant.now();
        Instant cutoff = now.minusSeconds(snapshot.cooldownSeconds());
        Boolean fired = transactionTemplate.execute(status -> {
            int claimed = alertRepository.claimFire(snapshot.alertId(), now, cutoff);
            if (claimed == 0) {
                return false;
            }
            Alert alertRef = alertRepository.getReferenceById(snapshot.alertId());
            String payloadJson = payloadFactory.toJson(snapshot, symbol, price, observedValue, now);
            notificationOutboxRepository.save(NotificationOutbox.builder()
                    .alert(alertRef)
                    .payloadJson(payloadJson)
                    .nextAttemptAt(now)
                    .build());
            return true;
        });
        if (!Boolean.TRUE.equals(fired)) {
            return;
        }

        sseRegistry.sendToUser(
                snapshot.userId(),
                "alert-fired",
                new AlertFiredEvent(
                        snapshot.alertId(),
                        symbol,
                        snapshot.conditionType(),
                        snapshot.threshold(),
                        price,
                        observedValue));

        log.info(
                "Alert fired: id={} symbol={} condition={} threshold={} price={} observed={}",
                snapshot.alertId(),
                symbol,
                snapshot.conditionType(),
                snapshot.threshold(),
                price,
                observedValue);
    }

    /**
     * SSE payload. {@code observedValue} is what met the condition: the price for price alerts,
     * the percent move for percent alerts, the RSI for RSI alerts.
     */
    public record AlertFiredEvent(
            UUID alertId,
            String symbol,
            AlertConditionType conditionType,
            BigDecimal threshold,
            BigDecimal price,
            BigDecimal observedValue) {}
}
