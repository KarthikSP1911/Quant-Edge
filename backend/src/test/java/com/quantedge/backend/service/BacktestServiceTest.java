package com.quantedge.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.quantedge.backend.dto.request.BacktestRequest;
import com.quantedge.backend.dto.request.StrategySpec;
import com.quantedge.backend.dto.response.BacktestRunResponse;
import com.quantedge.backend.entity.BacktestRun;
import com.quantedge.backend.entity.Company;
import com.quantedge.backend.entity.User;
import com.quantedge.backend.exception.BacktestUnavailableException;
import com.quantedge.backend.exception.CompanyNotFoundException;
import com.quantedge.backend.exception.InvalidBacktestRequestException;
import com.quantedge.backend.ml.MlBacktestClient;
import com.quantedge.backend.ml.MlContracts;
import com.quantedge.backend.repository.BacktestRunRepository;
import com.quantedge.backend.repository.CompanyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class BacktestServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 4);
    private static final String RESULT_JSON =
            """
            {"startDate":"2025-01-02","endDate":"2026-12-04",
             "metrics":{"totalReturn":0.12,"cagr":0.06,"sharpe":0.8,"maxDrawdown":-0.1,"maxDrawdownDays":30,
                        "trades":3,"winRate":0.6667,"exposure":0.55,"finalEquity":11200.0},
             "benchmarkMetrics":{"totalReturn":0.2,"sharpe":1.1,"maxDrawdown":-0.08,"trades":1},
             "beta":0.7,"alpha":0.01,
             "equityCurve":[{"date":"2025-01-02","value":10000.0}],
             "benchmarkCurve":[{"date":"2025-01-02","value":10000.0}],
             "drawdownCurve":[{"date":"2025-01-02","value":0.0}],
             "trades":[{"entryDate":"2025-02-03","entryPrice":101.5,"exitDate":null,"exitPrice":null,"returnPct":null}],
             "futureField":"ignored"}
            """;

    @Mock
    private MlBacktestClient mlClient;

    @Mock
    private DailyBarsService dailyBarsService;

    @Mock
    private CompanyRepository companyRepository;

    @Mock
    private BacktestRunRepository runRepository;

    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
    private final User user = User.builder().id(UUID.randomUUID()).build();
    private BacktestService service;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-04T20:00:00Z"), ZoneId.of("America/New_York"));
        service = new BacktestService(
                Optional.of(mlClient), dailyBarsService, companyRepository, runRepository, objectMapper, clock);
        when(companyRepository.findBySymbol("AAPL"))
                .thenReturn(Optional.of(Company.builder().symbol("AAPL").build()));
        when(runRepository.save(any(BacktestRun.class))).thenAnswer(inv -> {
            BacktestRun run = inv.getArgument(0);
            org.springframework.test.util.ReflectionTestUtils.setField(run, "id", UUID.randomUUID());
            return run;
        });
    }

    /** {@code count} consecutive calendar-day bars ending on {@code last}. */
    private static List<DailyBar> bars(LocalDate last, int count) {
        List<DailyBar> out = new ArrayList<>();
        for (int i = count - 1; i >= 0; i--) {
            BigDecimal px = BigDecimal.valueOf(100 + i % 7);
            out.add(new DailyBar(last.minusDays(i), px, px, px, px, 1000));
        }
        return out;
    }

    private static BacktestRequest request(StrategySpec strategy, LocalDate start, LocalDate end) {
        return new BacktestRequest("aapl", strategy, start, end, null, null, null);
    }

    @Test
    void refusesWhenMlIsDisabled() {
        BacktestService off =
                new BacktestService(Optional.empty(), dailyBarsService, companyRepository, runRepository, objectMapper);
        assertThatThrownBy(() -> off.run(user, request(new StrategySpec.BuyAndHold(), TODAY.minusYears(1), TODAY)))
                .isInstanceOf(BacktestUnavailableException.class);
    }

    @Test
    void rejectsUnknownSymbolsAndBadStrategies() {
        when(companyRepository.findBySymbol("NOPE")).thenReturn(Optional.empty());
        BacktestRequest unknown = new BacktestRequest(
                "NOPE", new StrategySpec.BuyAndHold(), TODAY.minusYears(1), TODAY, null, null, null);
        assertThatThrownBy(() -> service.run(user, unknown)).isInstanceOf(CompanyNotFoundException.class);

        assertThatThrownBy(
                        () -> service.run(user, request(new StrategySpec.SmaCross(50, 20), TODAY.minusYears(1), TODAY)))
                .isInstanceOf(InvalidBacktestRequestException.class)
                .hasMessageContaining("fast");
        assertThatThrownBy(() -> service.run(
                        user, request(new StrategySpec.RsiBand(14, 70.0, 30.0), TODAY.minusYears(1), TODAY)))
                .isInstanceOf(InvalidBacktestRequestException.class);
        verifyNoInteractions(mlClient);
    }

    @Test
    void rejectsBadWindows() {
        StrategySpec hold = new StrategySpec.BuyAndHold();
        assertThatThrownBy(() -> service.run(user, request(hold, TODAY, TODAY.minusDays(1))))
                .isInstanceOf(InvalidBacktestRequestException.class);
        assertThatThrownBy(() -> service.run(user, request(hold, TODAY.minusYears(1), TODAY.plusDays(1))))
                .isInstanceOf(InvalidBacktestRequestException.class)
                .hasMessageContaining("future");
        assertThatThrownBy(() -> service.run(user, request(hold, TODAY.minusYears(11), TODAY)))
                .isInstanceOf(InvalidBacktestRequestException.class)
                .hasMessageContaining("10 years");
    }

    @Test
    void rejectsWindowsWithTooLittleHistory() {
        when(dailyBarsService.getDailyBars(anyString(), anyInt())).thenReturn(bars(TODAY, 10));

        assertThatThrownBy(() -> service.run(user, request(new StrategySpec.BuyAndHold(), TODAY.minusYears(1), TODAY)))
                .isInstanceOf(InvalidBacktestRequestException.class)
                .hasMessageContaining("Not enough price history");
        verifyNoInteractions(mlClient);
    }

    @Test
    void sendsWarmupBarsAndTheWindowedBenchmarkThenSavesAndTrims() throws Exception {
        LocalDate start = TODAY.minusDays(200);
        LocalDate end = TODAY.minusDays(10);
        when(dailyBarsService.getDailyBars(eq("AAPL"), anyInt())).thenReturn(bars(TODAY, 1200));
        when(dailyBarsService.getDailyBars(eq("SPY"), anyInt())).thenReturn(bars(TODAY, 1200));
        when(mlClient.run(any())).thenReturn(RESULT_JSON);

        BacktestRunResponse response =
                service.run(user, request(new StrategySpec.RsiBand(null, 30.0, 70.0), start, end));

        ArgumentCaptor<MlContracts.BacktestRequest> sent = ArgumentCaptor.forClass(MlContracts.BacktestRequest.class);
        verify(mlClient).run(sent.capture());
        MlContracts.BacktestRequest ml = sent.getValue();
        assertThat(ml.startDate()).isEqualTo(start.toString());
        assertThat(ml.bars().get(ml.bars().size() - 1).date()).isEqualTo(end.toString());
        long warmup = ml.bars().stream()
                .filter(b -> b.date().compareTo(start.toString()) < 0)
                .count();
        assertThat(warmup).isEqualTo(BacktestService.WARMUP_BARS);
        assertThat(ml.benchmark().get(0).date()).isEqualTo(start.toString());
        assertThat(ml.benchmark().get(ml.benchmark().size() - 1).date()).isEqualTo(end.toString());
        assertThat(ml.initialCapital()).isEqualTo(10_000);
        assertThat(ml.slippageBps()).isEqualTo(5);
        assertThat(ml.strategy()).isEqualTo(new StrategySpec.RsiBand(14, 30.0, 70.0));

        ArgumentCaptor<BacktestRun> saved = ArgumentCaptor.forClass(BacktestRun.class);
        verify(runRepository).save(saved.capture());
        assertThat(saved.getValue().getStrategyType()).isEqualTo("RSI_BAND");
        assertThat(objectMapper
                        .readTree(saved.getValue().getStrategyJson())
                        .get("type")
                        .asText())
                .isEqualTo("RSI_BAND");
        verify(runRepository).deleteAllButNewest(user.getId(), BacktestService.KEEP_RUNS);

        assertThat(response.symbol()).isEqualTo("AAPL");
        assertThat(response.strategy().period()).isEqualTo(14);
        assertThat(response.strategy().fast()).isNull();
        assertThat(response.requestedStartDate()).isEqualTo(start.toString());
        assertThat(response.result().metrics().sharpe()).isEqualTo(0.8);
        assertThat(response.result().benchmarkMetrics().totalReturn()).isEqualTo(0.2);
        assertThat(response.result().trades()).singleElement().satisfies(t -> assertThat(t.exitDate())
                .isNull());
    }

    @Test
    void storedStrategiesReadBackForEveryType() throws Exception {
        for (StrategySpec spec : List.of(
                new StrategySpec.SmaCross(20, 50),
                new StrategySpec.RsiBand(14, 30.0, 70.0),
                new StrategySpec.Breakout(20, 10),
                new StrategySpec.BuyAndHold())) {
            BacktestRun run = BacktestRun.builder()
                    .id(UUID.randomUUID())
                    .user(user)
                    .symbol("AAPL")
                    .strategyType(spec.type())
                    .strategyJson(objectMapper.writeValueAsString(spec))
                    .paramsJson("{\"startDate\":\"2025-01-01\",\"endDate\":\"2026-01-01\","
                            + "\"initialCapital\":10000,\"commissionBps\":0,\"slippageBps\":5}")
                    .resultJson(RESULT_JSON)
                    .build();

            assertThat(service.toResponse(run).strategy().type()).isEqualTo(spec.type());
        }
    }
}
