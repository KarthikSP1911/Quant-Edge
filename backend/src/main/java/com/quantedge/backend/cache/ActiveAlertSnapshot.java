package com.quantedge.backend.cache;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.quantedge.backend.enums.AlertConditionType;

/** Cache-shaped projection of an active {@link com.quantedge.backend.entity.Alert}, keyed by symbol. */
public record ActiveAlertSnapshot(
        UUID alertId,
        UUID userId,
        String symbol,
        AlertConditionType conditionType,
        BigDecimal threshold,
        int cooldownSeconds) {

    /** Wrapper so {@link RedisCacheClient#get} (a bare {@code Class<T>} token) can cache a list. */
    public record ActiveAlertSnapshotList(List<ActiveAlertSnapshot> alerts) {}
}
