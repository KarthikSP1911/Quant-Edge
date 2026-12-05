package com.quantedge.backend.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.quantedge.backend.entity.Alert;
import com.quantedge.backend.entity.Company;
import com.quantedge.backend.entity.User;
import com.quantedge.backend.enums.AlertStatus;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AlertRepository extends JpaRepository<Alert, UUID> {

    List<Alert> findByUserOrderByCreatedAtDesc(User user);

    Optional<Alert> findByIdAndUser(UUID id, User user);

    long countByUserAndStatus(User user, AlertStatus status);

    List<Alert> findByCompanyAndStatus(Company company, AlertStatus status);

    /**
     * Used by the Kafka alert evaluator, which runs outside any session: user and company are
     * fetched eagerly so building the cache snapshot doesn't hit a lazy proxy.
     */
    @EntityGraph(attributePaths = {"user", "company"})
    List<Alert> findByCompany_SymbolAndStatus(String symbol, AlertStatus status);

    /**
     * Atomically claims the right to fire this alert: succeeds (returns 1) only if it has never
     * fired or its cooldown has elapsed as of {@code cutoff}. This - not an in-memory lock - is
     * what guarantees an alert never fires twice for the same crossing, including across repeated
     * ticks while the price stays past the threshold within one cooldown window.
     */
    @Modifying
    @Query("UPDATE Alert a SET a.lastFiredAt = :firedAt WHERE a.id = :id "
            + "AND (a.lastFiredAt IS NULL OR a.lastFiredAt <= :cutoff)")
    int claimFire(@Param("id") UUID id, @Param("firedAt") Instant firedAt, @Param("cutoff") Instant cutoff);
}
