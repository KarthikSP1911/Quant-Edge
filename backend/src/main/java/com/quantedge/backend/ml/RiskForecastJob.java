package com.quantedge.backend.ml;

import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.quantedge.backend.cache.ChartCache;
import com.quantedge.backend.cache.RiskCache;
import com.quantedge.backend.cache.RiskCache.CorrelationSnapshot;
import com.quantedge.backend.entity.Company;
import com.quantedge.backend.entity.Portfolio;
import com.quantedge.backend.entity.RiskForecast;
import com.quantedge.backend.enums.RiskRegime;
import com.quantedge.backend.external.TwelveDataClient;
import com.quantedge.backend.external.dto.TwelveDataTimeSeriesResponse;
import com.quantedge.backend.ml.MlContracts.Bar;
import com.quantedge.backend.ml.MlContracts.Forecast;
import com.quantedge.backend.ml.MlContracts.PredictRequest;
import com.quantedge.backend.ml.MlContracts.PredictResponse;
import com.quantedge.backend.ml.MlContracts.Series;
import com.quantedge.backend.repository.CompanyRepository;
import com.quantedge.backend.repository.PortfolioRepository;
import com.quantedge.backend.repository.RiskForecastRepository;
import com.quantedge.backend.sse.OrderSseRegistry;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The daily risk run: load recent daily bars (cache-first, paced for Twelve Data's free tier),
 * ask the ML service for 5-day volatility forecasts, store them, alert holders of any stock whose
 * risk regime just turned HIGH, backfill what actually happened to forecasts whose horizon has
 * passed, and refresh the correlation snapshot used for portfolio risk.
 *
 * <p>It costs one Twelve Data call per company plus one for the market proxy (21 with the seeded
 * companies) out of 800/day. No user action triggers a market-data call from here.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "ml.enabled", havingValue = "true")
public class RiskForecastJob {

    private static final String INTERVAL = "1day";
    private static final Duration BARS_TTL = Duration.ofMinutes(60);

    private final CompanyRepository companyRepository;
    private final RiskForecastRepository riskForecastRepository;
    private final PortfolioRepository portfolioRepository;
    private final ChartCache chartCache;
    private final TwelveDataClient twelveDataClient;
    private final MlRiskClient mlRiskClient;
    private final OrderSseRegistry sseRegistry;
    private final RiskCache riskCache;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactionTemplate;
    private final int historyBars;
    private final String marketSymbol;
    private final long fetchSpacingMs;
    private final int correlationWindow;

    private final AtomicBoolean running = new AtomicBoolean(false);
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ml-risk-job");
        t.setDaemon(true);
        return t;
    });
    private long lastFetchAtMs;

    public RiskForecastJob(
            CompanyRepository companyRepository,
            RiskForecastRepository riskForecastRepository,
            PortfolioRepository portfolioRepository,
            ChartCache chartCache,
            TwelveDataClient twelveDataClient,
            MlRiskClient mlRiskClient,
            OrderSseRegistry sseRegistry,
            RiskCache riskCache,
            ObjectMapper objectMapper,
            TransactionTemplate transactionTemplate,
            @Value("${ml.risk.history-bars:300}") int historyBars,
            @Value("${ml.risk.market-symbol:SPY}") String marketSymbol,
            @Value("${ml.risk.fetch-spacing-ms:8000}") long fetchSpacingMs,
            @Value("${ml.risk.correlation-window:66}") int correlationWindow) {
        this.companyRepository = companyRepository;
        this.riskForecastRepository = riskForecastRepository;
        this.portfolioRepository = portfolioRepository;
        this.chartCache = chartCache;
        this.twelveDataClient = twelveDataClient;
        this.mlRiskClient = mlRiskClient;
        this.sseRegistry = sseRegistry;
        this.riskCache = riskCache;
        this.objectMapper = objectMapper;
        this.transactionTemplate = transactionTemplate;
        this.historyBars = historyBars;
        this.marketSymbol = marketSymbol;
        this.fetchSpacingMs = fetchSpacingMs;
        this.correlationWindow = correlationWindow;
    }

    public record RunResult(int forecasted, List<String> skipped, List<String> turnedHigh, int backfilled) {}

    /** Payload of the {@code risk-alert} SSE event sent to each holder. */
    public record RiskAlertEvent(
            String symbol,
            String companyName,
            RiskRegime regime,
            RiskRegime previousRegime,
            double predictedVol,
            double typicalVol,
            int quantity,
            String asOf) {}

    /** Runs synchronously; returns null without doing anything if a run is already in progress. */
    public RunResult run() {
        if (!running.compareAndSet(false, true)) {
            log.warn("ML risk run already in progress, skipping this trigger");
            return null;
        }
        try {
            return doRun();
        } finally {
            running.set(false);
        }
    }

    /** Starts a run in the background; false if one is already in progress. */
    public boolean runAsync() {
        if (running.get()) {
            return false;
        }
        executor.submit(() -> {
            try {
                run();
            } catch (RuntimeException ex) {
                log.error("ML risk run failed", ex);
            }
        });
        return true;
    }

    public boolean isRunning() {
        return running.get();
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
    }

    private RunResult doRun() {
        List<Bar> market = loadBars(marketSymbol);
        if (market.isEmpty()) {
            log.warn("ML risk run aborted: no bars for market proxy {}", marketSymbol);
            return new RunResult(0, List.of(), List.of(), 0);
        }

        Map<String, Company> companies = new LinkedHashMap<>();
        Map<String, List<Bar>> barsBySymbol = new LinkedHashMap<>();
        for (Company company : companyRepository.findAll()) {
            List<Bar> bars = loadBars(company.getSymbol());
            if (!bars.isEmpty()) {
                companies.put(company.getSymbol(), company);
                barsBySymbol.put(company.getSymbol(), bars);
            }
        }
        if (barsBySymbol.isEmpty()) {
            return new RunResult(0, List.of(), List.of(), 0);
        }

        List<Series> series = barsBySymbol.entrySet().stream()
                .map(e -> new Series(e.getKey(), e.getValue()))
                .toList();
        PredictResponse response = mlRiskClient.predict(new PredictRequest(market, series));
        List<Forecast> forecasts = response.forecasts() == null ? List.of() : response.forecasts();

        List<String> turnedHigh = new ArrayList<>();
        for (Forecast forecast : forecasts) {
            Company company = companies.get(forecast.symbol());
            if (company == null) {
                continue;
            }
            Upserted saved = transactionTemplate.execute(status -> upsert(company, forecast));
            if (saved != null && saved.turnedHigh()) {
                turnedHigh.add(company.getSymbol());
                notifyHolders(company, saved);
            }
        }

        int backfilled = 0;
        for (Map.Entry<String, List<Bar>> e : barsBySymbol.entrySet()) {
            Company company = companies.get(e.getKey());
            Integer n = transactionTemplate.execute(status -> backfillRealized(company, e.getValue()));
            backfilled += n == null ? 0 : n;
        }

        refreshCorrelation(barsBySymbol);

        List<String> skipped = response.skipped() == null ? List.of() : response.skipped();
        log.info(
                "ML risk run: {} forecasts, {} skipped {}, turned HIGH {}, {} realized backfilled",
                forecasts.size(),
                skipped.size(),
                skipped,
                turnedHigh,
                backfilled);
        return new RunResult(forecasts.size(), skipped, turnedHigh, backfilled);
    }

    /** What {@link #upsert} wrote, plus whether the row is new (first forecast for that day). */
    record Upserted(
            LocalDate asOf,
            RiskRegime regime,
            RiskRegime previousRegime,
            double predictedVol,
            double typicalVol,
            boolean inserted) {

        /**
         * A HIGH call is new only on the first forecast for a day, and only when the stock has an
         * earlier forecast that was not HIGH. So the very first run (no history) and re-runs on the
         * same day never send alerts.
         */
        boolean turnedHigh() {
            return inserted && regime == RiskRegime.HIGH && previousRegime != null && previousRegime != RiskRegime.HIGH;
        }
    }

    Upserted upsert(Company company, Forecast forecast) {
        LocalDate asOf = LocalDate.parse(forecast.asOf());
        RiskRegime previous = riskForecastRepository
                .findFirstByCompanyAndAsOfBeforeOrderByAsOfDesc(company, asOf)
                .map(RiskForecast::getRegime)
                .orElse(null);
        RiskForecast existing = riskForecastRepository
                .findByCompanyAndAsOfAndModelVersion(company, asOf, forecast.modelVersion())
                .orElse(null);
        RiskForecast row = existing != null
                ? existing
                : RiskForecast.builder()
                        .company(company)
                        .asOf(asOf)
                        .modelVersion(forecast.modelVersion())
                        .build();
        row.setHorizonDays((short) forecast.horizonDays());
        row.setPredictedVol(forecast.predictedVol());
        row.setRecentVol(forecast.recentVol());
        row.setTypicalVol(forecast.typicalVol());
        row.setRegime(RiskRegime.valueOf(forecast.regime()));
        row.setPreviousRegime(previous);
        row.setProbLow(forecast.probLow());
        row.setProbNormal(forecast.probNormal());
        row.setProbHigh(forecast.probHigh());
        row.setRegimeLo(forecast.regimeLo());
        row.setRegimeHi(forecast.regimeHi());
        row.setDrivers(toJson(forecast.drivers()));
        riskForecastRepository.save(row);
        return new Upserted(
                asOf, row.getRegime(), previous, row.getPredictedVol(), row.getTypicalVol(), existing == null);
    }

    private void notifyHolders(Company company, Upserted forecast) {
        List<Portfolio> holders = portfolioRepository.findByCompanyAndQuantityGreaterThan(company, 0);
        for (Portfolio p : holders) {
            sseRegistry.sendToUser(
                    p.getUser().getId(),
                    "risk-alert",
                    new RiskAlertEvent(
                            company.getSymbol(),
                            company.getName(),
                            forecast.regime(),
                            forecast.previousRegime(),
                            forecast.predictedVol(),
                            forecast.typicalVol(),
                            p.getQuantity(),
                            forecast.asOf().toString()));
        }
    }

    int backfillRealized(Company company, List<Bar> barsAsc) {
        int n = 0;
        for (RiskForecast row : riskForecastRepository.findByCompanyAndRealizedVolIsNull(company)) {
            Double realized = VolatilityMath.realizedVolAfter(barsAsc, row.getAsOf(), row.getHorizonDays());
            if (realized != null) {
                row.setRealizedVol(realized);
                riskForecastRepository.save(row);
                n++;
            }
        }
        return n;
    }

    private void refreshCorrelation(Map<String, List<Bar>> barsBySymbol) {
        List<String> symbols = new ArrayList<>(barsBySymbol.keySet());
        double[][] matrix = VolatilityMath.correlation(symbols, barsBySymbol, correlationWindow);
        if (matrix == null) {
            log.warn("Not enough common history for a {}-day correlation snapshot", correlationWindow);
            return;
        }
        String asOf = barsBySymbol.values().stream()
                .map(b -> b.get(b.size() - 1).date())
                .max(Comparator.naturalOrder())
                .orElse("");
        riskCache.putCorrelation(new CorrelationSnapshot(asOf, correlationWindow, symbols, matrix));
    }

    /** Daily bars oldest-first, from the chart cache or (paced) Twelve Data. Empty on failure. */
    List<Bar> loadBars(String symbol) {
        try {
            TwelveDataTimeSeriesResponse ts = chartCache
                    .get(symbol, INTERVAL, historyBars, TwelveDataTimeSeriesResponse.class)
                    .orElseGet(() -> fetchPaced(symbol));
            if (ts == null || ts.values() == null) {
                return List.of();
            }
            return ts.values().stream()
                    .map(RiskForecastJob::toBar)
                    .filter(Objects::nonNull)
                    .sorted(Comparator.comparing(Bar::date))
                    .toList();
        } catch (RuntimeException ex) {
            log.warn("ML risk run: no bars for {}: {}", symbol, ex.getMessage());
            return List.of();
        }
    }

    private synchronized TwelveDataTimeSeriesResponse fetchPaced(String symbol) {
        long wait = lastFetchAtMs + fetchSpacingMs - System.currentTimeMillis();
        if (wait > 0) {
            try {
                Thread.sleep(wait);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while pacing Twelve Data calls", ex);
            }
        }
        try {
            TwelveDataTimeSeriesResponse ts = twelveDataClient.getTimeSeries(symbol, INTERVAL, historyBars);
            chartCache.put(symbol, INTERVAL, historyBars, ts, BARS_TTL);
            return ts;
        } finally {
            lastFetchAtMs = System.currentTimeMillis();
        }
    }

    private static Bar toBar(TwelveDataTimeSeriesResponse.Candle c) {
        try {
            return new Bar(
                    c.datetime().substring(0, 10),
                    Double.parseDouble(c.open()),
                    Double.parseDouble(c.high()),
                    Double.parseDouble(c.low()),
                    Double.parseDouble(c.close()),
                    c.volume() == null ? 0 : Double.parseDouble(c.volume()));
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Could not serialize forecast drivers", ex);
        }
    }
}
