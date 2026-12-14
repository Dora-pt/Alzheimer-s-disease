package com.adscale.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("dict")
public class Dict {

    @TableId(type = IdType.ASSIGN_UUID)
    private String id;
    private String dictType;
    private String dictCode;
    private String dictLabel;
    private Integer sort;
}
