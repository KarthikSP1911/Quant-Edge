package com.quantedge.backend.service.agent.specialist;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

/** The verifier's verdict on claims the other agents made, checked against QuantEdge's market data. */
public record Verification(@JsonPropertyDescription("One entry per claim checked") List<ClaimCheck> claims) {

    public enum Status {
        CONFIRMED,
        CONTRADICTED,
        UNVERIFIABLE
    }

    public record ClaimCheck(
            @JsonPropertyDescription("The claim as given") String claim,
            @JsonPropertyDescription("CONFIRMED, CONTRADICTED or UNVERIFIABLE") Status status,
            @JsonPropertyDescription("The market-data fact that decided it, with numbers") String evidence) {}
}
