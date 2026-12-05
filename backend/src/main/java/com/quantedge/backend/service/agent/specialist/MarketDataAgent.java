package com.quantedge.backend.service.agent.specialist;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.quantedge.backend.config.ReasoningContentSupport;
import com.quantedge.backend.config.ResearchAgentTools;
import com.quantedge.backend.enums.AgentStepPhase;
import com.quantedge.backend.enums.AgentStepStatus;
import com.quantedge.backend.service.agent.AgentRunContext;
import com.quantedge.backend.service.agent.AgentTraceRecorder;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Data specialist: the only agent holding the read-only market tools (profile, news,
 * indicators, knowledge base). It runs its own short tool loop for the task the supervisor
 * gives it and answers with a factual summary. Tool results it gets are the supervisor's
 * grounding, so they are recorded as observations in the run.
 */
@Component
public class MarketDataAgent {

    public static final String NAME = "market_data";

    static final int MAX_TOOL_ROUNDS = 3;

    static final String SYSTEM_PROMPT =
            """
            You are the Market Data specialist in QuantEdge's research team, working on %s. Use your
            tools to gather exactly what the task asks for - company profile and quote, recent news,
            SMA/EMA/RSI indicators, or the knowledge base - then answer with a concise factual summary
            that keeps the numbers and dates. Do not give investment advice; the supervisor does the
            analysis. You have at most %d tool rounds.
            """;

    private final ChatModel chatModel;
    private final ToolCallingManager toolCallingManager;
    private final List<ToolCallback> tools;
    private final AgentTraceRecorder recorder;
    private final String model;
    private final Integer maxTokens;

    public MarketDataAgent(
            ChatModel chatModel,
            ToolCallingManager toolCallingManager,
            ResearchAgentTools researchAgentTools,
            AgentTraceRecorder recorder,
            @Value("${quantedge.ai.groq.model}") String model,
            @Value("${quantedge.ai.groq.max-tokens}") Integer maxTokens) {
        this.chatModel = chatModel;
        this.toolCallingManager = toolCallingManager;
        this.tools = List.of(MethodToolCallbackProvider.builder()
                .toolObjects(researchAgentTools)
                .build()
                .getToolCallbacks());
        this.recorder = recorder;
        this.model = model;
        this.maxTokens = maxTokens;
    }

    public String gather(AgentRunContext ctx, String task) {
        recorder.trace(ctx, "specialist_start", NAME, task);
        List<Message> messages = new ArrayList<>();
        messages.add(new SystemMessage(String.format(SYSTEM_PROMPT, ctx.symbol(), MAX_TOOL_ROUNDS)));
        messages.add(new UserMessage(task));

        OpenAiChatOptions toolOptions = OpenAiChatOptions.builder()
                .model(model)
                .temperature(0.2)
                .maxTokens(maxTokens)
                .toolCallbacks(tools)
                .toolContext(Map.of(ResearchAgentTools.CONTEXT_SYMBOL, ctx.symbol() == null ? "" : ctx.symbol()))
                .build();

        for (int round = 0; round < MAX_TOOL_ROUNDS; round++) {
            ctx.consumeLlmCall(false);
            Prompt prompt = new Prompt(ReasoningContentSupport.strip(messages), toolOptions);
            ChatResponse response = chatModel.call(prompt);
            AssistantMessage reply = response.getResult().getOutput();
            if (reply.getToolCalls() == null || reply.getToolCalls().isEmpty()) {
                return finish(ctx, task, reply.getText());
            }
            for (AssistantMessage.ToolCall call : reply.getToolCalls()) {
                recorder.persist(
                        ctx,
                        NAME,
                        AgentStepPhase.TOOL_CALL,
                        call.name(),
                        call.arguments(),
                        null,
                        AgentStepStatus.SUCCESS);
                recorder.trace(ctx, "tool_call", NAME, call.name() + "(" + call.arguments() + ")");
            }
            messages = new ArrayList<>(
                    toolCallingManager.executeToolCalls(prompt, response).conversationHistory());
            if (messages.get(messages.size() - 1) instanceof ToolResponseMessage toolResponses) {
                for (ToolResponseMessage.ToolResponse r : toolResponses.getResponses()) {
                    boolean failed =
                            r.responseData() != null && r.responseData().contains("Error executing");
                    recorder.persist(
                            ctx,
                            NAME,
                            failed ? AgentStepPhase.REPLAN : AgentStepPhase.OBSERVATION,
                            r.name(),
                            null,
                            r.responseData(),
                            failed ? AgentStepStatus.FAILURE : AgentStepStatus.SUCCESS);
                    recorder.trace(
                            ctx,
                            failed ? "replan" : "observation",
                            NAME,
                            r.name() + " -> " + truncate(r.responseData()));
                }
            }
        }

        // Out of tool rounds: summarize what was gathered without offering tools again.
        ctx.consumeLlmCall(false);
        messages.add(new UserMessage("Stop calling tools. Summarize what you gathered, noting any gaps."));
        OpenAiChatOptions plain = OpenAiChatOptions.builder()
                .model(model)
                .temperature(0.2)
                .maxTokens(maxTokens)
                .build();
        return finish(
                ctx,
                task,
                chatModel
                        .call(new Prompt(ReasoningContentSupport.strip(messages), plain))
                        .getResult()
                        .getOutput()
                        .getText());
    }

    private String finish(AgentRunContext ctx, String task, String summary) {
        String text = summary == null || summary.isBlank() ? "No market data could be gathered." : summary.strip();
        recorder.trace(ctx, "specialist_result", NAME, truncate(text));
        return text;
    }

    private static String truncate(String value) {
        if (value == null) {
            return "null";
        }
        return value.length() > 300 ? value.substring(0, 300) + "..." : value;
    }
}
