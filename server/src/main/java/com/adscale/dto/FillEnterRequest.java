package com.adscale.dto;

import jakarta.validation.constraints.NotBlank;

public record FillEnterRequest(
        @NotBlank(message = "scaleCode 不能为空") String scaleCode
) {
}
