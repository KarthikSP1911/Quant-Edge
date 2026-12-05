package com.quantedge.backend.dto.request;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * A backtestable strategy, read and written as JSON with a {@code type} discriminator, e.g.
 * {@code {"type":"SMA_CROSS","fast":20,"slow":50}}. Mirrors the pydantic union in
 * {@code ml/app/main.py}; bounds match on both sides. Cross-field rules (fast &lt; slow,
 * buyBelow &lt; sellAbove) are checked by {@link #validate()}.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({
    @JsonSubTypes.Type(value = StrategySpec.SmaCross.class, name = "SMA_CROSS"),
    @JsonSubTypes.Type(value = StrategySpec.RsiBand.class, name = "RSI_BAND"),
    @JsonSubTypes.Type(value = StrategySpec.Breakout.class, name = "BREAKOUT"),
    @JsonSubTypes.Type(value = StrategySpec.BuyAndHold.class, name = "BUY_AND_HOLD")
})
public sealed interface StrategySpec {

    /** Long while the fast SMA of closes is above the slow one. */
    record SmaCross(@NotNull @Min(2) @Max(200) Integer fast, @NotNull @Min(3) @Max(400) Integer slow)
            implements StrategySpec {}

    /** Buy when RSI drops below {@code buyBelow}, sell when it rises above {@code sellAbove}. */
    record RsiBand(
            @Min(2) @Max(50) Integer period,
            @NotNull @DecimalMin("1") @DecimalMax("99") Double buyBelow,
            @NotNull @DecimalMin("1") @DecimalMax("99") Double sellAbove)
            implements StrategySpec {}

    /** Donchian breakout: buy above the prior {@code lookback}-day high, sell below the prior
     * {@code exitLookback}-day low. */
    record Breakout(@NotNull @Min(5) @Max(252) Integer lookback, @NotNull @Min(2) @Max(252) Integer exitLookback)
            implements StrategySpec {}

    record BuyAndHold() implements StrategySpec {}

    /** The discriminator value, e.g. {@code SMA_CROSS}. */
    @JsonIgnore
    default String type() {
        return switch (this) {
            case SmaCross s -> "SMA_CROSS";
            case RsiBand r -> "RSI_BAND";
            case Breakout b -> "BREAKOUT";
            case BuyAndHold b -> "BUY_AND_HOLD";
        };
    }

    /** Cross-field rules bean validation can't express; null when valid, else the message. */
    @JsonIgnore
    default String validate() {
        if (this instanceof SmaCross s && s.fast() >= s.slow()) {
            return "fast must be shorter than slow";
        }
        if (this instanceof RsiBand r && r.buyBelow() >= r.sellAbove()) {
            return "buyBelow must be lower than sellAbove";
        }
        return null;
    }
}
