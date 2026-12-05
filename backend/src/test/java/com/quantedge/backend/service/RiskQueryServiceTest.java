package com.quantedge.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.quantedge.backend.cache.RiskCache;
import com.quantedge.backend.cache.RiskCache.CorrelationSnapshot;
import com.quantedge.backend.dto.response.CompanyResponse;
import com.quantedge.backend.dto.response.ModelCardResponse;
import com.quantedge.backend.dto.response.PortfolioPositionResponse;
import com.quantedge.backend.dto.response.PortfolioRiskResponse;
import com.quantedge.backend.dto.response.PortfolioSummaryResponse;
import com.quantedge.backend.entity.Company;
import com.quantedge.backend.entity.RiskForecast;
import com.quantedge.backend.entity.User;
import com.quantedge.backend.enums.RiskRegime;
import com.quantedge.backend.ml.MlRiskClient;
import com.quantedge.backend.ml.VolatilityMath;
import com.quantedge.backend.repository.RiskForecastRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class RiskQueryServiceTest {

    @Mock
    private RiskForecastRepository riskForecastRepository;

    @Mock
    private DashboardService dashboardService;

    @Mock
    private RiskCache riskCache;

    @Mock
    private MlRiskClient mlRiskClient;

    private final User user = User.builder().id(UUID.randomUUID()).build();
    private RiskQueryService service;

    @BeforeEach
    void setUp() {
        service = new RiskQueryService(
                riskForecastRepository, dashboardService, riskCache, Optional.of(mlRiskClient), new ObjectMapper());
    }

    private static RiskForecast forecast(String symbol, double vol, RiskRegime regime, RiskRegime previous) {
        return RiskForecast.builder()
                .company(Company.builder().symbol(symbol).name(symbol + " Inc.").build())
                .asOf(LocalDate.of(2026, 12, 4))
                .horizonDays((short) 5)
                .predictedVol(vol)
                .regime(regime)
                .previousRegime(previous)
                .regimeLo(0.1)
                .regimeHi(0.3)
                .drivers("[{\"feature\":\"rv_66\",\"label\":\"Past-quarter volatility\",\"impact\":0.1}]")
                .modelVersion("vol-lgbm-v1")
                .build();
    }

    private static PortfolioPositionResponse position(String symbol, int qty, double value) {
        CompanyResponse company = new CompanyResponse(UUID.randomUUID(), symbol, symbol + " Inc.", "", "", "", "", "");
        return new PortfolioPositionResponse(
                company, qty, null, null, null, null, BigDecimal.valueOf(value), null, null);
    }

    private void holdings() {
        when(dashboardService.getPortfolioSummary(user))
                .thenReturn(new PortfolioSummaryResponse(
                        BigDecimal.ZERO,
                        List.of(position("AAA", 10, 1000), position("BBB", 5, 1000), position("CCC", 1, 500)),
                        BigDecimal.valueOf(2500),
                        BigDecimal.valueOf(2500)));
        when(riskForecastRepository.findLatestPerCompany())
                .thenReturn(List.of(
                        forecast("AAA", 0.2, RiskRegime.NORMAL, RiskRegime.NORMAL),
                        forecast("BBB", 0.4, RiskRegime.HIGH, RiskRegime.NORMAL)));
    }

    @Test
    void portfolioRiskUsesMeasuredCorrelationAndRanksHoldings() {
        holdings();
        when(riskCache.getCorrelation())
                .thenReturn(Optional.of(new CorrelationSnapshot(
                        "2026-12-04", 66, List.of("BBB", "AAA"), new double[][] {{1, 0.5}, {0.5, 1}})));

        PortfolioRiskResponse r = service.portfolioRisk(user);

        double dollarVol = Math.sqrt(200 * 200 + 400 * 400 + 2 * 0.5 * 200 * 400);
        assertThat(r.correlationSource()).isEqualTo("MEASURED");
        assertThat(r.coveredValue()).isEqualTo(2000);
        assertThat(r.predictedVol()).isCloseTo(dollarVol / 2000, within(1e-9));
        assertThat(r.valueAtRisk95()).isCloseTo(VolatilityMath.oneDayVar95(dollarVol), within(1e-9));
        assertThat(r.holdings())
                .extracting(PortfolioRiskResponse.HoldingRisk::symbol)
                .containsExactly("BBB", "AAA", "CCC");
        assertThat(r.holdings().get(2).forecast()).isNull();
        assertThat(r.newlyHighRisk()).containsExactly("BBB");
    }

    @Test
    void portfolioRiskFallsBackToFullCorrelation() {
        holdings();
        when(riskCache.getCorrelation()).thenReturn(Optional.empty());

        PortfolioRiskResponse r = service.portfolioRisk(user);

        assertThat(r.correlationSource()).isEqualTo("ASSUMED_FULL");
        assertThat(r.predictedVol()).isCloseTo((200 + 400) / 2000.0, within(1e-9));
    }

    @Test
    void emptyPortfolioHasNoRiskNumbers() {
        when(dashboardService.getPortfolioSummary(user))
                .thenReturn(new PortfolioSummaryResponse(BigDecimal.TEN, List.of(), BigDecimal.ZERO, BigDecimal.TEN));
        PortfolioRiskResponse r = service.portfolioRisk(user);
        assertThat(r.correlationSource()).isEqualTo("NONE");
        assertThat(r.valueAtRisk95()).isNull();
    }

    @Test
    void parsesTheCommittedModelCardAndAddsLiveTracking() throws Exception {
        Path ml = Path.of("..", "ml", "artifacts");
        String card = "{\"meta\":" + Files.readString(ml.resolve("meta.json")) + ",\"metrics\":"
                + Files.readString(ml.resolve("metrics.json")) + "}";
        when(riskCache.getModelCard()).thenReturn(Optional.of(card));
        RiskForecast done = forecast("AAA", 0.2, RiskRegime.NORMAL, null);
        done.setRealizedVol(0.2 * Math.E);
        when(riskForecastRepository.findByRealizedVolIsNotNull()).thenReturn(List.of(done));

        ModelCardResponse m = service.modelCard().orElseThrow();

        assertThat(m.version()).isEqualTo("vol-lgbm-v1");
        assertThat(m.overall())
                .extracting(ModelCardResponse.ModelMetric::model)
                .containsExactly("lgbm", "har", "ewma", "naive");
        assertThat(m.overall().get(0).r2()).isGreaterThan(m.overall().get(1).r2());
        assertThat(m.regime().confusion()).hasSize(3);
        assertThat(m.featureImportance()).isNotEmpty();
        assertThat(m.live().evaluated()).isEqualTo(1);
        assertThat(m.live().rmse()).isCloseTo(1.0, within(1e-9));
        assertThat(m.live().regimeAccuracy()).isEqualTo(0.0); // realized 0.54 > hi 0.3 = HIGH, called NORMAL
        verify(mlRiskClient, never()).modelCardJson();
    }

    @Test
    void modelCardIsEmptyWhenMlIsDisabled() {
        RiskQueryService disabled = new RiskQueryService(
                riskForecastRepository, dashboardService, riskCache, Optional.empty(), new ObjectMapper());
        when(riskCache.getModelCard()).thenReturn(Optional.empty());
        assertThat(disabled.modelCard()).isEmpty();
    }
}
