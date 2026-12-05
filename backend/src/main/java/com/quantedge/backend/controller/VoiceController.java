package com.quantedge.backend.controller;

import java.util.Map;

import com.quantedge.backend.service.multimodal.VoiceTranscriptionService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Turns a recorded voice question into text for the chat box or research objective. */
@RestController
@RequestMapping("/api/v1/voice")
@RequiredArgsConstructor
public class VoiceController {

    private final VoiceTranscriptionService voiceTranscriptionService;

    @PostMapping(value = "/transcribe", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Map<String, String>> transcribe(@RequestPart("file") MultipartFile file) {
        return ResponseEntity.ok(Map.of("text", voiceTranscriptionService.transcribe(file)));
    }
}
