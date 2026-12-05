package com.quantedge.backend.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.quantedge.backend.entity.Attachment;
import com.quantedge.backend.service.agent.AgentRunContext;
import com.quantedge.backend.service.agent.AgentTraceRecorder;
import com.quantedge.backend.service.agent.specialist.ChartVisionAgent;
import com.quantedge.backend.service.agent.specialist.DocumentAnalystAgent;
import com.quantedge.backend.service.agent.specialist.MarketDataAgent;
import com.quantedge.backend.service.agent.specialist.VerifierAgent;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

/**
 * The supervisor's handoffs, exposed as tools ("agents as tools"): each call runs a specialist
 * agent with its own model, prompt and permissions and returns its structured result. This bean
 * is the supervisor's whole data surface - it holds no market tools itself - so the permission
 * boundary is visible in the wiring: perception specialists have no tools at all, only the
 * market data specialist can call data APIs, and only the supervisor can propose a trade.
 *
 * <p>The run's {@link AgentRunContext} arrives through {@link ToolContext}; attachment ids the
 * model passes are resolved only against that run's own attachments.
 */
@Component
public class SupervisorDelegationTools {

    private final ChartVisionAgent chartVisionAgent;
    private final DocumentAnalystAgent documentAnalystAgent;
    private final MarketDataAgent marketDataAgent;
    private final VerifierAgent verifierAgent;
    private final AgentTraceRecorder recorder;
    private final ObjectMapper objectMapper;

    public SupervisorDelegationTools(
            ChartVisionAgent chartVisionAgent,
            DocumentAnalystAgent documentAnalystAgent,
            MarketDataAgent marketDataAgent,
            VerifierAgent verifierAgent,
            AgentTraceRecorder recorder,
            ObjectMapper objectMapper) {
        this.chartVisionAgent = chartVisionAgent;
        this.documentAnalystAgent = documentAnalystAgent;
        this.marketDataAgent = marketDataAgent;
        this.verifierAgent = verifierAgent;
        this.recorder = recorder;
        this.objectMapper = objectMapper;
    }

    @Tool(
            description = "Hand a CHART_IMAGE attachment to the Chart Vision specialist, which reads it with a vision"
                    + " model and returns trend, support/resistance levels, patterns and visible indicators as JSON."
                    + " Its numbers are read off an image and must be checked with verifyClaims before you rely on"
                    + " them.")
    public String analyzeChart(
            @ToolParam(description = "The attachment id, exactly as listed for this run") String attachmentId,
            @ToolParam(description = "What you want to know about the chart") String question,
            ToolContext toolContext) {
        return delegate("analyzeChart", ChartVisionAgent.NAME, question, toolContext, ctx -> {
            Attachment attachment = ctx.attachment(attachmentId);
            return chartVisionAgent.analyze(ctx, attachment, question);
        });
    }

    @Tool(
            description = "Hand a DOCUMENT attachment (a filing, earnings release or report PDF) to the Document"
                    + " Analyst, which returns key figures with page citations, guidance and risks as JSON.")
    public String analyzeDocument(
            @ToolParam(description = "The attachment id, exactly as listed for this run") String attachmentId,
            @ToolParam(description = "What you want to know from the document") String question,
            ToolContext toolContext) {
        return delegate("analyzeDocument", DocumentAnalystAgent.NAME, question, toolContext, ctx -> {
            Attachment attachment = ctx.attachment(attachmentId);
            return documentAnalystAgent.analyze(ctx, attachment, question);
        });
    }

    @Tool(
            description = "Hand a data-gathering task to the Market Data specialist, which has the company profile,"
                    + " live quote, recent news, SMA/EMA/RSI indicators and the research knowledge base, and returns a"
                    + " factual summary. Describe exactly what you need.")
    public String getMarketData(
            @ToolParam(description = "The data you need, e.g. 'current quote, 14-day RSI and last week of news'")
                    String task,
            ToolContext toolContext) {
        return delegate(
                "getMarketData", MarketDataAgent.NAME, task, toolContext, ctx -> marketDataAgent.gather(ctx, task));
    }

    @Tool(
            description = "Hand claims to the Verifier, which checks them against QuantEdge's own price history and"
                    + " live quote and returns CONFIRMED / CONTRADICTED / UNVERIFIABLE for each, with evidence. Always"
                    + " verify prices and levels the Chart Vision specialist read before using them.")
    public String verifyClaims(
            @ToolParam(description = "The claims to check, one per line, with their numbers") String claims,
            ToolContext toolContext) {
        return delegate(
                "verifyClaims", VerifierAgent.NAME, claims, toolContext, ctx -> verifierAgent.verify(ctx, claims));
    }

    @FunctionalInterface
    private interface Specialist {
        Object run(AgentRunContext ctx);
    }

    private String delegate(
            String tool, String agent, String instruction, ToolContext toolContext, Specialist specialist) {
        AgentRunContext ctx = null;
        try {
            ctx = (AgentRunContext) toolContext.getContext().get(AgentRunContext.TOOL_CONTEXT_KEY);
            if (ctx == null) {
                return "Error executing " + tool + ": no run context.";
            }
            recorder.trace(ctx, "handoff", AgentTraceRecorder.SUPERVISOR, "-> " + agent + ": " + instruction);
            Object result = specialist.run(ctx);
            return result instanceof String text ? text : objectMapper.writeValueAsString(result);
        } catch (Exception e) {
            // Returned, not thrown: the supervisor observes the failure and can re-plan, exactly like a failed data
            // tool.
            if (ctx != null) {
                recorder.trace(ctx, "replan", agent, e.getMessage());
            }
            return "Error executing " + tool + ": " + e.getMessage();
        }
    }
}
