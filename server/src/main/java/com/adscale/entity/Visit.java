package com.adscale.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@TableName("visit")
public class Visit {

    @TableId(type = IdType.ASSIGN_UUID)
    private String id;
    private String subjectId;
    private Integer visitType;
    private Integer visitNo;
    private LocalDate visitDate;
    private Integer ageAtVisit;
    private LocalDate plannedFollowupDate;
    private Integer status;
    private String createdBy;
    private String updatedBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Integer version;
}
