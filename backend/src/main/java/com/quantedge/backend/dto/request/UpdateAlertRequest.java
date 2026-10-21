package com.quantedge.backend.dto.request;

import java.math.BigDecimal;

import com.quantedge.backend.enums.AlertConditionType;
import com.quantedge.backend.enums.AlertStatus;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** All fields optional - only non-null fields are applied. See {@code AlertService#update}. */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class UpdateAlertRequest {
    private AlertConditionType conditionType;

    @DecimalMin(value = "0.01")
    private BigDecimal threshold;

    @Min(60)
    private Integer cooldownSeconds;

    private AlertStatus status;
}
