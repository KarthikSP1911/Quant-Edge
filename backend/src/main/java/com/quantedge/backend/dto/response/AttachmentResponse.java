package com.quantedge.backend.dto.response;

import java.time.Instant;
import java.util.UUID;

import com.quantedge.backend.entity.Attachment;
import com.quantedge.backend.enums.AttachmentKind;

public record AttachmentResponse(
        UUID id,
        AttachmentKind kind,
        String mimeType,
        String originalFilename,
        long sizeBytes,
        Integer pageCount,
        boolean hasText,
        Instant createdAt) {

    public static AttachmentResponse from(Attachment a) {
        return new AttachmentResponse(
                a.getId(),
                a.getKind(),
                a.getMimeType(),
                a.getOriginalFilename(),
                a.getSizeBytes(),
                a.getPageCount(),
                a.getExtractedText() != null && !a.getExtractedText().isBlank(),
                a.getCreatedAt());
    }
}
