package com.quantedge.backend.service.agent.specialist;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

/** The document analyst's structured digest of a filing or report, with page citations. */
public record FilingDigest(
        @JsonPropertyDescription("Company the document is about") String company,
        @JsonPropertyDescription("Reporting period, e.g. 'Q3 FY2026'") String period,
        @JsonPropertyDescription("Key figures exactly as stated, each with its page number") List<Metric> metrics,
        @JsonPropertyDescription("Forward guidance stated in the document, or null") String guidance,
        @JsonPropertyDescription("Main risks the document mentions") List<String> risks,
        @JsonPropertyDescription("Three or four sentences answering the question about this document") String summary) {

    public record Metric(
            @JsonPropertyDescription("e.g. 'Revenue', 'Diluted EPS', 'Gross margin'") String name,
            @JsonPropertyDescription("Value with units exactly as written, e.g. '$94.9B', '46.2%'") String value,
            @JsonPropertyDescription("Page number the figure appears on") Integer page) {}
}
