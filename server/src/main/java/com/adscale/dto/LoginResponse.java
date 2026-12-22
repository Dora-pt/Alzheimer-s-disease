package com.adscale.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.List;

@Data
@AllArgsConstructor
public class LoginResponse {

    private String token;
    private String username;
    private String realName;
    private List<String> roles;
    private String siteId;
    private String siteCode;
    private String siteName;
}
