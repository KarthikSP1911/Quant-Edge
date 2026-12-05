package com.quantedge.backend.cache;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Component;

/**
 * Derived ML risk data. The correlation snapshot is rebuilt by every nightly risk run; its TTL
 * spans a weekend so Monday still has Friday's matrix. The model card only changes when the ML
 * service is redeployed with a retrained model, so a day is plenty.
 */
@Component
public class RiskCache {

    private static final String CORRELATION_KEY = "risk:correlation";
    private static final String MODEL_CARD_KEY = "risk:model-card";
    private static final Duration CORRELATION_TTL = Duration.ofHours(96);
    private static final Duration MODEL_CARD_TTL = Duration.ofHours(24);

    /** Pairwise correlation of daily log returns over a trailing window, rows/columns in {@code symbols} order. */
    public record CorrelationSnapshot(String asOf, int window, List<String> symbols, double[][] matrix) {}

    private final RedisCacheClient redisCacheClient;

    public RiskCache(RedisCacheClient redisCacheClient) {
        this.redisCacheClient = redisCacheClient;
    }

    public Optional<CorrelationSnapshot> getCorrelation() {
        return redisCacheClient.get(CORRELATION_KEY, CorrelationSnapshot.class);
    }

    public void putCorrelation(CorrelationSnapshot snapshot) {
        redisCacheClient.set(CORRELATION_KEY, snapshot, CORRELATION_TTL);
    }

    public Optional<String> getModelCard() {
        return redisCacheClient.get(MODEL_CARD_KEY, String.class);
    }

    public void putModelCard(String json) {
        redisCacheClient.set(MODEL_CARD_KEY, json, MODEL_CARD_TTL);
    }
}
