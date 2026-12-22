package com.adscale.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("assessment")
public class Assessment {

    @TableId(type = IdType.ASSIGN_UUID)
    private String id;
    private String subjectId;
    private String visitId;
    private String scaleId;
    /** 非持久化：接口返回时由 AssessmentService 回填，供前端加载量表定义与展示名称。 */
    @TableField(exist = false)
    private String scaleCode;
    @TableField(exist = false)
    private String scaleName;
    private String scaleVersion;
    private String raterId;
    /** 非持久化：评定评估者姓名，由 AssessmentService 回填。 */
    @TableField(exist = false)
    private String raterName;
    private String informantId;
    private Boolean informantPresent;
    private Integer filledByRole;
    private String filledBy;
    private String inviteCodeId;
    private String enteredBy;
    private String enteredByRole;
    private Integer status;
    private Boolean supplementRequired;
    private BigDecimal totalScore;
    private String subScores;
    private String resultLevel;
    private String calcDetail;
    private Integer calcStatus;
    private BigDecimal manualScore;
    private String overrideReason;
    private Integer itemDoneCount;
    private Integer itemTotalCount;
    private LocalDateTime startedAt;
    private LocalDateTime endedAt;
    private String createdBy;
    private String updatedBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Integer version;
}
