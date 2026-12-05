package com.quantedge.backend.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Settings for the multimodal agents: which Groq models read images and speech, upload limits, how
 * long raw uploads are kept, and how many model calls one multi-agent run may spend.
 */
@Data
@Component
@ConfigurationProperties(prefix = "quantedge.ai.multimodal")
public class MultimodalProperties {

    /** Master switch. Off, or with no vision model set, the upload and voice endpoints answer 503. */
    private boolean enabled = true;

    /** Groq vision model for chart and broker screenshots (verified live: qwen/qwen3.8-27b). */
    private String visionModel = "";

    /** Groq speech-to-text model. */
    private String sttModel = "whisper-large-v3-turbo";

    private long maxImageBytes = 5L * 1024 * 1024;

    private long maxPdfBytes = 10L * 1024 * 1024;

    private int maxPdfPages = 30;

    private long maxAudioBytes = 10L * 1024 * 1024;

    /** Images are downscaled so their longest edge is at most this many pixels before storage. */
    private int imageMaxEdgePx = 1568;

    /** Scanned PDF pages (no text layer) sent to the vision model, at most this many per document. */
    private int maxScannedPagesForVision = 3;

    /** Characters of extracted document text a specialist may read in one call. */
    private int documentCharBudget = 24_000;

    /** Raw upload bytes are purged after this many days; extracted text is kept. */
    private int retentionDays = 7;

    private int maxAttachmentsPerRun = 5;

    /** Total Groq calls one multi-agent run may make across the supervisor and all specialists. */
    private int maxLlmCallsPerRun = 14;

    public boolean isAvailable() {
        return enabled && visionModel != null && !visionModel.isBlank();
    }
}
