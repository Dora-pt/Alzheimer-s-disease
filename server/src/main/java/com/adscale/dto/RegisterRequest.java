package com.adscale.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class RegisterRequest {

    @NotBlank(message = "用户名不能为空")
    @Pattern(regexp = "^[A-Za-z0-9_]{3,32}$", message = "用户名须为 3-32 位字母、数字或下划线")
    private String username;

    @Size(max = 64, message = "姓名不能超过 64 个字符")
    private String realName;

    @NotBlank(message = "密码不能为空")
    @Size(min = 8, max = 64, message = "密码长度须为 8-64 位")
    private String password;

    @Size(max = 16, message = "中心编码不能超过 16 个字符")
    private String siteCode;
}
