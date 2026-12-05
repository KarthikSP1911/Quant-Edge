package com.quantedge.backend.controller;

import com.quantedge.backend.dto.response.AttachmentResponse;
import com.quantedge.backend.entity.User;
import com.quantedge.backend.enums.AttachmentKind;
import com.quantedge.backend.service.multimodal.AttachmentService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Upload endpoint for the multimodal agents' evidence: chart/broker screenshots and filing PDFs. */
@RestController
@RequestMapping("/api/v1/attachments")
@RequiredArgsConstructor
public class AttachmentController {

    private final AttachmentService attachmentService;

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<AttachmentResponse> upload(
            @AuthenticationPrincipal User user,
            @RequestPart("file") MultipartFile file,
            @RequestParam("kind") AttachmentKind kind) {
        return ResponseEntity.ok(attachmentService.upload(user, file, kind));
    }
}
