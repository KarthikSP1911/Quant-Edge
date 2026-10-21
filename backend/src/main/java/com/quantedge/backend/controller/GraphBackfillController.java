package com.quantedge.backend.controller;

import com.quantedge.backend.entity.User;
import com.quantedge.backend.enums.Role;
import com.quantedge.backend.graph.GraphBackfillService;
import com.quantedge.backend.graph.GraphBackfillService.BackfillResult;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Admin-only trigger to rebuild the Neo4j knowledge graph from Postgres. See GraphBackfillService. */
@RestController
@RequestMapping("/api/admin/graph")
@RequiredArgsConstructor
public class GraphBackfillController {

    private final GraphBackfillService graphBackfillService;

    @PostMapping("/backfill")
    public ResponseEntity<BackfillResult> backfill(@AuthenticationPrincipal User user) {
        if (user.getRole() != Role.ADMIN) {
            throw new AccessDeniedException("Admin role required");
        }
        return ResponseEntity.ok(graphBackfillService.rebuildAll());
    }
}
