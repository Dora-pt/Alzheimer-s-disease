package com.adscale.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("site")
public class Site {

    @TableId(type = IdType.ASSIGN_UUID)
    private String id;
    private String siteCode;
    private String siteName;
    private String registerCode;
    private Integer status;
}
