package com.adscale.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("invite_code")
public class InviteCode {

    @TableId(type = IdType.ASSIGN_UUID)
    private String id;
    private String code;
    private String siteId;
    private String subjectId;
    private String visitId;
    private String informantId;
    /** 授权节/量表编码列表（JSON 文本） */
    private String allowedSections;
    private Integer fillerType;
    private Integer status;
    private LocalDateTime expiresAt;
    private LocalDateTime usedAt;
    private String createdBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
