package com.adscale.dto;

import jakarta.validation.constraints.NotNull;

import java.util.List;

public record ResponseSaveRequest(
        @NotNull(message = "assessmentVersion 不能为空") Integer assessmentVersion,
        @NotNull(message = "responses 不能为空") List<ResponseItem> responses
) {
}
