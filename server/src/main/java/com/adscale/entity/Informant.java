package com.adscale.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("informant")
public class Informant {

    @TableId(value = "informant_id", type = IdType.ASSIGN_UUID)
    private String informantId;
    private String subjectId;
    private String name;
    private String relationCode;
    private String phoneCipher;
    private Boolean liveTogether;
    private Boolean isPrimary;
    private String createdBy;
    private LocalDateTime createdAt;
    private String updatedBy;
    private LocalDateTime updatedAt;
}
