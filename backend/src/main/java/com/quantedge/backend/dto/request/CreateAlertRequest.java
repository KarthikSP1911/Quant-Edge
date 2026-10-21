package com.quantedge.backend.dto.request;

import java.math.BigDecimal;

import com.quantedge.backend.enums.AlertConditionType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class CreateAlertRequest {
    @NotBlank
    private String symbol;

    @NotNull private AlertConditionType conditionType;

    @DecimalMin(value = "0.01")
    private BigDecimal threshold;

    @Min(60)
    private Integer cooldownSeconds;
}
