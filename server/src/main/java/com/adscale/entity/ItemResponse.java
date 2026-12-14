package com.adscale.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("item_response")
public class ItemResponse {

    @TableId(type = IdType.ASSIGN_UUID)
    private String id;
    private String assessmentId;
    private String itemCode;
    /** 作答值（JSON 文本）；NA 时存 NULL */
    private String value;
    private String optionCode;
    private BigDecimal score;
    private Boolean isNa;
    private String naNote;
    private String enteredBy;
    private LocalDateTime recordedAt;
    private LocalDateTime updatedAt;
}
