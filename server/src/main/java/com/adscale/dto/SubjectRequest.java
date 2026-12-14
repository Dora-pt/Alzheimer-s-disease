package com.adscale.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;

public record SubjectRequest(
        @NotBlank(message = "姓名不能为空") String name,
        String namePy,
        @NotNull(message = "性别不能为空") Integer gender,
        LocalDate birthDate,
        String idCardNo,
        String phone,
        String phone2,
        String wechat,
        Integer educationYears,
        Integer eduLevel,
        Integer occupation,
        Integer workType,
        Integer maritalStatus,
        String address,
        BigDecimal heightCm,
        BigDecimal weightKg,
        Integer caseSource,
        Integer diagnosisCode,
        Integer subjectStatus,
        LocalDate enrollDate,
        String remark
) {
}
