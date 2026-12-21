package com.adscale.dto;

import jakarta.validation.constraints.NotBlank;

public record AssessmentCreateRequest(
        @NotBlank(message = "量表编码不能为空") String scaleCode,
        String scaleVersion,
        String informantId,
        Integer filledByRole
) {
}
