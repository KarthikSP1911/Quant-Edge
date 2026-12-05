package com.quantedge.backend.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * A saved strategy backtest. The three JSON columns hold the strategy spec, the requested window
 * and costs, and the ML service's full result; see {@code V28__create_backtest_runs_table.sql}.
 */
@Entity
@Table(name = "backtest_runs")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class BacktestRun {

    @Id
    @GeneratedValue
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false, length = 10)
    private String symbol;

    @Column(name = "strategy_type", nullable = false, length = 20)
    private String strategyType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "strategy_json", nullable = false)
    private String strategyJson;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "params_json", nullable = false)
    private String paramsJson;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "result_json", nullable = false)
    private String resultJson;

    // Set on build so the instance save() returns already carries it.
    @Column(name = "created_at", nullable = false, updatable = false)
    @Builder.Default
    private Instant createdAt = Instant.now();
}
