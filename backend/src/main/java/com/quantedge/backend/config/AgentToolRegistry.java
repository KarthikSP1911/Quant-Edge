package com.quantedge.backend.config;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.stereotype.Component;

/**
 * Resolves which tool beans the research orchestrator wires up for a given run, by declared
 * category rather than a single hardcoded {@code toolObjects(...)} call. The supervisor resolves
 * {@code DELEGATE} (handoffs to specialist agents) plus {@code PROPOSE_TRADE}; the read-only
 * market tools now belong to the market data specialist, which builds its own callbacks.
 */
@Component
public class AgentToolRegistry {

    /** Tool categories the research agent's goal can draw on. */
    public enum ToolCategory {
        READ_MARKET_DATA,
        READ_RAG,
        PROPOSE_TRADE,
        /** Handoffs to the specialist agents (chart vision, document analyst, market data, verifier). */
        DELEGATE
    }

    private final ResearchAgentTools researchAgentTools;
    private final AgentProposalTools agentProposalTools;
    private final SupervisorDelegationTools supervisorDelegationTools;

    public AgentToolRegistry(
            ResearchAgentTools researchAgentTools,
            AgentProposalTools agentProposalTools,
            SupervisorDelegationTools supervisorDelegationTools) {
        this.researchAgentTools = researchAgentTools;
        this.agentProposalTools = agentProposalTools;
        this.supervisorDelegationTools = supervisorDelegationTools;
    }

    public List<ToolCallback> resolve(Set<ToolCategory> allowed) {
        List<Object> toolObjects = new ArrayList<>();
        if (allowed.contains(ToolCategory.READ_MARKET_DATA) || allowed.contains(ToolCategory.READ_RAG)) {
            toolObjects.add(researchAgentTools);
        }
        if (allowed.contains(ToolCategory.PROPOSE_TRADE)) {
            toolObjects.add(agentProposalTools);
        }
        if (allowed.contains(ToolCategory.DELEGATE)) {
            toolObjects.add(supervisorDelegationTools);
        }
        return List.of(MethodToolCallbackProvider.builder()
                .toolObjects(toolObjects.toArray())
                .build()
                .getToolCallbacks());
    }
}
