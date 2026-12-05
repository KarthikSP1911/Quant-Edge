package com.quantedge.backend.service.agent;

import com.quantedge.backend.entity.AgentRun;
import com.quantedge.backend.entity.AgentStep;
import com.quantedge.backend.enums.AgentStepPhase;
import com.quantedge.backend.enums.AgentStepStatus;
import com.quantedge.backend.repository.AgentStepRepository;
import com.quantedge.backend.service.SseTraceService;
import org.springframework.stereotype.Component;

/**
 * Records what every agent in a run did, in two places: an {@link AgentStep} row (durable memory,
 * tagged with the agent's name) and a live SSE {@code trace} event for the UI. Shared by the
 * supervisor and its specialists so the trace reads as one conversation between agents.
 */
@Component
public class AgentTraceRecorder {

    public static final String SUPERVISOR = "supervisor";

    private final AgentStepRepository agentStepRepository;
    private final SseTraceService sseTraceService;

    public AgentTraceRecorder(AgentStepRepository agentStepRepository, SseTraceService sseTraceService) {
        this.agentStepRepository = agentStepRepository;
        this.sseTraceService = sseTraceService;
    }

    /** One SSE trace event. {@code agent} names who produced it; the UI colours steps by it. */
    public record TraceEvent(String step, String message, String agent) {}

    public void trace(String sessionId, String step, String agent, String message) {
        if (sessionId != null) {
            sseTraceService.sendEvent(sessionId, "trace", new TraceEvent(step, message, agent));
        }
    }

    public void trace(AgentRunContext ctx, String step, String agent, String message) {
        if (ctx.isTraced()) {
            trace(ctx.sessionId(), step, agent, message);
        }
    }

    public void persist(
            AgentRun run,
            int stepNumber,
            String agentName,
            AgentStepPhase phase,
            String toolName,
            String toolInput,
            String reasoningOrOutput,
            AgentStepStatus status) {
        if (run == null) {
            return;
        }
        boolean isOutput = phase == AgentStepPhase.OBSERVATION || phase == AgentStepPhase.REPLAN;
        boolean isReasoning = phase == AgentStepPhase.PLAN
                || phase == AgentStepPhase.FINAL
                || phase == AgentStepPhase.VALIDATE
                || phase == AgentStepPhase.AWAITING_APPROVAL;
        agentStepRepository.save(AgentStep.builder()
                .agentRun(run)
                .stepNumber(stepNumber)
                .agentName(agentName)
                .phase(phase)
                .toolName(toolName)
                .toolInput(toolInput)
                .toolOutput(isOutput ? reasoningOrOutput : null)
                .reasoning(isReasoning ? reasoningOrOutput : null)
                .status(status)
                .build());
    }

    public void persist(
            AgentRunContext ctx,
            String agentName,
            AgentStepPhase phase,
            String toolName,
            String toolInput,
            String reasoningOrOutput,
            AgentStepStatus status) {
        persist(ctx.run(), ctx.currentStep(), agentName, phase, toolName, toolInput, reasoningOrOutput, status);
    }
}
