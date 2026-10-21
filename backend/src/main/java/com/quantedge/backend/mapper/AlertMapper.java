package com.quantedge.backend.mapper;

import com.quantedge.backend.dto.response.AlertResponse;
import com.quantedge.backend.entity.Alert;
import org.springframework.stereotype.Component;

@Component
public class AlertMapper {

    private final CompanyMapper companyMapper;

    public AlertMapper(CompanyMapper companyMapper) {
        this.companyMapper = companyMapper;
    }

    public AlertResponse toResponse(Alert alert) {
        return new AlertResponse(
                alert.getId(),
                companyMapper.toResponse(alert.getCompany()),
                alert.getConditionType(),
                alert.getThreshold(),
                alert.getStatus(),
                alert.getCooldownSeconds(),
                alert.getLastFiredAt() == null ? null : alert.getLastFiredAt().toString(),
                alert.getCreatedAt().toString());
    }
}
