package com.adscale.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class SiteCreateRequest {

    @NotBlank(message = "中心编码不能为空")
    @Pattern(regexp = "^[A-Za-z0-9_-]{2,16}$", message = "中心编码须为 2-16 位字母、数字、下划线或连字符")
    private String siteCode;

    @NotBlank(message = "中心名称不能为空")
    @Size(max = 128, message = "中心名称不能超过 128 个字符")
    private String siteName;
}
