package com.quantedge.backend.entity;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.quantedge.backend.enums.RiskRegime;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * One 5-day volatility forecast for one company, written by the ML risk job
 * ({@link com.quantedge.backend.ml.RiskForecastJob}). Volatilities are annualized fractions (0.25 =
 * 25%). {@code realizedVol} stays null until the horizon has passed and the job backfills it.
 */
@Entity
@Table(name = "risk_forecasts")
@Data
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class RiskForecast {

    @Id
    @Builder.Default
    private UUID id = UUID.randomUUID();

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    @Column(name = "as_of", nullable = false)
    private LocalDate asOf;

    @Column(name = "horizon_days", nullable = false)
    private short horizonDays;

    @Column(name = "predicted_vol", nullable = false)
    private double predictedVol;

    @Column(name = "recent_vol", nullable = false)
    private double recentVol;

    @Column(name = "typical_vol", nullable = false)
    private double typicalVol;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private RiskRegime regime;

    @Enumerated(EnumType.STRING)
    @Column(name = "previous_regime", length = 10)
    private RiskRegime previousRegime;

    @Column(name = "prob_low", nullable = false)
    private double probLow;

    @Column(name = "prob_normal", nullable = false)
    private double probNormal;

    @Column(name = "prob_high", nullable = false)
    private double probHigh;

    /** The stock's own LOW/HIGH cut-offs on this day, kept so live tracking can score the regime call. */
    @Column(name = "regime_lo", nullable = false)
    private double regimeLo;

    @Column(name = "regime_hi", nullable = false)
    private double regimeHi;

    /** JSON array of {feature, label, impact}: the top TreeSHAP contributions. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private String drivers;

    @Column(name = "model_version", nullable = false, length = 40)
    private String modelVersion;

    @Column(name = "realized_vol")
    private Double realizedVol;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
}
