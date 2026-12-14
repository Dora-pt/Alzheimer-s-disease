package com.adscale.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("operation_event")
public class OperationEvent {

    @TableId(type = IdType.ASSIGN_UUID)
    private String id;
    private String assessmentId;
    private String itemCode;
    private String eventType;
    /** 事件负载（JSON 文本） */
    private String payload;
    private String clientEventId;
    private LocalDateTime occurredAt;
    private LocalDateTime receivedAt;
}
