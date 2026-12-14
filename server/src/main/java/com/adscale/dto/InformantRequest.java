package com.adscale.dto;

import jakarta.validation.constraints.NotBlank;

public record InformantRequest(
        String name,
        @NotBlank(message = "知情者关系不能为空") String relationCode,
        String phoneCipher,
        Boolean liveTogether,
        Boolean isPrimary
) {
}
