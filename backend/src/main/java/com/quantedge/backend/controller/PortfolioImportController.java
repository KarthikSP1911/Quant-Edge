package com.quantedge.backend.controller;

import com.quantedge.backend.dto.response.PortfolioImportResponse;
import com.quantedge.backend.entity.User;
import com.quantedge.backend.service.multimodal.PortfolioImportService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Reads a holdings screenshot from another broker into a reviewable list. Returns suggestions
 * only; the user decides what to add to their watchlist, and no order is ever staged.
 */
@RestController
@RequestMapping("/api/v1/portfolio")
@RequiredArgsConstructor
public class PortfolioImportController {

    private final PortfolioImportService portfolioImportService;

    @PostMapping(value = "/import-screenshot", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<PortfolioImportResponse> importScreenshot(
            @AuthenticationPrincipal User user, @RequestPart("file") MultipartFile file) {
        return ResponseEntity.ok(portfolioImportService.importScreenshot(user, file));
    }
}
