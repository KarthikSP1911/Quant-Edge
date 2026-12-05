package com.quantedge.backend.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import com.quantedge.backend.cache.ActiveAlertsCache;
import com.quantedge.backend.dto.request.CreateAlertRequest;
import com.quantedge.backend.dto.request.UpdateAlertRequest;
import com.quantedge.backend.entity.Alert;
import com.quantedge.backend.entity.Company;
import com.quantedge.backend.entity.User;
import com.quantedge.backend.enums.AlertConditionType;
import com.quantedge.backend.enums.AlertStatus;
import com.quantedge.backend.exception.AlertLimitExceededException;
import com.quantedge.backend.exception.AlertNotFoundException;
import com.quantedge.backend.exception.CompanyNotFoundException;
import com.quantedge.backend.exception.InvalidAlertRequestException;
import com.quantedge.backend.mapper.AlertMapper;
import com.quantedge.backend.mapper.CompanyMapper;
import com.quantedge.backend.repository.AlertRepository;
import com.quantedge.backend.repository.CompanyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class AlertServiceTest {

    @Mock
    private AlertRepository alertRepository;

    @Mock
    private CompanyRepository companyRepository;

    @Mock
    private ActiveAlertsCache activeAlertsCache;

    private AlertService alertService;

    private final User user = User.builder().id(UUID.randomUUID()).build();
    private final Company apple = Company.builder().symbol("AAPL").build();

    @BeforeEach
    void setUp() {
        alertService = new AlertService(
                alertRepository, companyRepository, new AlertMapper(new CompanyMapper()), activeAlertsCache);
        ReflectionTestUtils.setField(alertService, "maxAlertsPerUser", 20);
        ReflectionTestUtils.setField(alertService, "defaultCooldownSeconds", 3600);
    }

    @Test
    void createThrowsWhenSymbolUnknown() {
        when(companyRepository.findBySymbol("NOPE")).thenReturn(Optional.empty());
        CreateAlertRequest request = CreateAlertRequest.builder()
                .symbol("NOPE")
                .conditionType(AlertConditionType.PRICE_ABOVE)
                .threshold(BigDecimal.TEN)
                .build();

        assertThatThrownBy(() -> alertService.create(user, request)).isInstanceOf(CompanyNotFoundException.class);
    }

    @Test
    void createThrowsWhenAtLimit() {
        when(alertRepository.countByUserAndStatus(user, AlertStatus.ACTIVE)).thenReturn(20L);
        CreateAlertRequest request = CreateAlertRequest.builder()
                .symbol("AAPL")
                .conditionType(AlertConditionType.PRICE_ABOVE)
                .threshold(BigDecimal.TEN)
                .build();

        assertThatThrownBy(() -> alertService.create(user, request)).isInstanceOf(AlertLimitExceededException.class);
        verify(companyRepository, never()).findBySymbol(any());
    }

    @Test
    void createSavesAndEvictsCacheForSymbol() {
        when(alertRepository.countByUserAndStatus(user, AlertStatus.ACTIVE)).thenReturn(0L);
        when(companyRepository.findBySymbol("AAPL")).thenReturn(Optional.of(apple));
        when(alertRepository.save(any(Alert.class))).thenAnswer(inv -> {
            Alert saved = inv.getArgument(0);
            saved.setCreatedAt(java.time.Instant.now()); // @CreationTimestamp only fires for real persistence
            return saved;
        });
        CreateAlertRequest request = CreateAlertRequest.builder()
                .symbol("AAPL")
                .conditionType(AlertConditionType.PRICE_ABOVE)
                .threshold(BigDecimal.TEN)
                .build();

        alertService.create(user, request);

        verify(activeAlertsCache).evict("AAPL");
    }

    @Test
    void updateThrowsWhenNotOwnedByUser() {
        UUID alertId = UUID.randomUUID();
        when(alertRepository.findByIdAndUser(alertId, user)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> alertService.update(user, alertId, new UpdateAlertRequest()))
                .isInstanceOf(AlertNotFoundException.class);
    }

    @Test
    void deleteEvictsCacheForTheAlertsSymbol() {
        UUID alertId = UUID.randomUUID();
        Alert alert = Alert.builder().id(alertId).user(user).company(apple).build();
        when(alertRepository.findByIdAndUser(alertId, user)).thenReturn(Optional.of(alert));

        alertService.delete(user, alertId);

        verify(alertRepository).delete(alert);
        verify(activeAlertsCache).evict("AAPL");
    }

    private CreateAlertRequest request(AlertConditionType type, String threshold) {
        return CreateAlertRequest.builder()
                .symbol("AAPL")
                .conditionType(type)
                .threshold(new BigDecimal(threshold))
                .build();
    }

    @Test
    void createRejectsOutOfRangeSignalThresholds() {
        assertThatThrownBy(() -> alertService.create(user, request(AlertConditionType.PCT_CHANGE_UP, "0.05")))
                .isInstanceOf(InvalidAlertRequestException.class);
        assertThatThrownBy(() -> alertService.create(user, request(AlertConditionType.PCT_CHANGE_DOWN, "60")))
                .isInstanceOf(InvalidAlertRequestException.class);
        assertThatThrownBy(() -> alertService.create(user, request(AlertConditionType.RSI_CROSS_ABOVE, "100")))
                .isInstanceOf(InvalidAlertRequestException.class);
        verifyNoInteractions(companyRepository);
        verify(alertRepository, never()).save(any());
    }

    @Test
    void createAcceptsSignalThresholdsInRange() {
        when(companyRepository.findBySymbol("AAPL")).thenReturn(Optional.of(apple));
        when(alertRepository.save(any(Alert.class))).thenAnswer(inv -> {
            Alert saved = inv.getArgument(0);
            saved.setId(UUID.randomUUID());
            saved.setCreatedAt(java.time.Instant.now());
            return saved;
        });

        alertService.create(user, request(AlertConditionType.RSI_CROSS_BELOW, "30"));
        alertService.create(user, request(AlertConditionType.PCT_CHANGE_UP, "2.5"));

        verify(alertRepository, times(2)).save(any(Alert.class));
    }

    @Test
    void updateValidatesTheEffectiveTypeAndThreshold() {
        UUID alertId = UUID.randomUUID();
        Alert existing = Alert.builder()
                .id(alertId)
                .user(user)
                .company(apple)
                .conditionType(AlertConditionType.PRICE_ABOVE)
                .threshold(new BigDecimal("250"))
                .build();
        when(alertRepository.findByIdAndUser(alertId, user)).thenReturn(Optional.of(existing));
        UpdateAlertRequest switchToRsi = UpdateAlertRequest.builder()
                .conditionType(AlertConditionType.RSI_CROSS_ABOVE)
                .build();

        // A 250 price threshold isn't a valid RSI level, so switching type alone is rejected.
        assertThatThrownBy(() -> alertService.update(user, alertId, switchToRsi))
                .isInstanceOf(InvalidAlertRequestException.class);
        verify(alertRepository, never()).save(any());
    }
}
