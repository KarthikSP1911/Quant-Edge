package com.quantedge.backend.resolver;

import java.util.List;

import com.quantedge.backend.dto.response.AlertResponse;
import com.quantedge.backend.entity.User;
import com.quantedge.backend.service.AlertService;
import org.springframework.graphql.data.method.annotation.QueryMapping;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;

@Controller
public class AlertResolver {

    private final AlertService alertService;

    public AlertResolver(AlertService alertService) {
        this.alertService = alertService;
    }

    @QueryMapping
    public List<AlertResponse> alerts(@AuthenticationPrincipal User user) {
        return alertService.list(user);
    }
}
