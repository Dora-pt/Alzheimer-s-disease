package com.adscale.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@TableName("scale")
public class Scale {

    @TableId(type = IdType.ASSIGN_UUID)
    private String id;
    private String scaleCode;
    private String scaleName;
    private String scaleVersion;
    private String definition;
    private Integer status;
    private LocalDate effectiveFrom;
    private LocalDate effectiveTo;
    private Integer category;
    private Integer itemCount;
    private BigDecimal scoreMin;
    private BigDecimal scoreMax;
    private Integer displayOrder;
    private String createdBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
