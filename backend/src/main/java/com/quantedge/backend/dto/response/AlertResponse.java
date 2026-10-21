package com.quantedge.backend.dto.response;

import java.math.BigDecimal;
import java.util.UUID;

import com.quantedge.backend.enums.AlertConditionType;
import com.quantedge.backend.enums.AlertStatus;

public record AlertResponse(
        UUID id,
        CompanyResponse company,
        AlertConditionType conditionType,
        BigDecimal threshold,
        AlertStatus status,
        int cooldownSeconds,
        String lastFiredAt,
        String createdAt) {}
