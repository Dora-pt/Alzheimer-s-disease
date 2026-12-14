package com.adscale.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("audit_log")
public class AuditLog {

    @TableId(type = IdType.ASSIGN_UUID)
    private String id;
    private String tableName;
    private String rowId;
    private String action;
    /** 1账号用户 2邀请码填写者 */
    private Integer actorType;
    private String operatorId;
    private String actorRef;
    private Integer filledByRole;
    private String enteredBy;
    private String oldValue;
    private String newValue;
    private LocalDateTime createdAt;
}
