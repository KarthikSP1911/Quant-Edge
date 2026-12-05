package com.quantedge.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.UUID;

import com.quantedge.backend.cache.ActiveAlertSnapshot;
import com.quantedge.backend.cache.ActiveAlertsCache;
import com.quantedge.backend.entity.Alert;
import com.quantedge.backend.enums.AlertConditionType;
import com.quantedge.backend.enums.AlertStatus;
import com.quantedge.backend.repository.AlertRepository;
import com.quantedge.backend.repository.NotificationOutboxRepository;
import com.quantedge.backend.service.AlertEvaluationService.AlertFiredEvent;
import com.quantedge.backend.service.AlertSignals.RsiReading;
import com.quantedge.backend.sse.OrderSseRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@ExtendWith(MockitoExtension.class)
class AlertEvaluationServiceTest {

    @Mock
    private ActiveAlertsCache activeAlertsCache;

    @Mock
    private AlertRepository alertRepository;

    @Mock
    private NotificationOutboxRepository notificationOutboxRepository;

    @Mock
    private OrderSseRegistry sseRegistry;

    @Mock
    private AlertSignals alertSignals;

    private AlertEvaluationService service;

    private final UUID alertId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new AlertEvaluationService(
                activeAlertsCache,
                alertRepository,
                notificationOutboxRepository,
                sseRegistry,
                new NotificationPayloadFactory(new com.fasterxml.jackson.databind.ObjectMapper()
                        .registerModule(new com.fasterxml.jackson.datatype.jsr310.JavaTimeModule())),
                alertSignals,
                // Runs the callback inline; the mocked manager hands back no real transaction.
                new TransactionTemplate(mock(PlatformTransactionManager.class)));
    }

    private ActiveAlertSnapshot snapshot(AlertConditionType conditionType, BigDecimal threshold) {
        return new ActiveAlertSnapshot(alertId, userId, "AAPL", conditionType, threshold, 3600);
    }

    @Test
    void firesWhenPriceCrossesAboveThreshold() {
        when(activeAlertsCache.get("AAPL"))
                .thenReturn(Optional.of(List.of(snapshot(AlertConditionType.PRICE_ABOVE, BigDecimal.valueOf(100)))));
        when(alertRepository.claimFire(eq(alertId), any(Instant.class), any(Instant.class)))
                .thenReturn(1);
        when(alertRepository.getReferenceById(alertId))
                .thenReturn(Alert.builder().id(alertId).build());

        service.evaluateSymbol("AAPL", BigDecimal.valueOf(105));

        verify(notificationOutboxRepository).save(any());
        verify(sseRegistry).sendToUser(eq(userId), eq("alert-fired"), any());
    }

    @Test
    void doesNotFireWhenConditionNotMet() {
        when(activeAlertsCache.get("AAPL"))
                .thenReturn(Optional.of(List.of(snapshot(AlertConditionType.PRICE_ABOVE, BigDecimal.valueOf(100)))));

        service.evaluateSymbol("AAPL", BigDecimal.valueOf(95));

        verify(alertRepository, never()).claimFire(any(), any(), any());
        verifyNoInteractions(notificationOutboxRepository, sseRegistry);
    }

    @Test
    void doesNotFireTwiceWithinCooldown() {
        when(activeAlertsCache.get("AAPL"))
                .thenReturn(Optional.of(List.of(snapshot(AlertConditionType.PRICE_ABOVE, BigDecimal.valueOf(100)))));
        // Second tick's claimFire returns 0: the DB-level claim is what prevents the double-fire,
        // independent of the (possibly stale) cached snapshot.
        when(alertRepository.claimFire(eq(alertId), any(Instant.class), any(Instant.class)))
                .thenReturn(0);

        service.evaluateSymbol("AAPL", BigDecimal.valueOf(105));

        verifyNoInteractions(notificationOutboxRepository, sseRegistry);
    }

    @Test
    void cacheMissLoadsFromRepositoryAndPopulatesCache() {
        when(activeAlertsCache.get("AAPL")).thenReturn(Optional.empty());
        Alert alert = Alert.builder()
                .id(alertId)
                .user(com.quantedge.backend.entity.User.builder().id(userId).build())
                .company(com.quantedge.backend.entity.Company.builder()
                        .symbol("AAPL")
                        .build())
                .conditionType(AlertConditionType.PRICE_BELOW)
                .threshold(BigDecimal.valueOf(50))
                .cooldownSeconds(3600)
                .build();
        when(alertRepository.findByCompany_SymbolAndStatus("AAPL", AlertStatus.ACTIVE))
                .thenReturn(List.of(alert));

        service.evaluateSymbol("AAPL", BigDecimal.valueOf(60)); // condition not met, but cache should still populate

        verify(activeAlertsCache).put(eq("AAPL"), anyList());
    }

    private void givenAlerts(ActiveAlertSnapshot... snapshots) {
        when(activeAlertsCache.get("AAPL")).thenReturn(Optional.of(List.of(snapshots)));
    }

    private void givenClaimSucceeds() {
        when(alertRepository.claimFire(eq(alertId), any(Instant.class), any(Instant.class)))
                .thenReturn(1);
        when(alertRepository.getReferenceById(alertId))
                .thenReturn(Alert.builder().id(alertId).build());
    }

    private AlertFiredEvent firedEvent() {
        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(sseRegistry).sendToUser(eq(userId), eq("alert-fired"), captor.capture());
        return (AlertFiredEvent) captor.getValue();
    }

    @Test
    void percentUpFiresWithTheObservedMove() {
        givenAlerts(snapshot(AlertConditionType.PCT_CHANGE_UP, BigDecimal.valueOf(3)));
        when(alertSignals.percentChange("AAPL", BigDecimal.valueOf(206)))
                .thenReturn(Optional.of(new BigDecimal("3.0000")));
        givenClaimSucceeds();

        service.evaluateSymbol("AAPL", BigDecimal.valueOf(206));

        assertThat(firedEvent().observedValue()).isEqualByComparingTo("3");
        verify(notificationOutboxRepository).save(any());
    }

    @Test
    void percentDownFiresOnlyPastTheNegativeThreshold() {
        givenAlerts(snapshot(AlertConditionType.PCT_CHANGE_DOWN, BigDecimal.valueOf(2)));
        when(alertSignals.percentChange(eq("AAPL"), any())).thenReturn(Optional.of(new BigDecimal("-1.5")));

        service.evaluateSymbol("AAPL", BigDecimal.valueOf(197));
        verifyNoInteractions(sseRegistry);

        when(alertSignals.percentChange(eq("AAPL"), any())).thenReturn(Optional.of(new BigDecimal("-2.5")));
        givenClaimSucceeds();
        service.evaluateSymbol("AAPL", BigDecimal.valueOf(195));
        assertThat(firedEvent().observedValue()).isEqualByComparingTo("-2.5");
    }

    @Test
    void percentAlertSkippedWithoutPreviousClose() {
        givenAlerts(snapshot(AlertConditionType.PCT_CHANGE_UP, BigDecimal.valueOf(1)));
        when(alertSignals.percentChange(eq("AAPL"), any())).thenReturn(Optional.empty());

        service.evaluateSymbol("AAPL", BigDecimal.valueOf(500));

        verify(alertRepository, never()).claimFire(any(), any(), any());
        verifyNoInteractions(sseRegistry);
    }

    @Test
    void firstRsiObservationOnlySeeds() {
        givenAlerts(snapshot(AlertConditionType.RSI_CROSS_ABOVE, BigDecimal.valueOf(70)));
        when(alertSignals.rsi(eq("AAPL"), any()))
                .thenReturn(new RsiReading(OptionalDouble.empty(), OptionalDouble.of(75)));

        service.evaluateSymbol("AAPL", BigDecimal.valueOf(200));

        verify(alertRepository, never()).claimFire(any(), any(), any());
    }

    @Test
    void rsiCrossAboveFiresOnlyOnTheCrossingTick() {
        givenAlerts(snapshot(AlertConditionType.RSI_CROSS_ABOVE, BigDecimal.valueOf(70)));
        when(alertSignals.rsi(eq("AAPL"), any()))
                .thenReturn(new RsiReading(OptionalDouble.of(72), OptionalDouble.of(74)));

        service.evaluateSymbol("AAPL", BigDecimal.valueOf(200));
        verify(alertRepository, never()).claimFire(any(), any(), any());

        when(alertSignals.rsi(eq("AAPL"), any()))
                .thenReturn(new RsiReading(OptionalDouble.of(68.2), OptionalDouble.of(70.456)));
        givenClaimSucceeds();
        service.evaluateSymbol("AAPL", BigDecimal.valueOf(201));
        assertThat(firedEvent().observedValue()).isEqualByComparingTo("70.46");
    }

    @Test
    void rsiCrossBelowFires() {
        givenAlerts(snapshot(AlertConditionType.RSI_CROSS_BELOW, BigDecimal.valueOf(30)));
        when(alertSignals.rsi(eq("AAPL"), any()))
                .thenReturn(new RsiReading(OptionalDouble.of(31), OptionalDouble.of(29)));
        givenClaimSucceeds();

        service.evaluateSymbol("AAPL", BigDecimal.valueOf(150));

        assertThat(firedEvent().conditionType()).isEqualTo(AlertConditionType.RSI_CROSS_BELOW);
    }

    @Test
    void rsiIsComputedOncePerTickAcrossAlerts() {
        UUID otherId = UUID.randomUUID();
        givenAlerts(
                snapshot(AlertConditionType.RSI_CROSS_ABOVE, BigDecimal.valueOf(70)),
                new ActiveAlertSnapshot(
                        otherId, userId, "AAPL", AlertConditionType.RSI_CROSS_BELOW, BigDecimal.valueOf(30), 3600));
        when(alertSignals.rsi(eq("AAPL"), any()))
                .thenReturn(new RsiReading(OptionalDouble.of(50), OptionalDouble.of(51)));

        service.evaluateSymbol("AAPL", BigDecimal.valueOf(150));

        verify(alertSignals, times(1)).rsi(eq("AAPL"), any());
    }

    @Test
    void priceAlertsNeverTouchSignals() {
        givenAlerts(snapshot(AlertConditionType.PRICE_BELOW, BigDecimal.valueOf(100)));

        service.evaluateSymbol("AAPL", BigDecimal.valueOf(150));

        verifyNoInteractions(alertSignals);
    }
}
