package com.quantedge.backend.exception;

import org.springframework.http.HttpStatus;

/** The multimodal features are switched off, or no vision model is configured. */
public class MultimodalUnavailableException extends ApiException {

    public MultimodalUnavailableException() {
        super(
                HttpStatus.SERVICE_UNAVAILABLE,
                "Multimodal features are disabled (MULTIMODAL_ENABLED=false or GROQ_VISION_MODEL is blank).");
    }
}
