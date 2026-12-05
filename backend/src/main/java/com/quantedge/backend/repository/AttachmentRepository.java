package com.quantedge.backend.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.quantedge.backend.entity.Attachment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AttachmentRepository extends JpaRepository<Attachment, UUID> {

    Optional<Attachment> findByUserIdAndSha256(UUID userId, String sha256);

    Optional<Attachment> findByIdAndUserId(UUID id, UUID userId);

    List<Attachment> findByIdInAndUserId(Collection<UUID> ids, UUID userId);

    /** The attachments linked to one research run, i.e. the only ones its delegation tools may read. */
    @Query("select a from AgentRun r join r.attachments a where r.id = :runId")
    List<Attachment> findByAgentRunId(@Param("runId") UUID runId);

    /** Nulls the raw bytes of attachments older than the cutoff; extracted text is kept. */
    @Modifying
    @Query("update Attachment a set a.content = null, a.contentPurgedAt = :now "
            + "where a.createdAt < :cutoff and a.content is not null")
    int purgeContentOlderThan(@Param("cutoff") Instant cutoff, @Param("now") Instant now);
}
