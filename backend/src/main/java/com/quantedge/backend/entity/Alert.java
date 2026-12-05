package com.quantedge.backend.entity;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.quantedge.backend.enums.AlertConditionType;
import com.quantedge.backend.enums.AlertStatus;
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
import org.hibernate.annotations.UpdateTimestamp;

/**
 * A user's price alert on one company. Evaluated against every {@code stock-prices} Kafka tick by
 * {@link com.quantedge.backend.service.AlertEvaluationService}, never polled by n8n - see
 * {@code docs/integration-decisions.md} for why evaluation lives in the backend.
 */
@Entity
@Table(name = "alerts")
@Data
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class Alert {

    @Id
    @Builder.Default
    private UUID id = UUID.randomUUID();

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    @Enumerated(EnumType.STRING)
    @Column(name = "condition_type", nullable = false, length = 20)
    private AlertConditionType conditionType;

    @Column(nullable = false, precision = 14, scale = 4)
    private BigDecimal threshold;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private AlertStatus status = AlertStatus.ACTIVE;

    /** Minimum time between two fires of this alert, so a price oscillating around the threshold doesn't spam. */
    @Column(name = "cooldown_seconds", nullable = false)
    @Builder.Default
    private int cooldownSeconds = 3600;

    @Column(name = "last_fired_at")
    private Instant lastFiredAt;

    // Set on build, like the other entities with an app-assigned UUID: a pre-set id makes Spring
    // Data merge() instead of persist(), so a Hibernate-generated value never reaches the copy
    // save() returns, and mapping it to AlertResponse failed with a null createdAt.
    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    @Builder.Default
    private Instant createdAt = Instant.now();

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
