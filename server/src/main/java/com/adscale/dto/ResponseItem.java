package com.adscale.dto;

import jakarta.validation.constraints.NotBlank;

public record ResponseItem(
        @NotBlank(message = "条目编码不能为空") String itemCode,
        Object value,
        String optionCode,
        Boolean isNa,
        String naNote
) {
}
