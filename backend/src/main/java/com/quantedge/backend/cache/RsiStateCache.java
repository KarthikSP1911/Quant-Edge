package com.quantedge.backend.cache;

import java.time.Duration;
import java.util.OptionalDouble;

import org.springframework.stereotype.Component;

/**
 * Last RSI(14) value seen per symbol by the alert evaluator, so an RSI_CROSS alert can tell a
 * real cross (previous on one side of the level, current on the other) from "RSI is already past
 * the level". Shared by every RSI alert on the symbol. The TTL spans a long weekend; after a
 * longer gap the next tick just re-seeds without firing.
 */
@Component
public class RsiStateCache {

    private static final Duration TTL = Duration.ofDays(3);
    private static final String PREFIX = "rsi-last:";

    private final RedisCacheClient redisCacheClient;

    public RsiStateCache(RedisCacheClient redisCacheClient) {
        this.redisCacheClient = redisCacheClient;
    }

    public OptionalDouble get(String symbol) {
        return redisCacheClient
                .get(PREFIX + symbol, RsiState.class)
                .map(state -> OptionalDouble.of(state.value()))
                .orElse(OptionalDouble.empty());
    }

    public void put(String symbol, double value) {
        redisCacheClient.set(PREFIX + symbol, new RsiState(value), TTL);
    }

    public record RsiState(double value) {}
}
