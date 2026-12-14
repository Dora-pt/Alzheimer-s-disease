package com.adscale.dto;

import jakarta.validation.constraints.NotNull;

public record SubmitRequest(
        @NotNull(message = "assessmentVersion 不能为空") Integer assessmentVersion
) {
}
