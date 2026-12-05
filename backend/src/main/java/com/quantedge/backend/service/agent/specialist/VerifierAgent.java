package com.quantedge.backend.service.agent.specialist;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

import com.quantedge.backend.dto.response.CandleResponse;
import com.quantedge.backend.dto.response.StockDetailResponse;
import com.quantedge.backend.enums.AgentStepPhase;
import com.quantedge.backend.enums.AgentStepStatus;
import com.quantedge.backend.service.StockDetailService;
import com.quantedge.backend.service.agent.AgentRunContext;
import com.quantedge.backend.service.agent.AgentTraceRecorder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Checks claims the other agents made - especially numbers a vision model read off a chart -
 * against QuantEdge's own market data. The ground truth is computed deterministically from the
 * daily candles and live quote (one cached Twelve Data series per run), and the model only
 * judges each claim against those facts. A separate agent doing this is the point: a vision
 * model re-reading its own chart would just repeat its own mistake.
 */
@Component
public class VerifierAgent {

    public static final String NAME = "verifier";

    /** Daily candles fetched for grounding; matches a ~4-month chart window and is cached for an hour. */
    static final int GROUNDING_DAYS = 90;

    static final String SYSTEM_PROMPT =
            """
            You are the Verifier in QuantEdge's research team. Other agents made claims about %s, some
            read by a vision model from a chart image or from a document. Check each claim ONLY
            against the ground-truth market data below. A price claim is CONFIRMED if it is within 2%%
            of a matching ground-truth figure, CONTRADICTED if the ground truth clearly disagrees, and
            UNVERIFIABLE if the data below cannot decide it (for example company-reported figures like
            revenue or EPS, which this data does not contain). Cite the deciding figure as evidence.

            Ground-truth market data:
            %s
            """;

    private final SpecialistRunner runner;
    private final StockDetailService stockDetailService;
    private final AgentTraceRecorder recorder;
    private final String textModel;

    public VerifierAgent(
            SpecialistRunner runner,
            StockDetailService stockDetailService,
            AgentTraceRecorder recorder,
            @Value("${quantedge.ai.groq.model}") String textModel) {
        this.runner = runner;
        this.stockDetailService = stockDetailService;
        this.recorder = recorder;
        this.textModel = textModel;
    }

    public Verification verify(AgentRunContext ctx, String claims) {
        String symbol = ctx.symbol();
        recorder.trace(ctx, "specialist_start", NAME, "Checking claims against " + symbol + " market data...");
        String facts = groundTruth(symbol);
        Verification result = runner.runStructured(
                ctx,
                textModel,
                String.format(SYSTEM_PROMPT, symbol, facts),
                "Claims to check:\n" + claims,
                List.of(),
                Verification.class);
        List<Verification.ClaimCheck> checks = result.claims() == null ? List.of() : result.claims();
        ctx.addClaimChecks(checks);

        for (Verification.ClaimCheck check : checks) {
            recorder.trace(ctx, "verification", NAME, check.status() + ": " + check.claim() + " - " + check.evidence());
        }
        recorder.persist(
                ctx,
                NAME,
                AgentStepPhase.VALIDATE,
                "verifyClaims",
                claims,
                checks.stream()
                        .map(c -> c.status() + ": " + c.claim() + " - " + c.evidence())
                        .reduce((a, b) -> a + "\n" + b)
                        .orElse("No claims checked."),
                AgentStepStatus.SUCCESS);
        return new Verification(checks);
    }

    /** Plain-text facts derived from the daily series and quote, or a note that none are available. */
    String groundTruth(String symbol) {
        Optional<StockDetailResponse> detail;
        try {
            detail = symbol == null
                    ? Optional.empty()
                    : stockDetailService.getStockDetail(symbol, "1day", GROUNDING_DAYS);
        } catch (RuntimeException e) {
            return "No market data available (" + e.getMessage() + ").";
        }
        if (detail.isEmpty()) {
            return "No market data available for " + symbol + ".";
        }
        return describe(detail.get());
    }

    static String describe(StockDetailResponse detail) {
        StringBuilder sb = new StringBuilder();
        if (detail.quote() != null && detail.quote().currentPrice() > 0) {
            sb.append(String.format(
                    Locale.US,
                    "- Current price: %.2f (day high %.2f, low %.2f, previous close %.2f)%n",
                    detail.quote().currentPrice(),
                    detail.quote().high(),
                    detail.quote().low(),
                    detail.quote().previousClose()));
        }
        List<CandleResponse> candles = detail.candles() == null ? List.of() : detail.candles();
        if (candles.isEmpty()) {
            sb.append("- No daily price history available.\n");
            return sb.toString();
        }
        CandleResponse first = candles.get(0);
        CandleResponse last = candles.get(candles.size() - 1);
        sb.append(String.format(
                Locale.US,
                "- Daily candles from %s to %s (%d sessions)%n",
                first.datetime(),
                last.datetime(),
                candles.size()));
        sb.append(String.format(Locale.US, "- Last close: %.2f on %s%n", last.close(), last.datetime()));
        appendRange(sb, candles, 30);
        appendRange(sb, candles, candles.size());
        appendSma(sb, candles, 20);
        appendSma(sb, candles, 50);
        double change = (last.close() - first.close()) / first.close() * 100;
        sb.append(String.format(Locale.US, "- Change over the window: %+.1f%%%n", change));
        return sb.toString();
    }

    private static void appendRange(StringBuilder sb, List<CandleResponse> candles, int sessions) {
        List<CandleResponse> window = candles.subList(Math.max(0, candles.size() - sessions), candles.size());
        double low = window.stream().mapToDouble(CandleResponse::low).min().orElse(Double.NaN);
        double high = window.stream().mapToDouble(CandleResponse::high).max().orElse(Double.NaN);
        sb.append(String.format(Locale.US, "- %d-session low %.2f, high %.2f%n", window.size(), low, high));
    }

    private static void appendSma(StringBuilder sb, List<CandleResponse> candles, int period) {
        if (candles.size() < period) {
            return;
        }
        double sma = candles.subList(candles.size() - period, candles.size()).stream()
                .mapToDouble(CandleResponse::close)
                .average()
                .orElse(Double.NaN);
        sb.append(String.format(Locale.US, "- %d-day SMA: %.2f%n", period, sma));
    }
}
