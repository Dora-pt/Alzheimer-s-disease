package com.adscale.dto;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDateTime;
import java.util.List;

public record InviteCodeCreateRequest(
        @NotNull(message = "subjectId 不能为空") String subjectId,
        @NotNull(message = "visitId 不能为空") String visitId,
        String informantId,
        @NotNull(message = "allowedSections 不能为空") List<String> allowedSections,
        @NotNull(message = "fillerType 不能为空") Integer fillerType,
        LocalDateTime expiresAt
) {
}
