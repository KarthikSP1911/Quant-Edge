package com.quantedge.backend.service.agent.specialist;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

/** What the chart vision specialist read from one chart image. */
public record ChartReading(
        @JsonPropertyDescription("Ticker shown on the chart, or null if none is visible") String symbolGuess,
        @JsonPropertyDescription("Candle interval or visible date range, e.g. '1D candles, ~3 months'")
                String timeframe,
        @JsonPropertyDescription("UP, DOWN or SIDEWAYS over the visible range") String trend,
        @JsonPropertyDescription("Support/resistance levels read from the price axis") List<PriceLevel> levels,
        @JsonPropertyDescription("Chart patterns visible, e.g. 'ascending triangle', 'breakout above range'")
                List<String> patterns,
        @JsonPropertyDescription("Indicators or overlays drawn on the chart, e.g. 'Bollinger Bands', 'RSI'")
                List<String> indicatorsSeen,
        @JsonPropertyDescription("Last visible price read from the axis, or null if not legible") Double lastPrice,
        @JsonPropertyDescription("Two or three sentences answering the question about this chart") String summary,
        @JsonPropertyDescription("0 to 1: how legible the chart's numbers were") Double confidence) {

    public record PriceLevel(
            @JsonPropertyDescription("SUPPORT or RESISTANCE") String kind,
            @JsonPropertyDescription("Price read from the axis") Double price,
            @JsonPropertyDescription("Why this level matters, briefly") String note) {}
}
