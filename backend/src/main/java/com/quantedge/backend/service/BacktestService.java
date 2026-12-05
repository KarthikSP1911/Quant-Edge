package com.quantedge.backend.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.quantedge.backend.aop.Auditable;
import com.quantedge.backend.dto.request.BacktestRequest;
import com.quantedge.backend.dto.request.StrategySpec;
import com.quantedge.backend.dto.response.BacktestRunResponse;
import com.quantedge.backend.entity.BacktestRun;
import com.quantedge.backend.entity.User;
import com.quantedge.backend.exception.BacktestUnavailableException;
import com.quantedge.backend.exception.CompanyNotFoundException;
import com.quantedge.backend.exception.ExternalApiException;
import com.quantedge.backend.exception.InvalidBacktestRequestException;
import com.quantedge.backend.ml.MlBacktestClient;
import com.quantedge.backend.ml.MlContracts;
import com.quantedge.backend.repository.BacktestRunRepository;
import com.quantedge.backend.repository.CompanyRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

/**
 * Runs a strategy backtest on one company against SPY buy-and-hold, and keeps the history.
 *
 * <p>Bars come cache-first from {@link DailyBarsService} (one Twelve Data call per symbol per day
 * at most, shared with RSI alerts and the time machine). Up to {@value #WARMUP_BARS} bars before
 * {@code startDate} are sent along so indicators are already warm on the first simulated day; the
 * ML service never trades on them. The ML call happens outside any DB transaction.
 */
@Service
public class BacktestService {

    static final String BENCHMARK = "SPY";
    static final int WARMUP_BARS = 400; // the longest indicator window (slow SMA up to 400)
    static final int MIN_WINDOW_BARS = 30;
    static final int MAX_YEARS = 10;
    static final int KEEP_RUNS = 50;
    private static final int MAX_BARS = 5000;
    private static final ZoneId MARKET_ZONE = ZoneId.of("America/New_York");

    private final Optional<MlBacktestClient> mlClient;
    private final DailyBarsService dailyBarsService;
    private final CompanyRepository companyRepository;
    private final BacktestRunRepository runRepository;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    @Autowired
    public BacktestService(
            Optional<MlBacktestClient> mlClient,
            DailyBarsService dailyBarsService,
            CompanyRepository companyRepository,
            BacktestRunRepository runRepository,
            ObjectMapper objectMapper) {
        this(mlClient, dailyBarsService, companyRepository, runRepository, objectMapper, Clock.system(MARKET_ZONE));
    }

    BacktestService(
            Optional<MlBacktestClient> mlClient,
            DailyBarsService dailyBarsService,
            CompanyRepository companyRepository,
            BacktestRunRepository runRepository,
            ObjectMapper objectMapper,
            Clock clock) {
        this.mlClient = mlClient;
        this.dailyBarsService = dailyBarsService;
        this.companyRepository = companyRepository;
        this.runRepository = runRepository;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Auditable(action = "BACKTEST_RUN", entityType = "BACKTEST", entityId = "#result.id()")
    public BacktestRunResponse run(User user, BacktestRequest request) {
        MlBacktestClient ml = mlClient.orElseThrow(BacktestUnavailableException::new);
        String symbol = request.symbol().trim().toUpperCase();
        companyRepository
                .findBySymbol(symbol)
                .orElseThrow(() -> new CompanyNotFoundException("Unknown symbol: " + symbol));
        StrategySpec strategy = withDefaults(request.strategy());
        String invalid = strategy.validate();
        if (invalid != null) {
            throw new InvalidBacktestRequestException(invalid);
        }
        LocalDate start = request.startDate();
        LocalDate end = request.endDate();
        validateWindow(start, end);

        double capital = orDefault(request.initialCapital(), 10_000);
        double commissionBps = orDefault(request.commissionBps(), 0);
        double slippageBps = orDefault(request.slippageBps(), 5);

        int needed = barsNeeded(start);
        List<DailyBar> bars = withWarmup(dailyBarsService.getDailyBars(symbol, needed), start, end);
        long inWindow = bars.stream().filter(b -> !b.date().isBefore(start)).count();
        if (inWindow < MIN_WINDOW_BARS) {
            throw new InvalidBacktestRequestException("Not enough price history for " + symbol
                    + " in that window (need " + MIN_WINDOW_BARS + " trading days, found " + inWindow + ")");
        }
        List<DailyBar> benchmark = dailyBarsService.getDailyBars(BENCHMARK, needed).stream()
                .filter(b -> !b.date().isBefore(start) && !b.date().isAfter(end))
                .toList();
        if (benchmark.size() < 2) {
            throw new ExternalApiException("No " + BENCHMARK + " benchmark history is available right now");
        }

        String resultJson = ml.run(new MlContracts.BacktestRequest(
                strategy, toMl(bars), toMl(benchmark), start.toString(), capital, commissionBps, slippageBps));

        Map<String, Object> params = new LinkedHashMap<>();
        params.put("startDate", start.toString());
        params.put("endDate", end.toString());
        params.put("initialCapital", capital);
        params.put("commissionBps", commissionBps);
        params.put("slippageBps", slippageBps);

        BacktestRun run = runRepository.save(BacktestRun.builder()
                .user(user)
                .symbol(symbol)
                .strategyType(strategy.type())
                .strategyJson(toJson(strategy))
                .paramsJson(toJson(params))
                .resultJson(resultJson)
                .build());
        runRepository.deleteAllButNewest(user.getId(), KEEP_RUNS);
        return toResponse(run);
    }

    public List<BacktestRunResponse> list(User user, int limit) {
        int size = Math.max(1, Math.min(limit, KEEP_RUNS));
        return runRepository.findByUserOrderByCreatedAtDesc(user, PageRequest.of(0, size)).stream()
                .map(this::toResponse)
                .toList();
    }

    public Optional<BacktestRunResponse> get(User user, UUID id) {
        return runRepository.findByIdAndUser(id, user).map(this::toResponse);
    }

    // --- request shaping ------------------------------------------------------------------------

    private static StrategySpec withDefaults(StrategySpec spec) {
        if (spec instanceof StrategySpec.RsiBand r && r.period() == null) {
            return new StrategySpec.RsiBand(14, r.buyBelow(), r.sellAbove());
        }
        return spec;
    }

    private void validateWindow(LocalDate start, LocalDate end) {
        LocalDate today = LocalDate.now(clock);
        if (!start.isBefore(end)) {
            throw new InvalidBacktestRequestException("startDate must be before endDate");
        }
        if (end.isAfter(today)) {
            throw new InvalidBacktestRequestException("endDate can't be in the future");
        }
        if (start.isBefore(end.minusYears(MAX_YEARS))) {
            throw new InvalidBacktestRequestException("The window can be at most " + MAX_YEARS + " years");
        }
    }

    /** Trading days from {@code start} to today (approximated from calendar days), plus warm-up. */
    private int barsNeeded(LocalDate start) {
        long calendarDays = ChronoUnit.DAYS.between(start, LocalDate.now(clock));
        long tradingDays = calendarDays * 252 / 365 + 10;
        return (int) Math.min(MAX_BARS, tradingDays + WARMUP_BARS);
    }

    /** Bars up to {@code end}, keeping at most {@link #WARMUP_BARS} before {@code start}. */
    private static List<DailyBar> withWarmup(List<DailyBar> bars, LocalDate start, LocalDate end) {
        List<DailyBar> upToEnd =
                bars.stream().filter(b -> !b.date().isAfter(end)).toList();
        int firstInWindow = 0;
        while (firstInWindow < upToEnd.size()
                && upToEnd.get(firstInWindow).date().isBefore(start)) {
            firstInWindow++;
        }
        return upToEnd.subList(Math.max(0, firstInWindow - WARMUP_BARS), upToEnd.size());
    }

    private static List<MlContracts.Bar> toMl(List<DailyBar> bars) {
        return bars.stream()
                .map(b -> new MlContracts.Bar(
                        b.date().toString(),
                        b.open().doubleValue(),
                        b.high().doubleValue(),
                        b.low().doubleValue(),
                        b.close().doubleValue(),
                        b.volume()))
                .toList();
    }

    private static double orDefault(BigDecimal value, double fallback) {
        return value == null ? fallback : value.doubleValue();
    }

    // --- response mapping -----------------------------------------------------------------------

    BacktestRunResponse toResponse(BacktestRun run) {
        try {
            StrategySpec spec = objectMapper.readValue(run.getStrategyJson(), StrategySpec.class);
            Map<?, ?> params = objectMapper.readValue(run.getParamsJson(), Map.class);
            BacktestRunResponse.Result result =
                    objectMapper.readValue(run.getResultJson(), BacktestRunResponse.Result.class);
            return new BacktestRunResponse(
                    run.getId().toString(),
                    run.getSymbol(),
                    flatten(spec),
                    String.valueOf(params.get("startDate")),
                    String.valueOf(params.get("endDate")),
                    ((Number) params.get("initialCapital")).doubleValue(),
                    ((Number) params.get("commissionBps")).doubleValue(),
                    ((Number) params.get("slippageBps")).doubleValue(),
                    run.getCreatedAt().toString(),
                    result);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Stored backtest " + run.getId() + " is not readable", ex);
        }
    }

    private static BacktestRunResponse.Strategy flatten(StrategySpec spec) {
        return switch (spec) {
            case StrategySpec.SmaCross s -> new BacktestRunResponse.Strategy(
                    spec.type(), s.fast(), s.slow(), null, null, null, null, null);
            case StrategySpec.RsiBand r -> new BacktestRunResponse.Strategy(
                    spec.type(), null, null, r.period(), r.buyBelow(), r.sellAbove(), null, null);
            case StrategySpec.Breakout b -> new BacktestRunResponse.Strategy(
                    spec.type(), null, null, null, null, null, b.lookback(), b.exitLookback());
            case StrategySpec.BuyAndHold b -> new BacktestRunResponse.Strategy(
                    spec.type(), null, null, null, null, null, null, null);
        };
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Could not serialize backtest data", ex);
        }
    }
}
