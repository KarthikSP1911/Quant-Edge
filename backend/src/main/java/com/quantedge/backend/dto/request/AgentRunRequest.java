package com.quantedge.backend.dto.request;

import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.Size;

/**
 * Optional free-text objective for a research run, plus optional attachments (chart images,
 * filing PDFs) for the specialist agents to read. When the objective is absent, the orchestrator
 * falls back to the default "produce a research report" goal, so existing callers that only POST
 * the symbol keep working unchanged.
 */
public record AgentRunRequest(@Size(max = 2000) String objective, @Size(max = 5) List<UUID> attachmentIds) {

    public AgentRunRequest(String objective) {
        this(objective, null);
    }

    public List<UUID> attachmentIdsOrEmpty() {
        return attachmentIds == null ? List.of() : attachmentIds;
    }
}
