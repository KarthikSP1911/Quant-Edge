package com.quantedge.backend.ml;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.quantedge.backend.cache.ChartCache;
import com.quantedge.backend.cache.RiskCache;
import com.quantedge.backend.entity.Company;
import com.quantedge.backend.entity.Portfolio;
import com.quantedge.backend.entity.RiskForecast;
import com.quantedge.backend.entity.User;
import com.quantedge.backend.enums.RiskRegime;
import com.quantedge.backend.external.TwelveDataClient;
import com.quantedge.backend.external.dto.TwelveDataTimeSeriesResponse;
import com.quantedge.backend.external.dto.TwelveDataTimeSeriesResponse.Candle;
import com.quantedge.backend.ml.MlContracts.Driver;
import com.quantedge.backend.ml.MlContracts.Forecast;
import com.quantedge.backend.ml.MlContracts.PredictResponse;
import com.quantedge.backend.ml.RiskForecastJob.RiskAlertEvent;
import com.quantedge.backend.repository.CompanyRepository;
import com.quantedge.backend.repository.PortfolioRepository;
import com.quantedge.backend.repository.RiskForecastRepository;
import com.quantedge.backend.sse.OrderSseRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class RiskForecastJobTest {

    @Mock
    private CompanyRepository companyRepository;

    @Mock
    private RiskForecastRepository riskForecastRepository;

    @Mock
    private PortfolioRepository portfolioRepository;

    @Mock
    private ChartCache chartCache;

    @Mock
    private TwelveDataClient twelveDataClient;

    @Mock
    private MlRiskClient mlRiskClient;

    @Mock
    private OrderSseRegistry sseRegistry;

    @Mock
    private RiskCache riskCache;

    @Mock
    private TransactionTemplate transactionTemplate;

    private RiskForecastJob job;
    private final Company tsla = Company.builder()
            .id(UUID.randomUUID())
            .symbol("TSLA")
            .name("Tesla, Inc.")
            .build();
    private final User holder = User.builder().id(UUID.randomUUID()).build();

    @BeforeEach
    void setUp() {
        job = new RiskForecastJob(
                companyRepository,
                riskForecastRepository,
                portfolioRepository,
                chartCache,
                twelveDataClient,
                mlRiskClient,
                sseRegistry,
                riskCache,
                new ObjectMapper(),
                transactionTemplate,
                300,
                "SPY",
                0,
                66);
        when(transactionTemplate.execute(any()))
                .thenAnswer(inv -> inv.<TransactionCallback<?>>getArgument(0).doInTransaction(null));
        when(chartCache.get(anyString(), eq("1day"), anyInt(), eq(TwelveDataTimeSeriesResponse.class)))
                .thenReturn(Optional.of(series(80)));
        when(companyRepository.findAll()).thenReturn(List.of(tsla));
        when(riskForecastRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(portfolioRepository.findByCompanyAndQuantityGreaterThan(tsla, 0))
                .thenReturn(List.of(Portfolio.builder()
                        .user(holder)
                        .company(tsla)
                        .quantity(12)
                        .build()));
    }

    private static TwelveDataTimeSeriesResponse series(int n) {
        List<Candle> candles = new ArrayList<>();
        LocalDate d = LocalDate.of(2026, 1, 1);
        for (int i = 0; i < n; i++) {
            String c = String.valueOf(100 + (i % 7));
            candles.add(new Candle(d.plusDays(i).toString(), c, c, c, c, "1000"));
        }
        return new TwelveDataTimeSeriesResponse(null, candles, "ok", null);
    }

    private static Forecast forecast(String regime, String asOf) {
        return new Forecast(
                "TSLA",
                asOf,
                5,
                0.6,
                0.5,
                0.4,
                regime,
                0.1,
                0.2,
                0.7,
                0.3,
                0.5,
                List.of(new Driver("park_22", "Intraday range (month)", 0.2)),
                "vol-lgbm-v1");
    }

    private RiskForecast previous(RiskRegime regime) {
        return RiskForecast.builder()
                .company(tsla)
                .asOf(LocalDate.of(2026, 3, 1))
                .regime(regime)
                .build();
    }

    @Test
    void alertsHoldersWhenRegimeTurnsHigh() {
        when(riskForecastRepository.findFirstByCompanyAndAsOfBeforeOrderByAsOfDesc(eq(tsla), any()))
                .thenReturn(Optional.of(previous(RiskRegime.NORMAL)));
        when(mlRiskClient.predict(any()))
                .thenReturn(new PredictResponse(List.of(forecast("HIGH", "2026-03-02")), List.of()));

        RiskForecastJob.RunResult result = job.run();

        assertThat(result.turnedHigh()).containsExactly("TSLA");
        ArgumentCaptor<Object> payload = ArgumentCaptor.forClass(Object.class);
        verify(sseRegistry).sendToUser(eq(holder.getId()), eq("risk-alert"), payload.capture());
        RiskAlertEvent event = (RiskAlertEvent) payload.getValue();
        assertThat(event.symbol()).isEqualTo("TSLA");
        assertThat(event.previousRegime()).isEqualTo(RiskRegime.NORMAL);
        assertThat(event.quantity()).isEqualTo(12);
    }

    @Test
    void noAlertOnFirstEverForecastOrWhenAlreadyHigh() {
        when(mlRiskClient.predict(any()))
                .thenReturn(new PredictResponse(List.of(forecast("HIGH", "2026-03-02")), List.of()));
        when(riskForecastRepository.findFirstByCompanyAndAsOfBeforeOrderByAsOfDesc(eq(tsla), any()))
                .thenReturn(Optional.empty());
        assertThat(job.run().turnedHigh()).isEmpty();

        when(riskForecastRepository.findFirstByCompanyAndAsOfBeforeOrderByAsOfDesc(eq(tsla), any()))
                .thenReturn(Optional.of(previous(RiskRegime.HIGH)));
        assertThat(job.run().turnedHigh()).isEmpty();
        verify(sseRegistry, never()).sendToUser(any(), anyString(), any());
    }

    @Test
    void reRunOnTheSameDayDoesNotAlertAgain() {
        when(riskForecastRepository.findFirstByCompanyAndAsOfBeforeOrderByAsOfDesc(eq(tsla), any()))
                .thenReturn(Optional.of(previous(RiskRegime.LOW)));
        when(riskForecastRepository.findByCompanyAndAsOfAndModelVersion(eq(tsla), any(), eq("vol-lgbm-v1")))
                .thenReturn(Optional.of(previous(RiskRegime.HIGH)));
        when(mlRiskClient.predict(any()))
                .thenReturn(new PredictResponse(List.of(forecast("HIGH", "2026-03-02")), List.of()));

        assertThat(job.run().turnedHigh()).isEmpty();
    }

    @Test
    void storesForecastFieldsAndBackfillsRealizedVol() {
        RiskForecast pending = RiskForecast.builder()
                .company(tsla)
                .asOf(LocalDate.of(2026, 1, 10))
                .horizonDays((short) 5)
                .build();
        when(riskForecastRepository.findByCompanyAndRealizedVolIsNull(tsla)).thenReturn(List.of(pending));
        when(mlRiskClient.predict(any()))
                .thenReturn(new PredictResponse(List.of(forecast("NORMAL", "2026-03-02")), List.of()));

        RiskForecastJob.RunResult result = job.run();

        ArgumentCaptor<RiskForecast> saved = ArgumentCaptor.forClass(RiskForecast.class);
        verify(riskForecastRepository, org.mockito.Mockito.atLeastOnce()).save(saved.capture());
        RiskForecast stored = saved.getAllValues().get(0);
        assertThat(stored.getRegime()).isEqualTo(RiskRegime.NORMAL);
        assertThat(stored.getRegimeLo()).isEqualTo(0.3);
        assertThat(stored.getDrivers()).contains("Intraday range (month)");
        assertThat(result.backfilled()).isEqualTo(1);
        assertThat(pending.getRealizedVol()).isNotNull().isPositive();
        verify(riskCache).putCorrelation(any());
    }

    @Test
    void abortsWithoutMarketBars() {
        when(chartCache.get(eq("SPY"), eq("1day"), anyInt(), eq(TwelveDataTimeSeriesResponse.class)))
                .thenReturn(Optional.of(new TwelveDataTimeSeriesResponse(null, null, "ok", null)));
        assertThat(job.run().forecasted()).isZero();
        verify(mlRiskClient, never()).predict(any());
    }
}
