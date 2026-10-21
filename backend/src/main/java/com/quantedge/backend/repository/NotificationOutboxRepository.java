package com.quantedge.backend.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.quantedge.backend.entity.NotificationOutbox;
import com.quantedge.backend.enums.NotificationOutboxStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationOutboxRepository extends JpaRepository<NotificationOutbox, UUID> {

    /**
     * Rows still eligible for delivery (never attempted, or a prior attempt's backoff has
     * elapsed), capped by {@code pageable} - an extended n8n outage must not let one scheduled
     * tick load an unbounded backlog; it spreads across successive ticks instead.
     */
    List<NotificationOutbox> findByStatusInAndNextAttemptAtBefore(
            List<NotificationOutboxStatus> statuses, Instant cutoff, Pageable pageable);
}
