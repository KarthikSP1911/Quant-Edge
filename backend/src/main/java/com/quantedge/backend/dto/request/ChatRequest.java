package com.quantedge.backend.dto.request;

import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class ChatRequest {
    @NotBlank
    private String message;

    /** Optional uploaded attachments (chart/broker screenshots, PDFs) this message refers to. */
    @Size(max = 5)
    private List<UUID> attachmentIds;
}
