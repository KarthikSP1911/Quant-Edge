package com.quantedge.backend.cache;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

import com.quantedge.backend.cache.ActiveAlertSnapshot.ActiveAlertSnapshotList;
import org.springframework.stereotype.Component;

/**
 * Caches the active alerts for a symbol so every {@code stock-prices} tick doesn't hit Postgres.
 * Short TTL (2 min) as a staleness backstop; {@code AlertService} evicts the affected symbol on
 * every create/update/delete so a change is visible well before the TTL would expire anyway.
 */
@Component
public class ActiveAlertsCache {

    private static final Duration TTL = Duration.ofMinutes(2);
    private static final String PREFIX = "active-alerts:";

    private final RedisCacheClient redisCacheClient;

    public ActiveAlertsCache(RedisCacheClient redisCacheClient) {
        this.redisCacheClient = redisCacheClient;
    }

    public Optional<List<ActiveAlertSnapshot>> get(String symbol) {
        return redisCacheClient
                .get(PREFIX + symbol, ActiveAlertSnapshotList.class)
                .map(ActiveAlertSnapshotList::alerts);
    }

    public void put(String symbol, List<ActiveAlertSnapshot> snapshots) {
        redisCacheClient.set(PREFIX + symbol, new ActiveAlertSnapshotList(snapshots), TTL);
    }

    public void evict(String symbol) {
        redisCacheClient.delete(PREFIX + symbol);
    }
}
