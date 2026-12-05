package com.quantedge.backend.service.multimodal;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.quantedge.backend.config.MultimodalProperties;
import com.quantedge.backend.dto.response.AttachmentResponse;
import com.quantedge.backend.entity.Attachment;
import com.quantedge.backend.entity.User;
import com.quantedge.backend.enums.AttachmentKind;
import com.quantedge.backend.exception.InvalidAttachmentException;
import com.quantedge.backend.exception.MultimodalUnavailableException;
import com.quantedge.backend.repository.AttachmentRepository;
import com.quantedge.backend.service.multimodal.MediaSanitizer.DetectedType;
import com.quantedge.backend.service.multimodal.MediaSanitizer.PdfText;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * Accepts uploads for the multimodal agents and hands them back to agents only through ownership
 * checks. Chart and broker screenshots must be PNG or JPEG and are stored normalized; documents
 * must be PDF and are stored with their per-page text.
 */
@Slf4j
@Service
public class AttachmentService {

    private final AttachmentRepository attachmentRepository;
    private final MediaSanitizer mediaSanitizer;
    private final MultimodalProperties properties;

    public AttachmentService(
            AttachmentRepository attachmentRepository, MediaSanitizer mediaSanitizer, MultimodalProperties properties) {
        this.attachmentRepository = attachmentRepository;
        this.mediaSanitizer = mediaSanitizer;
        this.properties = properties;
    }

    @Transactional
    public AttachmentResponse upload(User user, MultipartFile file, AttachmentKind kind) {
        if (file == null || file.isEmpty()) {
            throw new InvalidAttachmentException("No file was uploaded.");
        }
        try {
            return AttachmentResponse.from(store(user, file.getBytes(), file.getOriginalFilename(), kind));
        } catch (IOException e) {
            throw new InvalidAttachmentException("The upload could not be read.");
        }
    }

    /** Validates, sanitizes and stores raw bytes. Re-uploading the same file returns the existing row. */
    @Transactional
    public Attachment store(User user, byte[] bytes, String originalFilename, AttachmentKind kind) {
        requireAvailable();
        if (kind == null) {
            throw new InvalidAttachmentException("kind is required (CHART_IMAGE, DOCUMENT or PORTFOLIO_SCREENSHOT).");
        }
        if (bytes == null || bytes.length == 0) {
            throw new InvalidAttachmentException("No file was uploaded.");
        }

        DetectedType type = MediaSanitizer.detect(bytes);
        String sha256 = sha256(bytes);
        Optional<Attachment> existing = attachmentRepository.findByUserIdAndSha256(user.getId(), sha256);
        if (existing.isPresent() && existing.get().getKind() == kind) {
            return existing.get();
        }

        Attachment.AttachmentBuilder builder = Attachment.builder()
                .user(user)
                .kind(kind)
                .originalFilename(safeFilename(originalFilename))
                .sha256(sha256);

        if (kind == AttachmentKind.DOCUMENT) {
            if (type != DetectedType.PDF) {
                throw new InvalidAttachmentException("Documents must be PDF files.");
            }
            if (bytes.length > properties.getMaxPdfBytes()) {
                throw new InvalidAttachmentException("PDF is larger than " + mb(properties.getMaxPdfBytes()) + ".");
            }
            PdfText pdf = mediaSanitizer.extractPdfText(bytes);
            builder.mimeType(type.mimeType())
                    .content(bytes)
                    .sizeBytes(bytes.length)
                    .pageCount(pdf.pageCount())
                    .extractedText(pdf.text());
        } else {
            if (!type.isImage()) {
                throw new InvalidAttachmentException("Screenshots must be PNG or JPEG images.");
            }
            if (bytes.length > properties.getMaxImageBytes()) {
                throw new InvalidAttachmentException("Image is larger than " + mb(properties.getMaxImageBytes()) + ".");
            }
            byte[] normalized = mediaSanitizer.normalizeImage(bytes);
            builder.mimeType(DetectedType.PNG.mimeType()).content(normalized).sizeBytes(normalized.length);
        }

        if (existing.isPresent()) {
            // Same bytes uploaded under a different kind: keep one row, re-purposed for the new kind.
            Attachment row = existing.get();
            Attachment fresh = builder.build();
            row.setKind(kind);
            row.setMimeType(fresh.getMimeType());
            row.setContent(fresh.getContent());
            row.setSizeBytes(fresh.getSizeBytes());
            row.setPageCount(fresh.getPageCount());
            row.setExtractedText(fresh.getExtractedText());
            row.setContentPurgedAt(null);
            return attachmentRepository.save(row);
        }
        return attachmentRepository.save(builder.build());
    }

    /** The user's own attachments with these ids; throws if any id is missing or belongs to someone else. */
    @Transactional(readOnly = true)
    public List<Attachment> requireOwned(User user, Collection<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        LinkedHashSet<UUID> unique = new LinkedHashSet<>(ids);
        if (unique.size() > properties.getMaxAttachmentsPerRun()) {
            throw new InvalidAttachmentException(
                    "At most " + properties.getMaxAttachmentsPerRun() + " attachments per request.");
        }
        List<Attachment> found = attachmentRepository.findByIdInAndUserId(unique, user.getId());
        if (found.size() != unique.size()) {
            throw new InvalidAttachmentException("One or more attachments were not found.");
        }
        return found;
    }

    /** Raw bytes of an attachment, or an explanation the model can read if they were purged. */
    public byte[] requireContent(Attachment attachment) {
        if (attachment.getContent() == null) {
            throw new InvalidAttachmentException("This attachment's file was purged after "
                    + properties.getRetentionDays() + " days; only its extracted text remains.");
        }
        return attachment.getContent();
    }

    @Transactional
    public int purgeExpiredContent() {
        Instant now = Instant.now();
        int purged = attachmentRepository.purgeContentOlderThan(
                now.minus(properties.getRetentionDays(), ChronoUnit.DAYS), now);
        if (purged > 0) {
            log.info(
                    "Purged raw bytes of {} attachment(s) past the {}-day retention",
                    purged,
                    properties.getRetentionDays());
        }
        return purged;
    }

    public void requireAvailable() {
        if (!properties.isAvailable()) {
            throw new MultimodalUnavailableException();
        }
    }

    static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String safeFilename(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        String base = name.replace('\\', '/');
        base = base.substring(base.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}]", "");
        return base.length() > 255 ? base.substring(0, 255) : base;
    }

    private static String mb(long bytes) {
        return (bytes / (1024 * 1024)) + " MB";
    }
}
