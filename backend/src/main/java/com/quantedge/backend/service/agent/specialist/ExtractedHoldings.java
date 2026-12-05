package com.quantedge.backend.service.agent.specialist;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

/** Positions the portfolio extractor read from a broker holdings screenshot. */
public record ExtractedHoldings(
        @JsonPropertyDescription("One entry per position row visible in the screenshot") List<Row> rows,
        @JsonPropertyDescription("Currency the values are shown in, e.g. 'USD', or null") String currency,
        @JsonPropertyDescription("0 to 1: how legible the table was") Double confidence) {

    public record Row(
            @JsonPropertyDescription("Name or ticker exactly as shown") String rawName,
            @JsonPropertyDescription("US ticker if shown or unambiguous, else null") String symbol,
            @JsonPropertyDescription("Number of shares, or null if not shown") Double quantity,
            @JsonPropertyDescription("Average cost per share, or null if not shown") Double avgCost) {}
}
