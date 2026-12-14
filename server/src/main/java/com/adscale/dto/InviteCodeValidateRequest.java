package com.adscale.dto;

import jakarta.validation.constraints.NotBlank;

public record InviteCodeValidateRequest(
        @NotBlank(message = "邀请码不能为空") String code
) {
}
