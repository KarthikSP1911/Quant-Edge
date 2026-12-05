package com.quantedge.backend.dto.response;

import java.util.List;
import java.util.UUID;

/**
 * Positions read from a broker holdings screenshot, each checked against QuantEdge's own data. A
 * suggestion for the user to review, never an order.
 */
public record PortfolioImportResponse(
        UUID attachmentId, String currency, Double confidence, List<ImportedHolding> holdings) {

    public enum HoldingStatus {
        /** Ticker found in QuantEdge, quantity read, and any average cost is plausible. */
        CONFIRMED,
        /** Something could not be confirmed; {@code notes} says what. */
        NEEDS_REVIEW
    }

    public record ImportedHolding(
            String rawName,
            String symbol,
            String companyName,
            Double quantity,
            Double avgCost,
            HoldingStatus status,
            List<String> notes) {}
}
