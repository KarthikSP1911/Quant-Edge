package com.quantedge.backend.service;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.quantedge.backend.cache.ActiveAlertSnapshot;
import com.quantedge.backend.cache.ActiveAlertsCache;
import com.quantedge.backend.entity.Alert;
import com.quantedge.backend.enums.AlertConditionType;
import com.quantedge.backend.enums.AlertStatus;
import com.quantedge.backend.repository.AlertRepository;
import com.quantedge.backend.repository.NotificationOutboxRepository;
import com.quantedge.backend.sse.OrderSseRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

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
                        .registerModule(new com.fasterxml.jackson.datatype.jsr310.JavaTimeModule())));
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
}
