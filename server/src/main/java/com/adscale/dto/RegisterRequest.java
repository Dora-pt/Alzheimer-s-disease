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

    @NotBlank(message = "请选择所属中心")
    @Pattern(regexp = "^[A-Za-z0-9_-]{2,16}$", message = "中心编码须为 2-16 位字母、数字、下划线或连字符")
    private String siteCode;

    /** 医院注册码：由服务端校验，防止非医院人员自助注册 */
    private String registerCode;
}
