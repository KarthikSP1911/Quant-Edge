package com.quantedge.backend.entity;

import java.time.Instant;
import java.util.UUID;

import com.quantedge.backend.enums.AttachmentKind;
import jakarta.persistence.Basic;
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
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.ToString;

/**
 * A file a user uploaded for the multimodal agents: a chart screenshot, a filing PDF, or a broker
 * holdings screenshot. Images are stored already normalized (re-encoded PNG, metadata stripped,
 * downscaled); PDFs are stored as uploaded with their per-page text extracted alongside. Raw bytes
 * are purged after a retention window, but the extracted text is kept.
 *
 * <p>Equality is by id only, so attachments can sit in sets outside a session without touching the
 * lazy {@code user} proxy or comparing megabytes of content.
 */
@Entity
@Table(name = "attachments")
@Data
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class Attachment {

    @Id
    @Builder.Default
    @EqualsAndHashCode.Include
    private UUID id = UUID.randomUUID();

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    @ToString.Exclude
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private AttachmentKind kind;

    @Column(name = "mime_type", nullable = false, length = 100)
    private String mimeType;

    @Column(name = "original_filename")
    private String originalFilename;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Column(nullable = false, length = 64)
    private String sha256;

    @Column(name = "page_count")
    private Integer pageCount;

    @Basic(fetch = FetchType.LAZY)
    @Column(columnDefinition = "bytea")
    @ToString.Exclude
    private byte[] content;

    @Column(name = "extracted_text", columnDefinition = "TEXT")
    @ToString.Exclude
    private String extractedText;

    @Column(name = "created_at", nullable = false, updatable = false)
    @Builder.Default
    private Instant createdAt = Instant.now();

    @Column(name = "content_purged_at")
    private Instant contentPurgedAt;
}
