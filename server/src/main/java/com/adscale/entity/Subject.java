package com.adscale.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@TableName("subject")
public class Subject {

    @TableId(type = IdType.ASSIGN_UUID)
    private String id;
    private String subjectNo;
    private String siteId;
    private String name;
    private String namePy;
    private Integer gender;
    private LocalDate birthDate;
    private String idCardNo;
    private String phone;
    private String phone2;
    private String wechat;
    private Integer educationYears;
    private Integer eduLevel;
    private Integer occupation;
    private Integer workType;
    private Integer maritalStatus;
    private String address;
    private BigDecimal heightCm;
    private BigDecimal weightKg;
    private Integer caseSource;
    private Integer diagnosisCode;
    private Integer subjectStatus;
    private LocalDate enrollDate;
    private String remark;
    private String createdBy;
    private String updatedBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Integer version;
    private Boolean isDeleted;
}
