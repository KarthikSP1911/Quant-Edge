package com.quantedge.backend.controller;

import java.util.Map;
import java.util.Optional;

import com.quantedge.backend.entity.User;
import com.quantedge.backend.enums.Role;
import com.quantedge.backend.ml.RiskForecastJob;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Admin-only trigger to run the ML risk job now instead of waiting for the nightly schedule. */
@RestController
@RequestMapping("/api/admin/ml")
public class MlAdminController {

    private final Optional<RiskForecastJob> riskForecastJob;

    public MlAdminController(Optional<RiskForecastJob> riskForecastJob) {
        this.riskForecastJob = riskForecastJob;
    }

    @PostMapping("/risk-forecasts/run")
    public ResponseEntity<Map<String, Object>> run(@AuthenticationPrincipal User user) {
        if (user.getRole() != Role.ADMIN) {
            throw new AccessDeniedException("Admin role required");
        }
        if (riskForecastJob.isEmpty()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("started", false, "message", "ML is disabled (ML_ENABLED=false)"));
        }
        boolean started = riskForecastJob.get().runAsync();
        return ResponseEntity.status(started ? HttpStatus.ACCEPTED : HttpStatus.CONFLICT)
                .body(Map.of(
                        "started",
                        started,
                        "message",
                        started ? "Risk run started" : "A risk run is already in progress"));
    }
}
