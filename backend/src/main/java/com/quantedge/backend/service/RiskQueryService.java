package com.quantedge.backend.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.quantedge.backend.cache.RiskCache;
import com.quantedge.backend.cache.RiskCache.CorrelationSnapshot;
import com.quantedge.backend.dto.response.ModelCardResponse;
import com.quantedge.backend.dto.response.ModelCardResponse.FeatureImportance;
import com.quantedge.backend.dto.response.ModelCardResponse.LiveTracking;
import com.quantedge.backend.dto.response.ModelCardResponse.ModelMetric;
import com.quantedge.backend.dto.response.ModelCardResponse.RegimeClass;
import com.quantedge.backend.dto.response.ModelCardResponse.RegimeEvaluation;
import com.quantedge.backend.dto.response.ModelCardResponse.ScatterPoint;
import com.quantedge.backend.dto.response.ModelCardResponse.YearMetric;
import com.quantedge.backend.dto.response.PortfolioPositionResponse;
import com.quantedge.backend.dto.response.PortfolioRiskResponse;
import com.quantedge.backend.dto.response.PortfolioRiskResponse.HoldingRisk;
import com.quantedge.backend.dto.response.PortfolioSummaryResponse;
import com.quantedge.backend.dto.response.RiskForecastResponse;
import com.quantedge.backend.entity.RiskForecast;
import com.quantedge.backend.entity.User;
import com.quantedge.backend.enums.RiskRegime;
import com.quantedge.backend.ml.MlRiskClient;
import com.quantedge.backend.ml.VolatilityMath;
import com.quantedge.backend.repository.RiskForecastRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read side of the ML risk forecaster. It is always present, even with {@code ML_ENABLED=false}:
 * it then finds no forecasts, and every field resolves to null or empty instead of a schema error.
 * Only the model card needs the ML service itself, and it is cached for a day.
 */
@Slf4j
@Service
@Transactional(readOnly = true)
public class RiskQueryService {

    private static final Map<String, String> MODEL_LABELS = Map.of(
            "lgbm", "LightGBM (ours)",
            "har", "HAR-RV",
            "ewma", "EWMA (RiskMetrics)",
            "naive", "Persistence");
    private static final List<String> MODEL_ORDER = List.of("lgbm", "har", "ewma", "naive");

    private final RiskForecastRepository riskForecastRepository;
    private final DashboardService dashboardService;
    private final RiskCache riskCache;
    private final Optional<MlRiskClient> mlRiskClient;
    private final ObjectMapper objectMapper;

    public RiskQueryService(
            RiskForecastRepository riskForecastRepository,
            DashboardService dashboardService,
            RiskCache riskCache,
            Optional<MlRiskClient> mlRiskClient,
            ObjectMapper objectMapper) {
        this.riskForecastRepository = riskForecastRepository;
        this.dashboardService = dashboardService;
        this.riskCache = riskCache;
        this.mlRiskClient = mlRiskClient;
        this.objectMapper = objectMapper;
    }

    public Optional<RiskForecastResponse> latest(String symbol) {
        return riskForecastRepository
                .findFirstByCompany_SymbolOrderByAsOfDesc(symbol)
                .map(this::toResponse);
    }

    public List<RiskForecastResponse> history(String symbol, int days) {
        LocalDate from = LocalDate.now().minusDays(Math.max(1, Math.min(days, 730)));
        return riskForecastRepository.findByCompany_SymbolAndAsOfGreaterThanEqualOrderByAsOfAsc(symbol, from).stream()
                .map(this::toResponse)
                .toList();
    }

    /** Latest forecast per company, riskiest first. */
    public List<RiskForecastResponse> ranking() {
        return riskForecastRepository.findLatestPerCompany().stream()
                .map(this::toResponse)
                .sorted(Comparator.comparingDouble(RiskForecastResponse::predictedVol)
                        .reversed())
                .toList();
    }

    public PortfolioRiskResponse portfolioRisk(User user) {
        PortfolioSummaryResponse summary = dashboardService.getPortfolioSummary(user);
        Map<String, RiskForecastResponse> latest = riskForecastRepository.findLatestPerCompany().stream()
                .map(this::toResponse)
                .collect(Collectors.toMap(RiskForecastResponse::symbol, Function.identity()));

        double total = summary.totalMarketValue() == null
                ? 0
                : summary.totalMarketValue().doubleValue();
        List<HoldingRisk> holdings = new ArrayList<>();
        for (PortfolioPositionResponse p : summary.positions()) {
            double value = p.marketValue() == null ? 0 : p.marketValue().doubleValue();
            String symbol = p.company().symbol();
            holdings.add(new HoldingRisk(
                    symbol,
                    p.company().name(),
                    p.quantity(),
                    value,
                    total > 0 ? value / total : 0,
                    latest.get(symbol)));
        }
        holdings.sort(Comparator.comparingDouble((HoldingRisk h) ->
                        h.forecast() == null ? -1 : h.forecast().predictedVol())
                .reversed());

        List<HoldingRisk> covered = holdings.stream()
                .filter(h -> h.forecast() != null && h.marketValue() > 0)
                .toList();
        double coveredValue =
                covered.stream().mapToDouble(HoldingRisk::marketValue).sum();
        List<String> newlyHigh = covered.stream()
                .filter(h -> h.forecast().regime() == RiskRegime.HIGH
                        && h.forecast().previousRegime() != null
                        && h.forecast().previousRegime() != RiskRegime.HIGH)
                .map(HoldingRisk::symbol)
                .toList();
        String asOf = covered.stream()
                .map(h -> h.forecast().asOf())
                .max(Comparator.naturalOrder())
                .orElse(null);
        if (covered.isEmpty()) {
            return new PortfolioRiskResponse(asOf, total, 0, null, null, "NONE", holdings, newlyHigh);
        }

        double[] dollars =
                covered.stream().mapToDouble(HoldingRisk::marketValue).toArray();
        double[] vols =
                covered.stream().mapToDouble(h -> h.forecast().predictedVol()).toArray();
        List<String> symbols = covered.stream().map(HoldingRisk::symbol).toList();
        Optional<double[][]> measured = riskCache.getCorrelation().flatMap(s -> subMatrix(s, symbols));
        double[][] corr = measured.orElseGet(() -> fullCorrelation(symbols.size()));

        double dollarVol = VolatilityMath.portfolioDollarVol(dollars, vols, corr);
        return new PortfolioRiskResponse(
                asOf,
                total,
                coveredValue,
                dollarVol / coveredValue,
                VolatilityMath.oneDayVar95(dollarVol),
                measured.isPresent() ? "MEASURED" : "ASSUMED_FULL",
                holdings,
                newlyHigh);
    }

    /** Null when the ML service is disabled or unreachable and nothing is cached. */
    public Optional<ModelCardResponse> modelCard() {
        Optional<String> json = riskCache
                .getModelCard()
                .or(() -> mlRiskClient.flatMap(client -> {
                    try {
                        String fetched = client.modelCardJson();
                        riskCache.putModelCard(fetched);
                        return Optional.ofNullable(fetched);
                    } catch (RuntimeException ex) {
                        log.warn("Model card unavailable: {}", ex.getMessage());
                        return Optional.empty();
                    }
                }));
        return json.flatMap(this::parseModelCard);
    }

    LiveTracking liveTracking() {
        List<RiskForecast> done = riskForecastRepository.findByRealizedVolIsNotNull();
        if (done.isEmpty()) {
            return new LiveTracking(0, null, null);
        }
        double sq = 0;
        int hits = 0;
        for (RiskForecast f : done) {
            double err = Math.log(f.getRealizedVol()) - Math.log(f.getPredictedVol());
            sq += err * err;
            RiskRegime actual = f.getRealizedVol() < f.getRegimeLo()
                    ? RiskRegime.LOW
                    : f.getRealizedVol() > f.getRegimeHi() ? RiskRegime.HIGH : RiskRegime.NORMAL;
            if (actual == f.getRegime()) {
                hits++;
            }
        }
        return new LiveTracking(done.size(), Math.sqrt(sq / done.size()), (double) hits / done.size());
    }

    private Optional<ModelCardResponse> parseModelCard(String json) {
        try {
            JsonNode root = objectMapper.readTree(json);
            JsonNode meta = root.path("meta");
            JsonNode m = root.path("metrics");

            List<ModelMetric> overall = new ArrayList<>();
            for (String key : MODEL_ORDER) {
                JsonNode o = m.path("overall").path(key);
                overall.add(new ModelMetric(
                        key,
                        MODEL_LABELS.get(key),
                        o.path("rmse").asDouble(),
                        o.path("mae").asDouble(),
                        o.path("r2").asDouble(),
                        o.path("qlike").asDouble()));
            }
            List<YearMetric> byYear = new ArrayList<>();
            for (JsonNode y : m.path("by_year")) {
                byYear.add(new YearMetric(
                        y.path("year").asInt(),
                        y.path("lgbm").path("rmse").asDouble(),
                        y.path("har").path("rmse").asDouble(),
                        y.path("ewma").path("rmse").asDouble(),
                        y.path("naive").path("rmse").asDouble()));
            }
            JsonNode reg = m.path("regime").path("lgbm");
            List<RegimeClass> classes = new ArrayList<>();
            for (JsonNode c : reg.path("per_class")) {
                classes.add(new RegimeClass(
                        c.path("label").asText(),
                        c.path("precision").asDouble(),
                        c.path("recall").asDouble(),
                        c.path("f1").asDouble(),
                        c.path("support").asInt()));
            }
            List<List<Integer>> confusion =
                    objectMapper.convertValue(reg.path("confusion"), new TypeReference<List<List<Integer>>>() {});
            List<FeatureImportance> importance = new ArrayList<>();
            for (JsonNode f : m.path("feature_importance")) {
                importance.add(new FeatureImportance(
                        f.path("feature").asText(),
                        f.path("label").asText(),
                        f.path("share").asDouble()));
            }
            List<ScatterPoint> scatter = new ArrayList<>();
            for (JsonNode s : m.path("scatter_sample")) {
                scatter.add(new ScatterPoint(
                        s.path("predicted").asDouble(), s.path("realized").asDouble()));
            }
            List<String> symbols =
                    objectMapper.convertValue(meta.path("symbols"), new TypeReference<List<String>>() {});

            return Optional.of(new ModelCardResponse(
                    meta.path("version").asText(),
                    meta.path("trained_at").asText(),
                    meta.path("horizon_days").asInt(),
                    meta.path("train_rows").asInt(),
                    symbols,
                    meta.path("data_range").path(0).asText(),
                    meta.path("data_range").path(1).asText(),
                    m.path("test_years").path(0).asInt(),
                    m.path("test_years").path(1).asInt(),
                    m.path("oos_rows").asInt(),
                    overall,
                    byYear,
                    new RegimeEvaluation(
                            reg.path("accuracy").asDouble(),
                            reg.path("f1_macro").asDouble(),
                            classes,
                            confusion),
                    m.path("regime").path("har").path("f1_macro").asDouble(),
                    importance,
                    scatter,
                    m.path("sanity").path("shuffled_target_r2").asDouble(),
                    liveTracking()));
        } catch (Exception ex) {
            log.warn("Could not parse the model card: {}", ex.getMessage());
            return Optional.empty();
        }
    }

    private RiskForecastResponse toResponse(RiskForecast f) {
        return new RiskForecastResponse(
                f.getCompany().getSymbol(),
                f.getCompany().getName(),
                f.getAsOf().toString(),
                f.getHorizonDays(),
                f.getPredictedVol(),
                f.getRecentVol(),
                f.getTypicalVol(),
                f.getRegime(),
                f.getPreviousRegime(),
                f.getProbLow(),
                f.getProbNormal(),
                f.getProbHigh(),
                parseDrivers(f.getDrivers()),
                f.getRealizedVol(),
                f.getModelVersion());
    }

    private List<RiskForecastResponse.Driver> parseDrivers(String json) {
        try {
            return objectMapper.readValue(json, new TypeReference<List<RiskForecastResponse.Driver>>() {});
        } catch (Exception ex) {
            return List.of();
        }
    }

    private static Optional<double[][]> subMatrix(CorrelationSnapshot snapshot, List<String> symbols) {
        Map<String, Integer> index = new HashMap<>();
        for (int i = 0; i < snapshot.symbols().size(); i++) {
            index.put(snapshot.symbols().get(i), i);
        }
        if (!index.keySet().containsAll(symbols)) {
            return Optional.empty();
        }
        int n = symbols.size();
        double[][] out = new double[n][n];
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                out[i][j] = snapshot.matrix()[index.get(symbols.get(i))][index.get(symbols.get(j))];
            }
        }
        return Optional.of(out);
    }

    private static double[][] fullCorrelation(int n) {
        double[][] out = new double[n][n];
        for (double[] row : out) {
            java.util.Arrays.fill(row, 1.0);
        }
        return out;
    }
}
