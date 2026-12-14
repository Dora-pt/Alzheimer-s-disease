package com.adscale.dto;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

public record VisitRequest(
        @NotNull(message = "访视类型不能为空") Integer visitType,
        @NotNull(message = "访视日期不能为空") LocalDate visitDate,
        Integer ageAtVisit,
        LocalDate plannedFollowupDate
) {
}
