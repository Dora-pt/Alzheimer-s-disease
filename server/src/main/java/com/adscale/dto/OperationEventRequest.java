package com.adscale.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDateTime;

public record OperationEventRequest(
        @NotBlank(message = "clientEventId 不能为空") String clientEventId,
        @NotBlank(message = "eventType 不能为空") String eventType,
        String itemCode,
        Object payload,
        @NotNull(message = "occurredAt 不能为空") LocalDateTime occurredAt
) {
}
