package com.quantedge.backend.controller;

import java.util.UUID;

import com.quantedge.backend.dto.request.CreateAlertRequest;
import com.quantedge.backend.dto.request.UpdateAlertRequest;
import com.quantedge.backend.dto.response.AlertResponse;
import com.quantedge.backend.entity.User;
import com.quantedge.backend.service.AlertService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Writes for the authenticated user's own price alerts. Reads are the GraphQL {@code alerts} query. */
@RestController
@RequestMapping("/api/alerts")
@RequiredArgsConstructor
public class AlertController {

    private final AlertService alertService;

    @PostMapping
    public ResponseEntity<AlertResponse> create(
            @AuthenticationPrincipal User user, @Valid @RequestBody CreateAlertRequest request) {
        return ResponseEntity.ok(alertService.create(user, request));
    }

    @PutMapping("/{alertId}")
    public ResponseEntity<AlertResponse> update(
            @AuthenticationPrincipal User user,
            @PathVariable UUID alertId,
            @Valid @RequestBody UpdateAlertRequest request) {
        return ResponseEntity.ok(alertService.update(user, alertId, request));
    }

    @DeleteMapping("/{alertId}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal User user, @PathVariable UUID alertId) {
        alertService.delete(user, alertId);
        return ResponseEntity.noContent().build();
    }
}
