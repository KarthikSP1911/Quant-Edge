package com.quantedge.backend.service.agent;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import com.quantedge.backend.entity.AgentRun;
import com.quantedge.backend.entity.Attachment;
import com.quantedge.backend.entity.User;
import com.quantedge.backend.exception.InvalidAttachmentException;
import com.quantedge.backend.service.agent.specialist.Verification;

/**
 * Shared state for one multi-agent task: who it is for, which attachments it may read, how many
 * Groq calls it may still spend, and what the specialists perceived and the verifier checked.
 * Passed to delegation tools through Spring AI's {@code ToolContext}, never as a model-visible
 * argument. {@code run} and {@code sessionId} are null outside a research run (chat, screenshot
 * import), in which case nothing is persisted or traced.
 */
public final class AgentRunContext {

    /** Key under which the supervisor puts this object in its tool context. */
    public static final String TOOL_CONTEXT_KEY = "agentRunContext";

    private final AgentRun run;
    private final User user;
    private final String symbol;
    private final String sessionId;
    private final Map<UUID, Attachment> attachments;
    private final int maxLlmCalls;
    private final AtomicInteger llmCallsUsed = new AtomicInteger();
    private final List<String> unverifiedPerceptions = Collections.synchronizedList(new ArrayList<>());
    private final List<Verification.ClaimCheck> claimChecks = Collections.synchronizedList(new ArrayList<>());
    private volatile int currentStep;

    public AgentRunContext(
            AgentRun run,
            User user,
            String symbol,
            String sessionId,
            Collection<Attachment> attachments,
            int maxLlmCalls) {
        this.run = run;
        this.user = user;
        this.symbol = symbol;
        this.sessionId = sessionId;
        Map<UUID, Attachment> byId = new LinkedHashMap<>();
        if (attachments != null) {
            attachments.forEach(a -> byId.put(a.getId(), a));
        }
        this.attachments = Collections.unmodifiableMap(byId);
        this.maxLlmCalls = maxLlmCalls;
    }

    /** A context for one-off specialist work outside a research run (chat, screenshot import). */
    public static AgentRunContext standalone(User user, Collection<Attachment> attachments, int maxLlmCalls) {
        return new AgentRunContext(null, user, null, null, attachments, maxLlmCalls);
    }

    public AgentRun run() {
        return run;
    }

    public User user() {
        return user;
    }

    public String symbol() {
        return symbol;
    }

    public String sessionId() {
        return sessionId;
    }

    public boolean isTraced() {
        return run != null && sessionId != null;
    }

    public Collection<Attachment> attachments() {
        return attachments.values();
    }

    /**
     * The attachment with this id, only if it was handed to this task. A model-supplied id that
     * isn't linked here (another run's, another user's, or made up) is refused.
     */
    public Attachment attachment(String attachmentId) {
        UUID id;
        try {
            id = UUID.fromString(attachmentId == null ? "" : attachmentId.trim());
        } catch (IllegalArgumentException e) {
            throw new InvalidAttachmentException("'" + attachmentId + "' is not an attachment id.");
        }
        Attachment attachment = attachments.get(id);
        if (attachment == null) {
            throw new InvalidAttachmentException("Attachment " + id + " is not part of this task.");
        }
        return attachment;
    }

    /**
     * Spends one Groq call. Specialists must leave one call in reserve so the supervisor can
     * always write a final answer; the supervisor may spend the reserve.
     */
    public void consumeLlmCall(boolean mayUseReserve) {
        int limit = mayUseReserve ? maxLlmCalls : maxLlmCalls - 1;
        if (llmCallsUsed.incrementAndGet() > limit) {
            llmCallsUsed.decrementAndGet();
            throw new LlmBudgetExceededException(maxLlmCalls);
        }
    }

    public int remainingLlmCalls() {
        return Math.max(0, maxLlmCalls - llmCallsUsed.get());
    }

    public int llmCallsUsed() {
        return llmCallsUsed.get();
    }

    public int currentStep() {
        return currentStep;
    }

    public void setCurrentStep(int currentStep) {
        this.currentStep = currentStep;
    }

    /** Records something a perception specialist read from an image or document. */
    public void addPerception(String perception) {
        unverifiedPerceptions.add(perception);
    }

    public void addClaimChecks(List<Verification.ClaimCheck> checks) {
        claimChecks.addAll(checks);
        unverifiedPerceptions.clear();
    }

    /** True when a specialist perceived something from an attachment that the verifier hasn't checked. */
    public boolean hasUnverifiedPerceptions() {
        return !unverifiedPerceptions.isEmpty();
    }

    public List<String> unverifiedPerceptions() {
        return List.copyOf(unverifiedPerceptions);
    }

    public List<Verification.ClaimCheck> contradictedClaims() {
        synchronized (claimChecks) {
            return claimChecks.stream()
                    .filter(c -> c.status() == Verification.Status.CONTRADICTED)
                    .toList();
        }
    }

    /** Thrown when a task has spent its Groq call budget. */
    public static class LlmBudgetExceededException extends RuntimeException {
        public LlmBudgetExceededException(int max) {
            super("This task has used its budget of " + max + " model calls.");
        }
    }
}
