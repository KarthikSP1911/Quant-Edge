package com.quantedge.backend.scheduler;

import com.quantedge.backend.service.multimodal.AttachmentService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Daily retention sweep for multimodal uploads: raw bytes older than
 * {@code quantedge.ai.multimodal.retention-days} are dropped, extracted text is kept.
 */
@Component
public class AttachmentPurgeScheduler {

    private final AttachmentService attachmentService;

    public AttachmentPurgeScheduler(AttachmentService attachmentService) {
        this.attachmentService = attachmentService;
    }

    @Scheduled(cron = "${quantedge.ai.multimodal.purge-cron:0 30 3 * * *}")
    public void purgeExpiredUploads() {
        attachmentService.purgeExpiredContent();
    }
}
