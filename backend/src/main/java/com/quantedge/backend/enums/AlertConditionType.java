package com.quantedge.backend.enums;

/**
 * What an alert watches. {@code threshold} means something different per type:
 *
 * <ul>
 *   <li>PRICE_ABOVE / PRICE_BELOW: a price; fires while the synced price is past it.
 *   <li>PCT_CHANGE_UP / PCT_CHANGE_DOWN: a percent (0.1-50); fires while the move against the
 *       previous close is at least that far up / down.
 *   <li>RSI_CROSS_ABOVE / RSI_CROSS_BELOW: an RSI(14) level (1-99); fires only on the tick where
 *       RSI crosses the level, not while it stays past it.
 * </ul>
 *
 * Names must fit {@code alerts.condition_type VARCHAR(20)}.
 */
public enum AlertConditionType {
    PRICE_ABOVE,
    PRICE_BELOW,
    PCT_CHANGE_UP,
    PCT_CHANGE_DOWN,
    RSI_CROSS_ABOVE,
    RSI_CROSS_BELOW;

    public boolean isPercent() {
        return this == PCT_CHANGE_UP || this == PCT_CHANGE_DOWN;
    }

    public boolean isRsi() {
        return this == RSI_CROSS_ABOVE || this == RSI_CROSS_BELOW;
    }
}
